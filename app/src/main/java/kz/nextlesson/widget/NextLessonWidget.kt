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

/**
 * Масштаб по реальной высоте виджета (базовая раскладка рассчитана на 150dp) и независимость шрифтов
 * от системного размера текста: иначе на телефоне с крупным шрифтом содержимое не помещается.
 */
private class Dims(val k: Float, private val fontScale: Float) {
    fun sp(x: Float) = (x * k / fontScale).sp
    fun dp(x: Float) = (x * k).dp
}

@Composable
private fun WidgetContent(model: WidgetModel) {
    val context = LocalContext.current
    val h = LocalSize.current.height.value
    val d = Dims((h / 150f).coerceIn(0.6f, 1.25f), context.resources.configuration.fontScale.coerceAtLeast(0.5f))
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(horizontal = d.dp(14f), vertical = d.dp(10f))
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        when (model) {
            is WidgetModel.LessonCard -> LessonCardContent(model, d)
            is WidgetModel.Message -> MessageContent(model, d)
        }
    }
}

/** Шапка: синяя точка + «NextLesson» слева, плашка справа. */
@Composable
private fun Header(d: Dims, pill: @Composable () -> Unit) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.dot_accent),
            contentDescription = null,
            modifier = GlanceModifier.size(d.dp(9f)),
        )
        Spacer(GlanceModifier.width(d.dp(7f)))
        Text(
            "NextLesson",
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(13f), fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        pill()
    }
}

/** Плашка обратного отсчёта: тикает системой (Chronometer), без пробуждений приложения. */
@Composable
private fun CountdownPill(ms: Long, toEnd: Boolean, d: Dims) {
    val context = LocalContext.current
    val fontScale = context.resources.configuration.fontScale.coerceAtLeast(0.5f)
    val views = android.widget.RemoteViews(context.packageName, R.layout.widget_countdown)
    views.setChronometerCountDown(R.id.countdown_chrono, true)
    views.setChronometer(R.id.countdown_chrono, android.os.SystemClock.elapsedRealtime() + ms, null, true)
    views.setTextViewTextSize(R.id.countdown_chrono, android.util.TypedValue.COMPLEX_UNIT_SP, 14f * d.k / fontScale)
    views.setTextViewTextSize(R.id.countdown_prefix, android.util.TypedValue.COMPLEX_UNIT_SP, 11f * d.k / fontScale)
    views.setViewVisibility(R.id.countdown_prefix, if (toEnd) android.view.View.VISIBLE else android.view.View.GONE)
    AndroidRemoteViews(remoteViews = views)
}

@Composable
private fun TextPill(text: String, d: Dims) {
    Row(
        modifier = GlanceModifier
            .background(ImageProvider(R.drawable.bg_pill))
            .padding(horizontal = d.dp(10f), vertical = d.dp(4f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(13f), fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

@Composable
private fun ColumnScope.LessonCardContent(m: WidgetModel.LessonCard, d: Dims) {
    Header(d) {
        val ms = m.countdownMs
        when {
            ms != null -> CountdownPill(ms, m.countdownToEnd, d)
            m.dayChip != null -> TextPill(m.dayChip, d)
        }
    }
    Spacer(GlanceModifier.height(d.dp(3f)))
    Text(
        m.subject,
        style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(22f), fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
    Spacer(GlanceModifier.height(d.dp(2f)))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(17f)))
        Spacer(GlanceModifier.width(d.dp(7f)))
        Text(
            m.timeRange,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(15f), fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        if (m.room != null) {
            Spacer(GlanceModifier.width(d.dp(10f)))
            Box(GlanceModifier.width(1.dp).height(d.dp(16f)).background(ColorProvider(Divider))) {}
            Spacer(GlanceModifier.width(d.dp(10f)))
            Image(ImageProvider(R.drawable.ic_door), null, GlanceModifier.size(d.dp(17f)))
            Spacer(GlanceModifier.width(d.dp(5f)))
            Text(
                m.room,
                style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(15f)),
                maxLines = 1,
            )
        }
    }
    Spacer(GlanceModifier.height(d.dp(4f)))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = GlanceModifier.size(d.dp(28f)).background(ImageProvider(R.drawable.bg_circle)),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(R.drawable.ic_cap), null, GlanceModifier.size(d.dp(15f)))
        }
        Spacer(GlanceModifier.width(d.dp(8f)))
        Text(
            m.homeworkShort,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary),
                fontSize = d.sp(if (m.hasHomework) 12f else 14f),
            ),
            maxLines = if (d.k >= 1.0f) 2 else 1,
        )
    }
    Spacer(GlanceModifier.defaultWeight())
    Footer(m.footer, m.banner, d)
}

@Composable
private fun ColumnScope.MessageContent(m: WidgetModel.Message, d: Dims) {
    Header(d) {}
    Spacer(GlanceModifier.height(d.dp(6f)))
    Text(
        m.title,
        style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(18f), fontWeight = FontWeight.Bold),
        maxLines = 2,
    )
    Text(
        m.text,
        style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(12f)),
        maxLines = 3,
    )
    Spacer(GlanceModifier.defaultWeight())
    if (m.footer != null) Footer(m.footer, m.banner, d)
}

/** Нижняя строка: значок обновления (кнопка), «Обновлено 13:37» и справа короткое предупреждение, если есть. */
@Composable
private fun Footer(footer: String, banner: String?, d: Dims) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Обновить",
            modifier = GlanceModifier.size(d.dp(22f)).clickable(actionRunCallback<RefreshCallback>()),
        )
        Spacer(GlanceModifier.width(d.dp(8f)))
        Text(
            footer,
            style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(11f)),
            maxLines = 1,
        )
        if (banner != null) {
            Spacer(GlanceModifier.width(d.dp(8f)))
            Text(
                banner,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = ColorProvider(Warning), fontSize = d.sp(10f)),
                maxLines = 1,
            )
        }
    }
}
