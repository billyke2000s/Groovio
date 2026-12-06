package com.groovio.app.ui.settings

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.groovio.app.GroovioApplication
import com.groovio.app.ui.theme.GroovioColors

private val Danger = Color(0xFFFF4D4D)
private val DangerBackground = Color(0xFF3A1010)

/** Google's sign-in page, returning to YouTube (as InnerTune-style apps do). */
private const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?ytbridge=1&continue=https%3A%2F%2Fwww.youtube.com%2F"

/**
 * Optional YouTube sign-in. A full-screen warning must be accepted first; then Google's own
 * page runs in a WebView (Groovio never sees the password). When the page lands on
 * youtube.com with a session, its cookies are saved and the WebView's copies are wiped.
 */
@Composable
fun YouTubeSignInScreen(onBack: () -> Unit, onSignedIn: () -> Unit) {
    var accepted by remember { mutableStateOf(false) }
    var showWebView by remember { mutableStateOf(false) }
    BackHandler { if (showWebView) showWebView = false else onBack() }

    Column(Modifier.fillMaxSize().background(GroovioColors.Background).systemBarsPadding()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (showWebView) showWebView = false else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
            }
            Text(
                if (showWebView) "Sign in with your THROWAWAY account" else "Sign in to YouTube",
                fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = if (showWebView) Danger else GroovioColors.Text,
            )
        }
        if (showWebView) SignInWebView(onSignedIn)
        else Warning(accepted, { accepted = it }, onContinue = { showWebView = true }, onCancel = onBack)
    }
}

@Composable
private fun Warning(accepted: Boolean, onAccept: (Boolean) -> Unit, onContinue: () -> Unit, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(DangerBackground, RoundedCornerShape(16.dp))
                .border(3.dp, Danger, RoundedCornerShape(16.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = Danger, modifier = Modifier.size(72.dp))
            Text(
                "USE A THROWAWAY ACCOUNT",
                color = Danger, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
            )
            Text(
                "Treat this account as if it is going to be banned.\nMake a brand-new one just for Groovio.",
                color = GroovioColors.Text, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
        Point("Groovio is not an official YouTube app. Signing in from it is against YouTube's terms, and Google can suspend or permanently ban the account without warning.")
        Point("A ban can take the whole Google account with it: Gmail, Drive, Photos, contacts and Play purchases. NEVER use your main or work account.")
        Point("Create a new Google account with nothing in it you would miss, and don't link it to your phone number or recovery email if you can avoid it.")
        Point("Groovio never sees your password. It saves YouTube's sign-in cookies on this phone only, in private app storage that is left out of backups. Anyone who got hold of them could use that account.")
        Point("The account is used only when YouTube refuses a song without it (bot checks, age limits). It doesn't fix blocks for good: YouTube can flag a signed-in account too.")
        Point("Signing out in Settings deletes the saved cookies.")

        Row(
            Modifier.fillMaxWidth().clickable { onAccept(!accepted) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(accepted, onAccept, colors = CheckboxDefaults.colors(checkedColor = Danger))
            Text("I'm using a new throwaway account and I accept that it may be banned.", fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = onContinue, enabled = accepted, modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
        ) { Text("Continue to Google sign-in", fontWeight = FontWeight.Bold) }
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel, stay signed out") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Point(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("•", color = Danger, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(text, fontSize = 15.sp, lineHeight = 21.sp)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SignInWebView(onSignedIn: () -> Unit) {
    val app = LocalContext.current.applicationContext as GroovioApplication
    var hint by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        hint?.let { Text(it, color = GroovioColors.Accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                clearWebSession()
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Google refuses some embedded browsers by their "; wv" marker.
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    webViewClient = object : WebViewClient() {
                        private var done = false
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) = check(url)
                        override fun onPageFinished(view: WebView?, url: String?) = check(url)
                        private fun check(url: String?) {
                            if (done) return
                            val host = url?.let { runCatching { android.net.Uri.parse(it).host }.getOrNull() } ?: return
                            if (host != "youtube.com" && !host.endsWith(".youtube.com")) return
                            val cookies = CookieManager.getInstance().getCookie("https://www.youtube.com")
                            if (app.youtubeAccount.save(cookies)) {
                                done = true
                                clearWebSession()
                                app.youtube.clearCache()
                                onSignedIn()
                            } else {
                                hint = "Not signed in yet. Finish signing in with your throwaway account."
                            }
                        }
                    }
                    loadUrl(SIGN_IN_URL)
                }
            },
            onRelease = { it.stopLoading(); it.destroy() },
        )
    }
}

/** Removes every cookie and stored page from Groovio's WebView (the saved session is separate). */
fun clearWebSession() {
    CookieManager.getInstance().removeAllCookies(null)
    CookieManager.getInstance().flush()
    WebStorage.getInstance().deleteAllData()
}
