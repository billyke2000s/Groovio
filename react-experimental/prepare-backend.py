"""Keep the proven native engine, add only a separate API entry and experimental storage."""
import pathlib,sys
root=pathlib.Path(sys.argv[1])
p=root/"windows-full-copy/native"
ctx=p/"src/main/kotlin/android/content/Context.kt"
s=ctx.read_text(encoding="utf-8").replace('"Groovio/native"','"Groovio/react-experimental"').replace('"Music/Groovio"','"Music/Groovio React Experimental"').replace('"Downloads/Groovio"','"Downloads/Groovio React Experimental"')
ctx.write_text(s,encoding="utf-8")
vm=p/"platform-replacements/PlayerViewModel.kt"
s=vm.read_text(encoding="utf-8")
s=s.replace("    fun seekTo(ms: Long)", "    fun setReactVolume(value:Float) { controller?.setUserGain(value) }\n    fun seekTo(ms: Long)")
vm.write_text(s,encoding="utf-8")
player=p/"src/main/kotlin/androidx/media3/exoplayer/ExoPlayer.kt"
s=player.read_text(encoding="utf-8")
s=s.replace("    override var volume:Float=1f","    private var userGain=1f\n    fun setUserGain(v:Float){userGain=v.coerceIn(0f,1f);engine?.gain((volume*userGain*100).toInt())}\n    override var volume:Float=1f").replace("engine?.gain((field*100).toInt())","engine?.gain((field*userGain*100).toInt())").replace("next.gain((volume*100).toInt())","next.gain((volume*userGain*100).toInt())")
player.write_text(s,encoding="utf-8")
