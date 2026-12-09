package com.groovio.app.ui.home
object HomeCardPolicy {
    fun key(section: String, id: String): String = "$section:$id"
    fun visible(hidden: Set<String>, section: String, id: String): Boolean = key(section,id) !in hidden
}
