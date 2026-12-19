package com.groovio.preview

import com.groovio.app.online.*
import fi.iki.elonen.NanoHTTPD
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONArray
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.*
import java.util.concurrent.TimeUnit

class Catalogue : NanoHTTPD("127.0.0.1",0) {
    private val prefix="/"+UUID.randomUUID().toString()+"/"
    private val api=YouTubeMusic()
    private val spotify=SpotifyImporter()
    private val client=OkHttpClient.Builder().callTimeout(15,TimeUnit.MINUTES).readTimeout(30,TimeUnit.SECONDS).build()
    init {
        val locale=Locale.getDefault()
        NewPipe.init(NewPipeDownloader(),Localization.fromLocale(locale),ContentCountry(locale.country.ifBlank{"GB"}))
        start(30000,true)
    }
    fun endpoint()="http://127.0.0.1:"+listeningPort+prefix
    private fun track(t:OnlineTrack)=JSONObject().put("id","yt:"+t.id).put("title",t.title)
        .put("artist",t.artist?:"Unknown artist").put("cover",t.thumbnailUrl).put("duration",t.durationMs)
    private fun album(a:OnlineAlbum)=JSONObject().put("title",a.title).put("artist",a.artist)
        .put("cover",a.thumbnailUrl).put("url",a.url).put("kind",a.kind)
    private fun json(data:Any)=newFixedLengthResponse(Response.Status.OK,"application/json",data.toString())
    private fun links(c:SpotifyCollection)=json(JSONArray(c.tracks.map{
        JSONObject().put("title",it.title).put("artist",it.artist).put("duration",it.durationMs).put("match",true)
    }))
    private fun audio(id:String,s:IHTTPSession,spoken:Boolean):Response {
        require(id.matches(Regex("[a-zA-Z0-9_-]{11}")))
        repeat(2) {
            val audio=api.resolve(id,spoken)
            val req=Request.Builder().url(audio.url)
            audio.headers.forEach { (k,v)->req.header(k,v) }
            s.headers["range"]?.takeIf{it.matches(Regex("bytes=[0-9]+-[0-9]*"))}?.let{req.header("Range",it)}
            val upstream=client.newCall(req.build()).execute()
            val body=upstream.body
            if(!upstream.isSuccessful||body==null){upstream.close();api.invalidate(id);return@repeat}
            val type=upstream.header("Content-Type")?:"application/octet-stream"
            val status=if(upstream.code==206)Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val stream=body.byteStream()
            val result=if(body.contentLength()<0)newChunkedResponse(status,type,stream)
                else newFixedLengthResponse(status,type,stream,body.contentLength())
            upstream.header("Content-Range")?.let{result.addHeader("Content-Range",it)}
            result.addHeader("Accept-Ranges","bytes")
            return result
        }
        error("Unavailable")
    }
    override fun serve(s:IHTTPSession):Response {
        if(!s.uri.startsWith(prefix)||s.method!=Method.GET)return newFixedLengthResponse(Response.Status.NOT_FOUND,"text/plain","")
        val q=s.parameters["q"]?.firstOrNull().orEmpty().take(2048)
        val response=try {
            val command=s.uri.removePrefix(prefix)
            fun songs(items:List<OnlineTrack>)=json(JSONArray(items.map(::track)))
            when(command){
                "health"->json(JSONObject().put("ready",true))
                "format"->{require(q.matches(Regex("[a-zA-Z0-9_-]{11}")));val audio=api.resolve(q);json(JSONObject().put("codec",audio.codec).put("bitrate",audio.bitrate))}
                "songs"->when{
                    SpotifyLinks.findLink(q)!=null->links(spotify.load(SpotifyLinks.findLink(q)!!))
                    YouTubeLinks.playlistId(q)!=null->songs(api.albumTracks(api.playlistById(YouTubeLinks.playlistId(q)!!)))
                    YouTubeLinks.videoId(q)!=null->songs(listOf(api.trackById(YouTubeLinks.videoId(q)!!)))
                    else->songs(api.searchSongs(q))
                }
                "chart"->links(ChartDiscovery().ukChart())
                "match"->{val o=JSONObject(q);songs(listOfNotNull(spotify.match(SpotifyTrack(o.getString("title"),o.optString("artist"),o.optLong("duration").takeIf{it>0},null))))}
                "artist"->{val a=api.artist(q);json(JSONObject().put("songs",JSONArray(a.songs.map(::track))).put("albums",JSONArray(a.albums.map(::album))))}
                "albums"->json(JSONArray(api.searchAlbums(q).map(::album)))
                "playlists"->json(JSONArray(api.searchPlaylists(q).map(::album)))
                "collection"->{require(java.net.URI(q).host in listOf("music.youtube.com","www.youtube.com","youtube.com"));songs(api.albumTracks(OnlineAlbum(q,"",null,null)))}
                "related"->songs(api.related(q))
                "spoken"->songs(api.searchSpoken(q))
                "audio"->audio(q,s,false)
                "speech"->audio(q,s,true)
                else->error("Unknown")
            }
        }catch(e:Exception){newFixedLengthResponse(Response.Status.INTERNAL_ERROR,"text/plain","Request failed")}
        response.addHeader("Access-Control-Allow-Origin","*")
        response.addHeader("Access-Control-Expose-Headers","Content-Range")
        response.addHeader("Cache-Control","no-store")
        return response
    }
}
fun main(){
    val server=Catalogue()
    println(server.endpoint())
    System.out.flush()
    while(System.`in`.read()!=-1) Unit
    server.stop()
}
