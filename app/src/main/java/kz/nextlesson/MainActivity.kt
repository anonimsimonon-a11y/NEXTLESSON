package kz.nextlesson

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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kz.nextlesson.data.auth.TokenStore
import kz.nextlesson.data.bilim.BilimClassException
import kz.nextlesson.data.bilim.BilimClassService
import kz.nextlesson.data.bilim.Jwt
import kz.nextlesson.data.bilim.Session
import kz.nextlesson.diag.DiagnosticActivity
import kz.nextlesson.domain.Homework
import kz.nextlesson.domain.HomeworkMatcher
import kz.nextlesson.domain.HomeworkMode
import kz.nextlesson.domain.LessonState
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.domain.TimedLesson
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private sealed interface Ui {
    data object NoSession : Ui
    data object Loading : Ui
    data class Error(val text: String, val needLogin: Boolean) : Ui
    data class Ready(
        val state: LessonState,
        val homework: Homework?,
        val updatedAt: LocalDateTime,
    ) : Ui
}

class MainActivity : ComponentActivity() {

    private lateinit var store: TokenStore
    private val service = BilimClassService()
    private var ui by mutableStateOf<Ui>(Ui.NoSession)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TokenStore(this)
        setContent {
            Home(
                ui = ui,
                onLogin = { startActivity(Intent(this, kz.nextlesson.ui.LoginActivity::class.java)) },
                onRefresh = { refresh() },
                onLogout = { store.clear(); ui = Ui.NoSession },
                onDiagnostics = { startActivity(Intent(this, DiagnosticActivity::class.java)) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (store.load() == null) ui = Ui.NoSession else if (ui is Ui.NoSession) refresh()
    }

    private fun refresh() {
        val session: Session = store.load() ?: run { ui = Ui.NoSession; return }
        if (Jwt.isExpired(session.accessToken, System.currentTimeMillis() / 1000)) {
            ui = Ui.Error("Сессия истекла (токен BilimClass живёт 3 часа). Войдите снова.", needLogin = true)
            return
        }
        ui = Ui.Loading
        lifecycleScope.launch {
            ui = try {
                val today = LocalDate.now(NextLessonResolver.ZONE)
                // Текущая неделя и две следующие: хватает для выходных и коротких каникул.
                val days = (0L..2L).flatMap { service.fetchWeek(session, today.plusWeeks(it)) }
                val lessons = days.filterNot { it.isHoliday }.flatMap { it.lessons }
                val state = NextLessonResolver.resolve(lessons, NextLessonResolver.nowAlmaty())
                val target = when (state) {
                    is LessonState.Current -> state.lesson
                    is LessonState.Upcoming -> state.lesson
                    LessonState.NoLessons -> null
                }
                val hw = target?.let {
                    HomeworkMatcher.homeworkFor(it.lesson, lessons, HomeworkMode.ON_LESSON)
                }
                Ui.Ready(state, hw, NextLessonResolver.nowAlmaty())
            } catch (e: BilimClassException) {
                when (e.kind) {
                    BilimClassException.Kind.AUTH_EXPIRED, BilimClassException.Kind.FORBIDDEN ->
                        Ui.Error("Нужно войти снова: ${e.message}", needLogin = true)
                    else -> Ui.Error(e.message ?: "Ошибка", needLogin = false)
                }
            } catch (e: Exception) {
                Ui.Error("Неожиданная ошибка", needLogin = false)
            }
        }
    }
}

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private val DM = DateTimeFormatter.ofPattern("dd.MM")

@Composable
private fun Home(
    ui: Ui,
    onLogin: () -> Unit,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    val card = Color(0xFF202938)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111722))
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("NEXT LESSON", color = Color(0xFF4D91FF), fontSize = 13.sp)

        when (ui) {
            Ui.NoSession -> {
                Text("BilimClass не подключён", color = Color.White, fontSize = 22.sp)
                Button(onClick = onLogin) { Text("Войти в BilimClass") }
            }
            Ui.Loading -> Text("Загружаю расписание…", color = Color(0xFFA0AABA), fontSize = 16.sp)
            is Ui.Error -> {
                Text(ui.text, color = Color(0xFFFFD166), fontSize = 16.sp)
                if (ui.needLogin) Button(onClick = onLogin) { Text("Войти снова") }
                else Button(onClick = onRefresh) { Text("Повторить") }
            }
            is Ui.Ready -> LessonCard(ui, card)
        }

        if (ui is Ui.Ready) {
            Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = card)) {
                Text("Обновить")
            }
        }
        if (ui !is Ui.NoSession) {
            Button(onClick = onLogout, colors = ButtonDefaults.buttonColors(containerColor = card)) {
                Text("Выйти из аккаунта")
            }
        }
        Button(onClick = onDiagnostics, colors = ButtonDefaults.buttonColors(containerColor = card)) {
            Text("Диагностика BilimClass")
        }
    }
}

@Composable
private fun LessonCard(ui: Ui.Ready, card: Color) {
    val (label, lesson) = when (val s = ui.state) {
        is LessonState.Current -> "Идёт сейчас" to s.lesson
        is LessonState.Upcoming ->
            (if (s.today) "Следующий урок" else "Ближайший учебный день: " + s.lesson.lesson.date.format(DM)) to s.lesson
        LessonState.NoLessons -> {
            Text(
                "Уроков в ближайшие недели не найдено (возможно, каникулы).",
                color = Color.White,
                fontSize = 18.sp,
            )
            return
        }
    }
    lesson as TimedLesson
    Column(
        Modifier
            .fillMaxWidth()
            .background(card, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = Color(0xFFA0AABA), fontSize = 13.sp)
        Text(lesson.lesson.subject, color = Color.White, fontSize = 26.sp)
        val room = lesson.lesson.room?.let { " · Кабинет $it" } ?: ""
        Text(
            "${lesson.start.format(HM)}–${lesson.end.format(HM)}$room",
            color = Color(0xFFA0AABA),
            fontSize = 16.sp,
        )
        Text("HOMEWORK", color = Color(0xFF4D91FF), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        val hw = ui.homework
        Text(
            when {
                hw == null -> "ДЗ не задано"
                hw.text.isNotBlank() -> hw.text
                else -> "Задание во вложении (откройте BilimClass)"
            },
            color = Color.White,
            fontSize = 16.sp,
        )
        Text("Обновлено ${ui.updatedAt.format(HM)}", color = Color(0xFFA0AABA), fontSize = 12.sp)
    }
}
