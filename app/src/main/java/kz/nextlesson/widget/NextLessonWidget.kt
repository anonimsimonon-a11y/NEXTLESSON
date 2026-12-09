package kz.nextlesson.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kz.nextlesson.MainActivity
import kz.nextlesson.R
import kz.nextlesson.data.SyncPrefs
import kz.nextlesson.data.SyncRepository
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.sync.SyncScheduler

private val Accent = Color(0xFF4D91FF)
private val TextMain = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFFA0AABA)
private val Warning = Color(0xFFFFD166)
private val Divider = Color(0x33FFFFFF)

/** Собирает модель виджета из кэша; используется и виджетом, и главным экраном. */
object WidgetDataSource {
    suspend fun load(context: Context): WidgetModel {
        val repo = SyncRepository(context)
        return WidgetModelBuilder.build(
            hasSession = repo.hasSession(),
            lessons = repo.lessons(),
            snap = SyncPrefs.snapshot(context),
            now = NextLessonResolver.nowAlmaty(),
        )
    }
}

class NextLessonWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val model = try {
            WidgetDataSource.load(context)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            WidgetModel.Message(
                "Ошибка загрузки данных",
                "${e.javaClass.simpleName}: ${e.message?.take(80)}",
                null,
            )
        }
        provideContent { GlanceTheme { WidgetContent(model) } }
    }

    /** Если отрисовка упала, показываем причину прямо на виджете, а не молча остаёмся со старым видом. */
    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val views = android.widget.RemoteViews(context.packageName, R.layout.widget_error)
        views.setTextViewText(
            R.id.widget_error_text,
            "Ошибка виджета: ${throwable.javaClass.simpleName}: ${throwable.message?.take(120)}",
        )
        android.appwidget.AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }
}

class NextLessonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodic(context)
        SyncScheduler.syncNow(context)
    }
}

/** Иконка обновления: показывает «синхронизация» и запускает загрузку. */
class RefreshCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        SyncPrefs.markSyncing(context)
        NextLessonWidget().updateAll(context)
        SyncScheduler.syncNow(context)
    }
}

@Composable
private fun WidgetContent(model: WidgetModel) {
    val compact = LocalSize.current.height < 140.dp
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(if (compact) 10.dp else 14.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        when (model) {
            is WidgetModel.LessonCard -> LessonCardContent(model, compact)
            is WidgetModel.Message -> MessageContent(model)
        }
    }
}

/** Шапка: синяя точка + «NextLesson» слева, плашка справа. */
@Composable
private fun Header(pill: @Composable () -> Unit) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.dot_accent),
            contentDescription = null,
            modifier = GlanceModifier.size(10.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            "NextLesson",
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = ColorProvider(TextSecondary), fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        pill()
    }
}

/** Плашка обратного отсчёта: тикает системой (Chronometer), без пробуждений приложения. */
@Composable
private fun CountdownPill(ms: Long, toEnd: Boolean) {
    val context = LocalContext.current
    val views = android.widget.RemoteViews(context.packageName, R.layout.widget_countdown)
    views.setChronometerCountDown(R.id.countdown_chrono, true)
    views.setChronometer(R.id.countdown_chrono, android.os.SystemClock.elapsedRealtime() + ms, null, true)
    views.setViewVisibility(R.id.countdown_prefix, if (toEnd) android.view.View.VISIBLE else android.view.View.GONE)
    AndroidRemoteViews(remoteViews = views)
}

@Composable
private fun TextPill(text: String) {
    Row(
        modifier = GlanceModifier
            .background(ImageProvider(R.drawable.bg_pill))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
private fun ColumnScope.LessonCardContent(m: WidgetModel.LessonCard, compact: Boolean) {
    Header {
        val ms = m.countdownMs
        when {
            ms != null -> CountdownPill(ms, m.countdownToEnd)
            m.dayChip != null -> TextPill(m.dayChip)
        }
    }
    Spacer(GlanceModifier.height(if (compact) 4.dp else 8.dp))
    Text(
        m.subject,
        style = TextStyle(
            color = ColorProvider(TextMain),
            fontSize = if (compact) 22.sp else 28.sp,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
    Spacer(GlanceModifier.height(if (compact) 2.dp else 6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(20.dp))
        Spacer(GlanceModifier.width(8.dp))
        Text(
            m.timeRange,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = 18.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        if (m.room != null) {
            Spacer(GlanceModifier.width(12.dp))
            Box(GlanceModifier.width(1.dp).height(20.dp).background(ColorProvider(Divider))) {}
            Spacer(GlanceModifier.width(12.dp))
            Image(ImageProvider(R.drawable.ic_door), null, GlanceModifier.size(20.dp))
            Spacer(GlanceModifier.width(6.dp))
            Text(
                m.room,
                style = TextStyle(color = ColorProvider(TextSecondary), fontSize = 18.sp),
                maxLines = 1,
            )
        }
    }
    Spacer(GlanceModifier.height(if (compact) 4.dp else 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = GlanceModifier.size(if (compact) 30.dp else 38.dp).background(ImageProvider(R.drawable.bg_circle)),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(R.drawable.ic_cap), null, GlanceModifier.size(if (compact) 16.dp else 20.dp))
        }
        Spacer(GlanceModifier.width(10.dp))
        Text(
            m.homeworkShort,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary),
                fontSize = if (m.hasHomework) 14.sp else 16.sp,
            ),
            maxLines = if (compact) 1 else 2,
        )
    }
    Spacer(GlanceModifier.defaultWeight())
    Footer(m.footer, m.banner)
}

@Composable
private fun ColumnScope.MessageContent(m: WidgetModel.Message) {
    Header {}
    Spacer(GlanceModifier.height(8.dp))
    Text(
        m.title,
        style = TextStyle(color = ColorProvider(TextMain), fontSize = 20.sp, fontWeight = FontWeight.Bold),
        maxLines = 2,
    )
    Text(
        m.text,
        style = TextStyle(color = ColorProvider(TextSecondary), fontSize = 13.sp),
        maxLines = 3,
    )
    Spacer(GlanceModifier.defaultWeight())
    if (m.footer != null) Footer(m.footer, m.banner)
}

/** Нижняя строка: значок обновления (кнопка) + «Обновлено 13:37». */
@Composable
private fun Footer(footer: String, banner: String?) {
    if (banner != null) {
        Text(
            banner,
            style = TextStyle(color = ColorProvider(Warning), fontSize = 11.sp),
            maxLines = 1,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Обновить",
            modifier = GlanceModifier.size(24.dp).clickable(actionRunCallback<RefreshCallback>()),
        )
        Spacer(GlanceModifier.width(10.dp))
        Text(
            footer,
            style = TextStyle(color = ColorProvider(TextSecondary), fontSize = 12.sp),
            maxLines = 1,
        )
    }
}
