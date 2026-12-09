package com.groovio.app.update

/** A newer Groovio release with a downloadable APK. */
data class AvailableUpdate(val version: String, val apkUrl: String, val pageUrl: String, val changes: String? = null)

