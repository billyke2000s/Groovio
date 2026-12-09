package android.content.pm
class Signature(private val value:String){fun toCharsString()=value}
class SigningInfo(val apkContentsSigners:Array<Signature>)
class PackageInfo(val packageName:String,val longVersionCode:Long,val versionCode:Int,
    val signingInfo:SigningInfo?=null,val signatures:Array<Signature>?=null)
class PackageManager {
    // Never accept or install an Android APK on the Windows JVM.
    fun getPackageInfo(packageName:String,flags:Int)=PackageInfo(packageName,0,0)
    fun getPackageArchiveInfo(path:String,flags:Int):PackageInfo?=null
    fun canRequestPackageInstalls()=false
    companion object {
        const val PERMISSION_GRANTED=0;const val PERMISSION_DENIED=-1
        const val GET_SIGNING_CERTIFICATES=0x08000000;const val GET_SIGNATURES=64
    }
}
