package com.groovio.windowsfull

import com.groovio.desktop.WindowsBrand
import java.nio.file.Files
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.*

class WizardBrandTest {
    @Test fun executableIconStillUsesOriginalGroovioMark() {
        val directory=Files.createTempDirectory("groovio-icon").toFile()
        try {
            val file=directory.resolve("groovio.ico")
            WindowsBrand.writeIco(file)
            val header=ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0,header.short.toInt())
            assertEquals(1,header.short.toInt())
            assertEquals(6,header.short.toInt())
        }finally{directory.deleteRecursively()}
    }
}
