package com.groovio.desktop

import kotlin.test.*

class WindowsUpdatesTest {
    @Test fun requiresNewerVerifiedRelease() {
        val hash = "a".repeat(64)
        val tag = "windows-preview-123-2"
        val json = """[{"tag_name":"$tag","assets":[{"name":"Groovio-Windows-x64-portable.zip","browser_download_url":"https://github.com/billyke2000s/Groovio/releases/download/$tag/Groovio-Windows-x64-portable.zip","digest":"sha256:$hash","size":100}]}]"""
        assertEquals(123L, WindowsUpdates.parse(json, 123L, 1)?.run)
        assertNull(WindowsUpdates.parse(json, 123L, 2))
        assertNull(WindowsUpdates.parse(json.replace(hash, "invalid"), 0, 0))
        assertNull(WindowsUpdates.parse(json.replace("github.com", "example.com"), 0, 0))
    }
}
