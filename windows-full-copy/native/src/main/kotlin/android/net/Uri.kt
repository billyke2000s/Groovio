package android.net

import java.io.File
data class Uri private constructor(private val raw:String) {
    val host:String? get()=runCatching { java.net.URI(raw).host }.getOrNull()
    val scheme:String? get()=runCatching { java.net.URI(raw).scheme }.getOrNull()
    override fun toString()=raw
    companion object {
        fun parse(value:String)=Uri(value)
        fun fromFile(file:File)=Uri(file.toURI().toASCIIString())
    }
}
