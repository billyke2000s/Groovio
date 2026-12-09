package android.annotation
@Target(AnnotationTarget.CLASS,AnnotationTarget.FUNCTION,AnnotationTarget.PROPERTY)
annotation class SuppressLint(vararg val value:String)
