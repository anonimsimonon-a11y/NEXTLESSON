package kz.nextlesson.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kz.nextlesson.data.auth.TokenStore
import kz.nextlesson.data.bilim.BilimClassException
import kz.nextlesson.data.bilim.BilimClassService
import kz.nextlesson.data.bilim.Session
import kotlin.coroutines.resume

/**
 * Вход через настоящую страницу bilimclass.kz (на ней Cloudflare Turnstile).
 * Приложение не видит пароль: после входа оно читает только выданный сайтом токен
 * (localStorage "token") и refresh-куку, и сохраняет их в зашифрованном хранилище.
 */
class LoginActivity : ComponentActivity() {

    private var status by mutableStateOf("Войдите в BilimClass")
    private var webView: WebView? = null
    private var busy = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = TokenStore(this)
        val service = BilimClassService()

        setContent {
            BackHandler {
                val w = webView
                if (w != null && w.canGoBack()) w.goBack() else finish()
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF111722))
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Text(
                    status,
                    color = Color(0xFFA0AABA),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(16.dp),
                )
                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webView = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest,
                                ): Boolean = !(request.url.scheme == "https" && isAllowed(request.url.host))
                            }
                            loadUrl(LOGIN_URL)
                        }
                    },
                )
            }
        }

        lifecycleScope.launch {
            while (isActive) {
                delay(1000)
                val w = webView ?: continue
                if (busy || !isAllowed(w.url?.let { android.net.Uri.parse(it).host })) continue
                val token = w.evalString("(function(){try{return localStorage.getItem('token')||''}catch(e){return ''}})()")
                if (token.isNullOrEmpty() || token.count { it == '.' } != 2) continue

                busy = true
                status = "Вход выполнен, получаю данные…"
                val refresh = readRefreshCookie()
                try {
                    val profile = service.fetchProfile(token)
                    store.save(
                        Session(
                            accessToken = token,
                            refreshToken = refresh,
                            schoolId = profile.schoolId,
                            eduYear = profile.eduYear,
                            studentSchoolUuid = profile.studentSchoolUuid,
                            groupId = profile.groupId,
                        ),
                    )
                    setResult(RESULT_OK)
                    finish()
                    return@launch
                } catch (e: BilimClassException) {
                    status = when (e.kind) {
                        BilimClassException.Kind.UNSUPPORTED_ROLE -> "Это не аккаунт ученика. Войдите аккаунтом ученика."
                        BilimClassException.Kind.NETWORK -> "Нет связи. Проверьте интернет."
                        else -> "Не удалось получить данные: ${e.message}"
                    }
                    delay(5000)
                    busy = false
                }
            }
        }
    }

    private fun readRefreshCookie(): String? {
        val cookies = CookieManager.getInstance().getCookie("https://www.bilimclass.kz") ?: return null
        return cookies.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("r_t=") }
            ?.substringAfter("=")
            ?.let { if (it.contains('%')) android.net.Uri.decode(it) else it }
            ?.takeIf { it.isNotEmpty() }
    }

    private fun isAllowed(host: String?): Boolean {
        if (host == null) return false
        return host == "bilimclass.kz" || host.endsWith(".bilimclass.kz") ||
            host == "bilimland.kz" || host.endsWith(".bilimland.kz")
    }

    private suspend fun WebView.evalString(script: String): String? =
        suspendCancellableCoroutine { cont ->
            evaluateJavascript(script) { raw ->
                val value = try {
                    val el = Json.parseToJsonElement(raw ?: "null")
                    if (el is JsonNull) null else (el as? JsonPrimitive)?.content
                } catch (e: Exception) {
                    null
                }
                if (cont.isActive) cont.resume(value)
            }
        }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    private companion object {
        const val LOGIN_URL = "https://bilimclass.kz/login"
    }
}
