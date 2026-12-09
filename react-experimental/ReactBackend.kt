package com.groovio.windowsfull

import com.groovio.app.GroovioApplication
import com.groovio.app.data.*
import com.groovio.app.online.OnlineAlbum
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.ui.home.HomeViewModel
import androidx.lifecycle.ViewModelStore
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpExchange
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.*
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.swing.SwingUtilities

/** Local private API for the uploaded React UI. No Spotify SDK or remote account authentication. */
fun main(args:Array<String>) {
    System.setProperty("kotlinx.coroutines.fast.service.loader","false")
    val root=File(args.single()).canonicalFile
    check(root.resolve("index.html").isFile)
    val token=checkNotNull(System.getenv("GROOVIO_REACT_TOKEN"))
    require(token.matches(Regex("[0-9a-f]{64}")))
    val app=GroovioApplication()
    val smoke=System.getenv("GROOVIO_REACT_SMOKE")=="1"
    if(smoke)System.setProperty("groovio.smokeRoot",java.nio.file.Files.createTempDirectory("groovio-react-smoke").toString())
    // Construct the actual existing backend, not an imitation player.
    val application=if(smoke)GroovioApplication()else app
    application.onCreate()
    if(smoke)application.settings.setOfflineOnly(true)
    lateinit var vm:PlayerViewModel
    lateinit var home:HomeViewModel
    SwingUtilities.invokeAndWait { vm=PlayerViewModel(application);home=HomeViewModel(application);if(!smoke)home.loadDiscover() }
    if(smoke) runBlocking {
        // Isolated smoke profile only: seed a saved track to prove React reads the actual native library.
        application.library.setFavourite(TrackEntity("react-smoke-fixture","Groovio integration test track","Groovio test",null),true)
    }
    val api=ReactApi(application,vm,home)
    val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),32)
    server.executor=Executors.newFixedThreadPool(6)
    server.createContext("/") { ex ->
        try {
            val sent=ex.requestHeaders.getFirst("X-Groovio-Session")?:""
            if(!MessageDigest.isEqual(token.toByteArray(),sent.toByteArray())) { ex.sendResponseHeaders(403,-1);return@createContext }
            ex.responseHeaders.set("Cache-Control","no-store")
            ex.responseHeaders.set("X-Content-Type-Options","nosniff")
            ex.responseHeaders.set("Content-Security-Policy","default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' https: data: blob:; font-src 'self' data:; connect-src 'self'; object-src 'none'; frame-src 'none'; base-uri 'none'; frame-ancestors 'none'")
            val path=ex.requestURI.path
            if(path.startsWith("/api/")) {
                val raw=ex.requestBody.readNBytes(1_048_577)
                require(raw.size<=1_048_576)
                val body=if(raw.isEmpty())JSONObject()else JSONObject(String(raw,Charsets.UTF_8))
                val query=ex.requestURI.rawQuery.orEmpty().split('&').filter{it.contains('=')}.associate {
                    URLDecoder.decode(it.substringBefore('='),Charsets.UTF_8) to URLDecoder.decode(it.substringAfter('='),Charsets.UTF_8)
                }
                val result=runBlocking { api.request(ex.requestMethod,path.removePrefix("/api"),query,body) }
                val bytes=result.toString().toByteArray(Charsets.UTF_8)
                ex.responseHeaders.set("Content-Type","application/json; charset=utf-8")
                ex.sendResponseHeaders(200,bytes.size.toLong());ex.responseBody.write(bytes)
            } else {
                if(ex.requestMethod!="GET"){ex.sendResponseHeaders(405,-1);return@createContext}
                val candidate=root.resolve(path.removePrefix("/")).canonicalFile
                require(candidate.toPath().startsWith(root.toPath()))
                val file=if(candidate.isFile)candidate else root.resolve("index.html")
                val mime=when(file.extension){"html"->"text/html";"js"->"text/javascript";"css"->"text/css";"svg"->"image/svg+xml";"png"->"image/png";"gif"->"image/gif";"ico"->"image/x-icon";"ttf"->"font/ttf";"woff2"->"font/woff2";else->"application/octet-stream"}
                ex.responseHeaders.set("Content-Type",mime)
                ex.sendResponseHeaders(200,file.length());file.inputStream().use{it.copyTo(ex.responseBody)}
            }
        } catch(e:Exception) {
            val status=if(e is UnsupportedOperationException)501 else if(e is IllegalArgumentException)400 else 503
            val bytes=JSONObject().put("error",JSONObject().put("message",if(status==501)"Not implemented in experimental Groovio API" else "Groovio request could not complete")).toString().toByteArray()
            runCatching{ex.responseHeaders.set("Content-Type","application/json");ex.sendResponseHeaders(status,bytes.size.toLong());ex.responseBody.write(bytes)}
        } finally {ex.close()}
    }
    server.start()
    println("GROOVIO_READY:${server.address.port}")
    System.out.flush()
    Runtime.getRuntime().addShutdownHook(Thread {server.stop(0);application.appScope.cancel()})
    // The Electron parent keeps this pipe open. Exit on parent termination.
    while(System.`in`.read()!=-1){}
    server.stop(0)
    kotlin.system.exitProcess(0)
}

private class ReactApi(val app:GroovioApplication,val vm:PlayerViewModel,val home:HomeViewModel){
    private val tracks=ConcurrentHashMap<String,TrackEntity>()
    private val lengths=ConcurrentHashMap<String,Long>()
    private val albums=ConcurrentHashMap<String,OnlineAlbum>()
    private val prefs=app.getSharedPreferences("react_volume",0)
    private val lastDiscoverRequest=java.util.concurrent.atomic.AtomicLong(0)
    private suspend fun homeTracks(q:Map<String,String>):JSONObject {
        val history=app.library.onRepeat().first()
        val recent=app.library.recent().first()
        val favourites=app.library.favourites.first()
        val discovered=home.discover.value.flatMap{it.tracks}.distinctBy{it.id}
        val now=System.currentTimeMillis()
        val last=lastDiscoverRequest.get()
        if(discovered.isEmpty() && !app.settings.offlineOnly.value && now-last>30000 && lastDiscoverRequest.compareAndSet(last,now)) {
            ui{home.loadDiscover()}
        }
        val personal=(history+recent+favourites).distinctBy{it.mediaId}.map{track(it)}
        val known=(history+recent+favourites).map{it.mediaId}.toSet()
        val online=discovered.filter{"yt:${it.id}" !in known}.map{track(TrackMapping.fromOnline(it),it.durationMs)}
        return page(personal+online,q)
    }
    private fun id(value:String)=Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray())
    private fun json(vararg pairs:Pair<String,Any?>)=JSONObject().apply{pairs.forEach{(k,v)->put(k,v?:JSONObject.NULL)}}
    private fun array(values:Collection<Any?>)=JSONArray(values)
    private fun page(items:List<Any?>,q:Map<String,String> = emptyMap()):JSONObject {
        val offset=q["offset"]?.toIntOrNull()?.coerceAtLeast(0)?:0
        val limit=q["limit"]?.toIntOrNull()?.coerceIn(1,50)?:50
        return json("items" to array(items.drop(offset).take(limit)),"total" to items.size,"offset" to offset,"limit" to limit,"next" to JSONObject.NULL,"previous" to JSONObject.NULL)
    }
    private fun images(url:String?)=array(listOf(json("url" to (url?.takeIf{it.startsWith("https://")}?: "/groovio-mark.svg"),"width" to 300,"height" to 300)))
    private fun artist(name:String?)=json("id" to id(name.orEmpty()),"name" to name.orEmpty(),"type" to "artist","uri" to "spotify:artist:${id(name.orEmpty())}","images" to JSONArray(),"external_urls" to JSONObject())
    private fun track(t:TrackEntity,duration:Long?=null):JSONObject{
        val key=id(t.mediaId);tracks[key]=t
        if(duration!=null)lengths[key]=duration
        val artists=array(listOf(artist(t.artist)))
        // Source title and artwork are real. No invented album release metadata.
        val album=json("id" to "unknown-$key","name" to "Unknown album","type" to "album","images" to images(t.artworkUri),"artists" to artists,"uri" to "spotify:album:unknown-$key","external_urls" to JSONObject())
        return json("id" to key,"name" to t.title,"type" to "track","uri" to "spotify:track:$key","artists" to artists,"album" to album,"duration_ms" to (lengths[key]?:0L),"explicit" to false,"is_local" to !TrackMapping.isOnline(t.mediaId),"external_urls" to JSONObject(),"is_playable" to true)
    }
    private fun playlist(p:PlaylistSummary)=json("id" to p.id.toString(),"name" to p.name,"type" to "playlist","uri" to "spotify:playlist:${p.id}","description" to "Groovio playlist","images" to images(p.artworkUri),"tracks" to json("total" to p.trackCount),"items" to json("total" to p.trackCount),"owner" to user(),"public" to false,"collaborative" to false,"snapshot_id" to "local-${p.id}","external_urls" to JSONObject())
    private fun user()=json("id" to "groovio-local","display_name" to "Groovio","type" to "user","images" to JSONArray(),"followers" to json("total" to 0),"uri" to "spotify:user:groovio-local","external_urls" to JSONObject())
    private fun device()=json("id" to "groovio-local","name" to "Groovio Windows","type" to "Computer","is_active" to true,"is_restricted" to false,"is_private_session" to true,"volume_percent" to prefs.getInt("volume",100))
    private suspend fun <T> ui(block:()->T):T=withContext(Dispatchers.Main){block()}
    private suspend fun trackFor(uri:String):TrackEntity{
        require(uri.startsWith("spotify:track:"))
        val key=uri.substringAfter("spotify:track:")
        return tracks[key] ?: app.library.favourites.first().plus(app.library.recent().first()).firstOrNull{id(it.mediaId)==key} ?: throw IllegalArgumentException("Track not in Groovio catalogue")
    }
    private suspend fun playlistTracks(key:String)=app.library.playlistItems(key.toLong()).first().map{it.track}
    private fun strings(body:JSONObject,key:String):List<String>{val a=body.optJSONArray(key)?:JSONArray();return (0 until a.length()).map{a.getString(it)}}
    private suspend fun snapshot():Any{
        val state=vm.state.value
        val current=ui{vm.currentTrack()}?:return JSONObject.NULL
        val previous=state.queue.take(state.currentIndex.coerceAtLeast(0)).takeLast(10).mapNotNull{ui{vm.trackAt(it.index)}}.map{track(it)}
        val next=state.upcomingIndices.take(30).mapNotNull{ui{vm.trackAt(it)}}.map{track(it)}
        return json("paused" to !state.isPlaying,"position" to vm.positionMs.first(),"duration" to (state.durationMs?:0L),"shuffle" to state.shuffle,"repeat_mode" to state.repeatMode,"track_window" to json("current_track" to track(current,state.durationMs),"previous_tracks" to array(previous),"next_tracks" to array(next)),"disallows" to json("skipping_prev" to !state.hasPrevious,"skipping_next" to !state.hasNext,"pausing" to false,"resuming" to false),"context" to JSONObject(),"device" to device())
    }
    suspend fun request(method:String,path:String,q:Map<String,String>,body:JSONObject):Any {
        if(method=="GET")return when {
            path=="/me" || path=="/users/groovio-local" -> user()
            path=="/me/player/devices" -> json("devices" to array(listOf(device())))
            path=="/me/player" -> snapshot()
            path=="/me/player/queue" -> json("currently_playing" to ui{vm.currentTrack()}?.let{track(it)},"queue" to array(vm.state.value.upcomingIndices.mapNotNull{ui{vm.trackAt(it)}}.map{track(it)}))
            path=="/me/playlists" -> page(app.library.playlists.first().map(::playlist),q)
            path=="/me/tracks" -> page(app.library.favourites.first().map{json("track" to track(it),"added_at" to "1970-01-01T00:00:00Z")},q)
            path=="/me/top/tracks" -> homeTracks(q)
            path=="/me/player/recently-played" -> page(app.library.recent().first().map{json("track" to track(it),"context" to JSONObject.NULL)},q)
            path=="/me/library/contains" -> {val liked=app.library.favourites.first().mapTo(HashSet()){id(it.mediaId)};val pl=app.library.playlists.first().mapTo(HashSet()){it.id.toString()};array(q["uris"].orEmpty().split(',').filter{it.isNotBlank()}.map{if(it.startsWith("spotify:track:"))it.substringAfter("spotify:track:") in liked else if(it.startsWith("spotify:playlist:"))it.substringAfter("spotify:playlist:") in pl else false})}
            path=="/search" -> {
                val query=q["q"].orEmpty().trim().take(200);val types=q["type"].orEmpty()
                val result=if(query.isBlank()||!types.contains("track"))emptyList() else if(app.settings.offlineOnly.value)app.library.favourites.first().filter{(it.title+" "+it.artist).contains(query,true)}.map{track(it)} else app.youtube.searchSongs(query).map{track(TrackMapping.fromOnline(it),it.durationMs)}
                json("tracks" to page(result,q),"albums" to page(emptyList()),"playlists" to page(emptyList()),"artists" to page(emptyList()),"episodes" to page(emptyList()))
            }
            path=="/me/following" -> json("artists" to page(emptyList()))
            path=="/me/albums" || path=="/me/top/artists" -> page(emptyList())
            path.startsWith("/playlists/") && path.endsWith("/items") -> page(playlistTracks(path.split('/')[2]).map{json("track" to track(it),"item" to track(it),"added_at" to "1970-01-01T00:00:00Z")},q)
            path.startsWith("/playlists/") -> app.library.playlists.first().firstOrNull{it.id.toString()==path.substringAfterLast('/')}?.let(::playlist)?:throw IllegalArgumentException("Unknown playlist")
            path.startsWith("/tracks/") -> track(tracks[path.substringAfterLast('/')]?:throw IllegalArgumentException("Unknown track"))
            path=="/browse/new-releases" -> json("albums" to page(emptyList()))
            path.startsWith("/browse/categories") -> json("categories" to page(emptyList()),"playlists" to page(emptyList()))
            else -> throw UnsupportedOperationException()
        }
        when(path){
            "/me/player/play" -> {
                val uris=strings(body,"uris")
                val context=body.optString("context_uri")
                val items=when {uris.isNotEmpty()->uris.take(500).map{trackFor(it)};context.startsWith("spotify:playlist:")->playlistTracks(context.substringAfter("spotify:playlist:"));else->emptyList()}
                if(items.isNotEmpty())ui{vm.playStored(items,body.optJSONObject("offset")?.optInt("position",0)?.coerceIn(items.indices)?:0)}
                else if(uris.isNotEmpty()||context.isNotBlank())throw UnsupportedOperationException()
                else ui{if(!vm.state.value.isPlaying)vm.togglePlay()}
            }
            "/me/player/pause" -> ui{if(vm.state.value.isPlaying)vm.togglePlay()}
            "/me/player/next" -> ui{vm.next()}
            "/me/player/previous" -> ui{vm.previous()}
            "/me/player/seek" -> ui{vm.seekTo(q["position_ms"]?.toLongOrNull()?.coerceAtLeast(0)?:0)}
            "/me/player/shuffle" -> ui{if(vm.state.value.shuffle!=(q["state"]=="true"))vm.toggleShuffle()}
            "/me/player/repeat" -> ui{val mode=when(q["state"]){"track"->1;"context"->2;else->0};repeat(3){if(vm.state.value.repeatMode!=mode)vm.cycleRepeat()}}
            "/me/player/volume" -> {val v=q["volume_percent"]?.toIntOrNull()?.coerceIn(0,100)?:100;prefs.edit().putInt("volume",v).apply();ui{vm.setReactVolume(v/100f)}}
            "/me/player/queue" -> {val t=trackFor(q["uri"].orEmpty());ui{vm.addToQueue(t)}}
            "/me/player" -> {if(strings(body,"device_ids").any{it!="groovio-local"})throw UnsupportedOperationException()}
            "/me/library" -> {val uris=strings(body,"uris");for(uri in uris){if(!uri.startsWith("spotify:track:"))throw UnsupportedOperationException();app.library.setFavourite(trackFor(uri),method!="DELETE")}}
            "/me/playlists" -> {require(method=="POST");val name=body.optString("name").trim().take(150);require(name.isNotBlank());val key=app.library.createPlaylist(name);return playlist(PlaylistSummary(key,name,0))}
            else -> {
                if(path.startsWith("/playlists/")&&path.endsWith("/items")&&method=="POST"){
                    val key=path.split('/')[2].toLong();for(uri in strings(body,"uris"))app.library.addToPlaylist(key,trackFor(uri))
                    return json("snapshot_id" to "local-$key")
                }else throw UnsupportedOperationException()
            }
        }
        return JSONObject()
    }
}
