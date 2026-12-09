package android.os
import java.io.File
class Bundle
/** Compatibility level of this adapter, not the Windows version. */
object Build {
    object VERSION { const val SDK_INT=29 }
    object VERSION_CODES { const val O=26;const val P=28;const val Q=29;const val UPSIDE_DOWN_CAKE=34 }
}
object Environment {
    const val DIRECTORY_MUSIC="Music"
    const val DIRECTORY_DOWNLOADS="Downloads"
    fun getExternalStoragePublicDirectory(type:String):File {
        require(type in setOf(DIRECTORY_MUSIC,DIRECTORY_DOWNLOADS))
        return File(System.getProperty("user.home"),type)
    }
}
