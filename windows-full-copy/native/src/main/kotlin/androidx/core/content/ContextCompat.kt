package androidx.core.content
import android.content.Context
import android.content.pm.PackageManager
import javax.swing.SwingUtilities
import java.util.concurrent.Executor
object ContextCompat {
    fun getMainExecutor(context:Context)=Executor { task->SwingUtilities.invokeLater(task) }
    fun checkSelfPermission(context:Context,permission:String):Int =
        if(permission in setOf(android.Manifest.permission.READ_MEDIA_AUDIO,android.Manifest.permission.READ_EXTERNAL_STORAGE)
            && (context.musicRoot.isDirectory || context.musicRoot.mkdirs()) && context.musicRoot.canRead())
            PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
}
