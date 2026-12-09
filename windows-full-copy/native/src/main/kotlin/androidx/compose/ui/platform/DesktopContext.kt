package androidx.compose.ui.platform
import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
val LocalContext = staticCompositionLocalOf<Context> { error("Groovio Windows context is not installed") }

val LocalConfiguration = staticCompositionLocalOf<android.content.res.Configuration> { android.content.res.Configuration(android.content.res.Configuration.ORIENTATION_PORTRAIT) }
