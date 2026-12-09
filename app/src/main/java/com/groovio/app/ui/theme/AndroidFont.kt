package com.groovio.app.ui.theme
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import com.groovio.app.R

private val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs,
)

/**
 * Figtree: a free geometric sans close to Spotify's (paid) Circular. Downloaded once by
 * Google Play services; falls back to the system font on devices without them.
 */
private val figtree = GoogleFont("Figtree")
val GroovioFont = FontFamily(
    Font(googleFont = figtree, fontProvider = provider, weight = FontWeight.Normal),
    Font(googleFont = figtree, fontProvider = provider, weight = FontWeight.Medium),
    Font(googleFont = figtree, fontProvider = provider, weight = FontWeight.SemiBold),
    Font(googleFont = figtree, fontProvider = provider, weight = FontWeight.Bold),
    Font(googleFont = figtree, fontProvider = provider, weight = FontWeight.Black),
)

