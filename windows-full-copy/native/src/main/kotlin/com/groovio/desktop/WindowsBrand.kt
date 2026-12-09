package com.groovio.desktop

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

/** Existing Windows coral G, shared by tray, window and executable. */
internal object WindowsBrand {
    fun image(size: Int): BufferedImage {
        val img = BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB)
        val g=img.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
            g.scale(size/32.0,size/32.0)
            g.color=Color(255,116,112); g.fillRoundRect(0,0,32,32,12,12)
            g.color=Color(18,18,21); g.font=Font("SansSerif",Font.BOLD,24); g.drawString("G",6,25)
        } finally { g.dispose() }
        return img
    }
    /** Artwork displayed INSIDE Inno Setup, distinct from its executable icon. */
    fun writeWizardImages(directory: File) {
        directory.mkdirs()
        fun bitmap(name: String, width: Int, height: Int, large: Boolean) {
            val canvas = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val g = canvas.createGraphics()
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                g.color = if (large) Color(18,18,21) else Color.WHITE
                g.fillRect(0, 0, width, height)
                val side = if (large) 156 else 88
                val x = (width - side) / 2
                val y = if (large) (height - side) / 2 - 34 else (height - side) / 2
                g.drawImage(image(side), x, y, null)
                if (large) {
                    g.color = Color(245,245,247)
                    g.font = Font("SansSerif", Font.BOLD, 38)
                    val title = "Groovio"
                    g.drawString(title, (width - g.fontMetrics.stringWidth(title))/2, y + side + 64)
                }
            } finally { g.dispose() }
            check(ImageIO.write(canvas, "bmp", File(directory,name))) { "BMP encoder unavailable" }
        }
        bitmap("wizard-large.bmp",328,628,true)
        bitmap("wizard-small.bmp",110,110,false)
    }

    fun writeIco(file: File) {
        val sizes=listOf(16,32,48,64,128,256)
        val images=sizes.map { size -> ByteArrayOutputStream().also { ImageIO.write(image(size),"png",it) }.toByteArray() }
        val header=ByteBuffer.allocate(6+16*sizes.size).order(ByteOrder.LITTLE_ENDIAN)
        header.putShort(0); header.putShort(1); header.putShort(sizes.size.toShort())
        var offset=header.capacity()
        for(i in sizes.indices) {
            header.put((sizes[i] % 256).toByte()); header.put((sizes[i] % 256).toByte())
            header.put(0); header.put(0); header.putShort(1); header.putShort(32)
            header.putInt(images[i].size); header.putInt(offset); offset+=images[i].size
        }
        file.parentFile?.mkdirs()
        file.outputStream().use { out -> out.write(header.array()); images.forEach { out.write(it) } }
    }
}
