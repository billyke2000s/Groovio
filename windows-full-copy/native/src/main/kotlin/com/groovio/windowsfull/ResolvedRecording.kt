package com.groovio.windowsfull

/** A direct Windows media source: local path or URL with request metadata. */
data class ResolvedRecording(val location:String,val headers:Map<String,String> = emptyMap())
