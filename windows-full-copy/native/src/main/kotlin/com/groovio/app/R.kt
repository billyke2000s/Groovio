package com.groovio.app
object R {
    object drawable { const val groovio_mark=1;const val ic_stat_groovio=2 }
    object array { const val com_google_android_gms_fonts_certs=3 }
    object layout {const val widget_player=4}
    object id {
        const val widget_title=5;const val widget_artist=6;const val widget_play=7;const val widget_art=8
        const val widget_root=9;const val widget_next=10;const val widget_previous=11
    }
}
object BuildConfig {
    val VERSION_NAME=BuildConfig::class.java.getResourceAsStream("/windows-native-version.txt")?.bufferedReader()?.use{it.readText().trim()}?:"0.1.0"
    val VERSION_CODE=VERSION_NAME.substringAfterLast('.').toIntOrNull()?:0
}
