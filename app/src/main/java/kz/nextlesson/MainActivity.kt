package kz.nextlesson

import kz.nextlesson.widget.updateAllWidgets
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kz.nextlesson.data.SyncPrefs
import kz.nextlesson.data.SyncRepository
import kz.nextlesson.diag.DiagnosticActivity
import kz.nextlesson.sync.SyncScheduler
import kz.nextlesson.ui.LoginActivity
import kz.nextlesson.widget.NextLessonWidget
import kz.nextlesson.widget.WidgetDataSource
import kz.nextlesson.widget.WidgetModel

private val Bg = Color(0xFF111722)
private val Surface = Color(0xFF202938)
private val Accent = Color(0xFF4D91FF)
private val Secondary = Color(0xFFA0AABA)
private val Warning = Color(0xFFFFD166)

class MainActivity : ComponentActivity() {

    private lateinit var repo: SyncRepository
    private var model by mutableStateOf<WidgetModel?>(null)
    private var busy by mutableStateOf(false)
    private var debug by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = SyncRepository(this)
        setContent {
            Home(
                model = model,
                busy = busy,
                debug = debug,
                connected = repo.hasSession(),
                onLogin = { startActivity(Intent(this, LoginActivity::class.java)) },
                onSync = { sync() },
                onLogout = { logout() },
                onDiagnostics = { startActivity(Intent(this, DiagnosticActivity::class.java)) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            // Сначала мгновенно показываем сохранённые данные, затем обновляем.
            model = WidgetDataSource.load(this@MainActivity)
            refreshDebug()
            if (repo.hasSession()) {
                SyncScheduler.ensurePeriodic(this@MainActivity)
                sync()
            }
        }
    }

    private fun sync() {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try {
                repo.sync()
                model = WidgetDataSource.load(this@MainActivity)
                refreshDebug()
                updateAllWidgets(this@MainActivity)
                SyncScheduler.scheduleBoundary(this@MainActivity)
            } finally {
                busy = false
            }
        }
    }

    private suspend fun refreshDebug() {
        debug = SyncPrefs.debugLine(this) + "; в кэше уроков=" + repo.lessons().size
    }

    private fun logout() {
        lifecycleScope.launch {
            repo.logout()
            model = WidgetDataSource.load(this@MainActivity)
            updateAllWidgets(this@MainActivity)
        }
    }
}

@Composable
private fun Home(
    model: WidgetModel?,
    busy: Boolean,
    debug: String,
    connected: Boolean,
    onLogin: () -> Unit,
    onSync: () -> Unit,
    onLogout: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("NextLesson", color = Color.White, fontSize = 22.sp)
        Text(
            if (connected) "BilimClass: подключено" else "BilimClass: не подключено",
            color = if (connected) Color(0xFF7BD88F) else Warning,
            fontSize = 13.sp,
        )

        when (model) {
            null -> Text("Загрузка…", color = Secondary, fontSize = 16.sp)
            is WidgetModel.LessonCard -> Card {
                Text(model.label, color = Accent, fontSize = 12.sp)
                Text(model.subject, color = Color.White, fontSize = 26.sp)
                Text(model.time, color = Secondary, fontSize = 16.sp)
                Text("HOMEWORK", color = Accent, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Text(
                    model.homeworkFull,
                    color = if (model.hasHomework) Color.White else Secondary,
                    fontSize = 16.sp,
                )
                model.banner?.let { Text(it, color = Warning, fontSize = 12.sp) }
                Text(model.footer, color = Secondary, fontSize = 12.sp)
            }
            is WidgetModel.Message -> Card {
                Text(model.title, color = Color.White, fontSize = 20.sp)
                Text(model.text, color = Secondary, fontSize = 15.sp)
                model.banner?.let { Text(it, color = Warning, fontSize = 12.sp) }
                model.footer?.let { Text(it, color = Secondary, fontSize = 12.sp) }
            }
        }

        if (!connected) {
            Button(onClick = onLogin) { Text("Войти в BilimClass") }
        } else {
            Button(onClick = onSync, enabled = !busy) { Text(if (busy) "Синхронизация…" else "Обновить") }
            Button(onClick = onLogin, colors = ButtonDefaults.buttonColors(containerColor = Surface)) {
                Text("Войти заново")
            }
            Button(onClick = onLogout, colors = ButtonDefaults.buttonColors(containerColor = Surface)) {
                Text("Выйти из аккаунта")
            }
        }
        if (debug.isNotEmpty()) Text("Синхронизация: $debug", color = Secondary, fontSize = 11.sp)
        Text(
            "Виджет: долгое нажатие на рабочем столе → Виджеты → NextLesson.",
            color = Secondary,
            fontSize = 12.sp,
        )
        Button(onClick = onDiagnostics, colors = ButtonDefaults.buttonColors(containerColor = Surface)) {
            Text("Диагностика BilimClass")
        }
    }
}

@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}
