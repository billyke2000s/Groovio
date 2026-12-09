package com.groovio.windowsfull

import android.content.Context
import androidx.compose.ui.graphics.asImageBitmap
import coil.imageLoader
import coil.compose.artworkSize
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlinx.coroutines.*
import kotlin.test.*

class WindowsArtworkPerformanceTest {
    @Test fun repeatedCoversReuseDecodedAndConvertedImages():Unit=runBlocking {
        val root=Files.createTempDirectory("groovio-cover-cache").toFile()
        try {
            Context(root.resolve("private"),root.resolve("music")).use{ctx->
                val source=root.resolve("cover.png")
                ImageIO.write(BufferedImage(2048,2048,BufferedImage.TYPE_INT_RGB),"png",source)
                val uri=ctx.contentResolver.grantSelectedFile(source)
                val request=ImageRequest.Builder(ctx).data(uri).size(128).build()
                val results=coroutineScope{(1..12).map{async(Dispatchers.Default){ctx.imageLoader.execute(request)}}.awaitAll()}
                val bitmap=assertIs<SuccessResult>(results.first()).drawable
                assertTrue(bitmap.width<=256)
                results.forEach{assertSame(bitmap,assertIs<SuccessResult>(it).drawable)}
                withContext(Dispatchers.Default){assertSame(bitmap.asImageBitmap(),bitmap.asImageBitmap())}
                ctx.imageLoader.memoryCache.clear()
                assertNotSame(bitmap,assertIs<SuccessResult>(ctx.imageLoader.execute(request)).drawable)
            }
        }finally{root.deleteRecursively()}
    }
    @Test fun thumbnailBucketsMatchActualLayout(){
        assertEquals(64,artworkSize(52))
        assertEquals(256,artworkSize(180))
        assertEquals(1024,artworkSize(800))
    }
}
