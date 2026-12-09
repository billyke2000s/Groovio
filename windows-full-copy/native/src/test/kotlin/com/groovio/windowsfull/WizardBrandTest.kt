package com.groovio.windowsfull

import com.groovio.desktop.WindowsBrand
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.*

class WizardBrandTest {
    @Test fun wizardArtworkUsesOriginalGroovioMark() {
        val directory=Files.createTempDirectory("groovio-wizard").toFile()
        try {
            WindowsBrand.writeWizardImages(directory)
            val large=ImageIO.read(directory.resolve("wizard-large.bmp"))
            val small=ImageIO.read(directory.resolve("wizard-small.bmp"))
            assertEquals(328,large.width);assertEquals(628,large.height)
            assertEquals(110,small.width);assertEquals(110,small.height)
            assertTrue((0 until small.width).any { x -> (0 until small.height).any { y -> (small.getRGB(x,y) and 0xffffff)==0xff7470 } })
        }finally{directory.deleteRecursively()}
    }
}
