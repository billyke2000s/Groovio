package com.groovio.desktop

import java.util.concurrent.TimeUnit

internal object WindowsNetwork {
    // The Windows internet connection profile reports whether data is metered.
    // Unknown or inaccessible profiles fail closed for the optional download policy.
    fun isUnmetered(): Boolean = runCatching {
        if (!System.getProperty("os.name").startsWith("Windows", true)) return false
        val command = "[void][Windows.Networking.Connectivity.NetworkInformation,Windows.Networking.Connectivity,ContentType=WindowsRuntime]; \$p=[Windows.Networking.Connectivity.NetworkInformation]::GetInternetConnectionProfile(); if(\$p -and \$p.GetConnectionCost().NetworkCostType -eq 'Unrestricted'){Write-Output 'Unrestricted'}"
        val process = ProcessBuilder("powershell.exe","-NoLogo","-NoProfile","-NonInteractive","-Command",command).redirectErrorStream(true).start()
        if (!process.waitFor(5, TimeUnit.SECONDS)) { process.destroyForcibly(); return false }
        process.exitValue() == 0 && process.inputStream.bufferedReader().use { it.readText().trim() } == "Unrestricted"
    }.getOrDefault(false)
}
