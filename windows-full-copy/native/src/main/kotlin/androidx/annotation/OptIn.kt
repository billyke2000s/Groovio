package androidx.annotation
import kotlin.reflect.KClass
@Target(AnnotationTarget.CLASS,AnnotationTarget.FUNCTION,AnnotationTarget.PROPERTY,AnnotationTarget.FILE)
annotation class OptIn(vararg val markerClass:KClass<out Annotation>)
