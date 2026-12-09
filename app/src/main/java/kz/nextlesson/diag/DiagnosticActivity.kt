package kz.nextlesson.diag

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * Экран диагностики. Пользователь сам входит на настоящей странице bilimclass.kz.
 * Приложение не видит пароль и не сохраняет токены: запись содержит только структуру запросов/ответов.
 */
class DiagnosticActivity : ComponentActivity() {

    private val entries = mutableStateListOf<String>()
    private val seen = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null

    inner class Bridge {
        @JavascriptInterface
        fun record(json: String) {
            main.post { add(json) }
        }
    }

    private fun add(json: String) {
        try {
            val o = JSONObject(json)
            val key = o.optString("m") + " " + o.optString("u") + " " + o.optInt("s") +
                " " + o.optString("q") + " " + o.optString("x").hashCode()
            if (entries.size >= MAX_ENTRIES || !seen.add(key)) return
            entries.add(format(o))
        } catch (_: Exception) {
        }
    }

    private fun format(o: JSONObject): String {
        val sb = StringBuilder()
        sb.append(o.optString("m")).append(' ').append(o.optString("u"))
        val q = o.optString("q")
        if (q.isNotEmpty()) sb.append('?').append(q)
        sb.append(" -> ").append(o.optInt("s")).append('\n')
        val x = o.optString("x")
        if (x.isNotEmpty()) {
            sb.append("  ").append(x).append('\n')
            return sb.toString()
        }
        val a = o.optString("a")
        if (a.isNotEmpty() && a != "null") sb.append("  authorization: ").append(a).append('\n')
        val h = o.optJSONArray("h")
        if (h != null && h.length() > 0) sb.append("  req-headers: ").append(h.toString()).append('\n')
        val rb = o.opt("rb")
        if (rb != null && rb != JSONObject.NULL) sb.append("  req-body: ").append(rb.toString()).append('\n')
        sb.append("  content-type: ").append(o.optString("ct")).append('\n')
        sb.append("  response: ").append(o.opt("b")?.toString() ?: "").append('\n')
        val text = sb.toString()
        val limit = when { o.optString("m") == "SCAN" -> 9000; o.optString("u").contains("/schedule") -> SCHEDULE_CHARS; else -> MAX_ENTRY_CHARS }
        return if (text.length > limit) text.take(limit) + "\n  ...(обрезано)\n" else text
    }

    private fun report(): String =
        "NextLesson diagnostics\n" + entries.joinToString("\n")

    private fun isAllowedHost(host: String?): Boolean {
        if (host == null) return false
        return host == "bilimclass.kz" || host.endsWith(".bilimclass.kz") ||
            host == "bilimland.kz" || host.endsWith(".bilimland.kz")
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF111722),
                    surface = Color(0xFF202938),
                    primary = Color(0xFF4D91FF),
                    onBackground = Color.White,
                    onSurface = Color.White,
                ),
            ) {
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
                        "Диагностика BilimClass",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                    )
                    Text(
                        "1) Нажмите «Выйти» и войдите заново. 2) Откройте расписание, затем соседнюю неделю. 3) Нажмите «Код», подождите 30 секунд. 4) «Копировать» и отправьте отчёт в чат. " +
                            "Записано запросов: ${entries.size}. Пароли, токены и значения в отчёт не попадают.",
                        color = Color(0xFFA0AABA),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    val colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF202938))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(onClick = { copyReport() }, colors = colors, modifier = Modifier.weight(1f)) { Text("Копировать", fontSize = 13.sp, maxLines = 1) }
                        Button(onClick = { shareReport() }, colors = colors, modifier = Modifier.weight(1f)) { Text("Поделиться", fontSize = 13.sp, maxLines = 1) }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Button(onClick = { scanSite() }, colors = colors, modifier = Modifier.weight(1f)) { Text("Код", fontSize = 13.sp, maxLines = 1) }
                        Button(onClick = { clearSession() }, colors = colors, modifier = Modifier.weight(1f)) { Text("Выйти", fontSize = 13.sp, maxLines = 1) }
                    }
                    AndroidView(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        factory = { ctx -> createWebView(ctx) },
                    )
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun createWebView(ctx: android.content.Context): WebView {
        val w = WebView(ctx)
        webView = w
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.addJavascriptInterface(Bridge(), DiagScript.BRIDGE_NAME)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(w, DiagScript.SOURCE, setOf("*"))
        }

        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // Мост доступен только страницам BilimClass: чужие адреса не открываем.
                val host = request.url.host
                if (request.url.scheme != "https" || !isAllowedHost(host)) {
                    Toast.makeText(ctx, "Переход на $host заблокирован", Toast.LENGTH_SHORT).show()
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                // Запасной путь, если DOCUMENT_START_SCRIPT не поддерживается (скрипт идемпотентен).
                view.evaluateJavascript(DiagScript.SOURCE, null)
            }
        }
        w.loadUrl(START_URL)
        return w
    }

    private fun copyReport() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("NextLesson diagnostics", report()))
        Toast.makeText(this, "Скопировано: ${entries.size} запросов", Toast.LENGTH_SHORT).show()
    }

    private fun shareReport() {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, report())
        }
        startActivity(Intent.createChooser(i, "Отчёт диагностики"))
    }

    private fun scanSite() {
        webView?.evaluateJavascript("window.__nlScan && window.__nlScan()", null)
        Toast.makeText(this, "Сканирование запущено, подождите пару секунд", Toast.LENGTH_SHORT).show()
    }

    private fun clearSession() {
        val w = webView ?: return
        // Полная очистка: куки, хранилище страницы, кэш, история. Затем чистая страница входа.
        w.evaluateJavascript(
            "try{localStorage.clear();sessionStorage.clear();" +
                "if(indexedDB&&indexedDB.databases){indexedDB.databases().then(function(l){l.forEach(function(d){indexedDB.deleteDatabase(d.name)})})}}catch(e){}",
            null,
        )
        WebStorage.getInstance().deleteAllData()
        w.clearCache(true)
        w.clearHistory()
        w.clearFormData()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            main.post {
                seen.clear()
                entries.clear()
                w.loadUrl("about:blank")
                w.loadUrl(START_URL)
                Toast.makeText(this, "Сессия очищена. Войдите заново", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    private companion object {
        const val START_URL = "https://bilimclass.kz/login"
        const val MAX_ENTRIES = 300
        const val MAX_ENTRY_CHARS = 2500
        const val SCHEDULE_CHARS = 12000
    }
}
