package com.groovio.windowsfull
object NativeUpdateGate {
    fun requireWindowsChannel() {
        throw java.io.IOException("The native Windows release channel is not available yet; Android APK updates are blocked")
    }
}
