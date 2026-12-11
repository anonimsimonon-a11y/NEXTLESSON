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
internal val TextMain = Color(0xFFFFFFFF)
internal val TextSecondary = Color(0xFFA0AABA)
internal val Warning = Color(0xFFFFD166)
internal val Divider = Color(0x33FFFFFF)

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

/** Общая часть всех вариантов виджета: загрузка модели из кэша и видимая ошибка вместо «зависшего» вида. */
abstract class BaseLessonWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    @Composable
    abstract fun Content(model: WidgetModel)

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
        provideContent { GlanceTheme { Content(model) } }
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

/** Обновляет все размещённые виджеты NextLesson (4×2, 3×3, компактный). */
suspend fun updateAllWidgets(context: Context) {
    NextLessonWidget().updateAll(context)
    NextLessonLargeWidget().updateAll(context)
    NextLessonSmallWidget().updateAll(context)
    NextLessonMiniWidget().updateAll(context)
    NextLessonTallWidget().updateAll(context)
    NextLessonSquareWidget().updateAll(context)
    NextLessonPortraitWidget().updateAll(context)
    NextLessonLandscapeWidget().updateAll(context)
    NextLessonDayWidget().updateAll(context)
}

/** Стандартный виджет 4×2. */
class NextLessonWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = WidgetContent(model)
}

/** Большой виджет 3×3. */
class NextLessonLargeWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = LargeContent(model)
}

/** Компактный широкий виджет. */
class NextLessonSmallWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = SmallContent(model)
}

/** Мини-виджет 2×1. */
class NextLessonMiniWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = MiniContent(model)
}

/** Узкий высокий виджет 1×3. */
class NextLessonTallWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = TallContent(model)
}

/** Виджет 2×2. */
class NextLessonSquareWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = SquareContent(model)
}

/** Виджет 2×3. */
class NextLessonPortraitWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = PortraitContent(model)
}

/** Виджет 3×2. */
class NextLessonLandscapeWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) = LandscapeContent(model)
}

abstract class BaseLessonReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SyncScheduler.ensurePeriodic(context)
        SyncScheduler.syncNow(context)
    }
}

class NextLessonLargeReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonLargeWidget()
}

class NextLessonSmallReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonSmallWidget()
}

class NextLessonMiniReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonMiniWidget()
}

class NextLessonTallReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonTallWidget()
}

class NextLessonSquareReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonSquareWidget()
}

class NextLessonPortraitReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonPortraitWidget()
}

class NextLessonLandscapeReceiver : BaseLessonReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonLandscapeWidget()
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
        updateAllWidgets(context)
        SyncScheduler.syncNow(context)
    }
}

/**
 * Масштаб по реальной высоте виджета (базовая раскладка рассчитана на 150dp) и независимость шрифтов
 * от системного размера текста: иначе на телефоне с крупным шрифтом содержимое не помещается.
 */
internal class Dims(val k: Float, private val fontScale: Float) {
    fun sp(x: Float) = (x * k / fontScale).sp

    /** Размер шрифта в «абсолютных» dp (уже с учётом масштаба виджета), без влияния системного размера текста. */
    fun spAbs(x: Float) = (x / fontScale).sp
    fun dp(x: Float) = (x * k).dp
}

private const val BILIM_URL = "https://bilimclass.kz"

/**
 * Нажатие на виджет открывает BilimClass (сайт или приложение, если оно перехватывает ссылку).
 * Если на виджете нет уроков (нет данных, не выполнен вход), открываем NextLesson, чтобы войти.
 * Пока уроки показаны, нажатие всегда ведёт в BilimClass, даже при устаревших данных.
 */
private fun openAction(context: Context, model: WidgetModel): androidx.glance.action.Action {
    return bilimAction(context, model is WidgetModel.Message)
}

internal fun bilimAction(context: Context, needsApp: Boolean): androidx.glance.action.Action {
    val intent = if (needsApp) {
        Intent(context, MainActivity::class.java)
    } else {
        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(BILIM_URL))
    }
    return actionStartActivity(intent)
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
            .clickable(openAction(context, model)),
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
    views.setTextViewTextSize(R.id.countdown_chrono, android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f * d.k / fontScale)
    views.setTextViewTextSize(R.id.countdown_prefix, android.util.TypedValue.COMPLEX_UNIT_SP, 9f * d.k / fontScale)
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
            maxLines = if (d.k >= 0.8f) 2 else 1,
        )
    }
    Spacer(GlanceModifier.defaultWeight())
    Footer(m.footer, m.banner, d)
}

@Composable
internal fun ColumnScope.MessageContent(m: WidgetModel.Message, d: Dims) {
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
private fun Footer(footer: String, banner: String?, d: Dims, icon: Int = R.drawable.ic_refresh, refreshable: Boolean = true) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = if (refreshable) "Обновить" else null,
            modifier = if (refreshable) {
                GlanceModifier.size(d.dp(22f)).clickable(actionRunCallback<RefreshCallback>())
            } else {
                GlanceModifier.size(d.dp(18f))
            },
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

@Composable
private fun Frame(
    model: WidgetModel,
    d: Dims,
    padH: Float = 14f,
    padV: Float = 12f,
    bg: Int = R.drawable.widget_bg,
    message: @Composable ColumnScope.(WidgetModel.Message) -> Unit = { MessageContent(it, d) },
    card: @Composable ColumnScope.(WidgetModel.LessonCard) -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(bg))
            .padding(horizontal = d.dp(padH), vertical = d.dp(padV))
            .clickable(openAction(context, model)),
    ) {
        when (model) {
            is WidgetModel.LessonCard -> card(model)
            is WidgetModel.Message -> message(model)
        }
    }
}

/** Сообщение для очень маленьких виджетов: только заголовок. */
@Composable
private fun ColumnScope.TinyMessage(m: WidgetModel.Message, d: Dims, lines: Int) {
    Text(
        m.title,
        style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(12f), fontWeight = FontWeight.Bold),
        maxLines = lines,
    )
    Spacer(GlanceModifier.defaultWeight())
    Image(
        provider = ImageProvider(R.drawable.ic_refresh),
        contentDescription = "Обновить",
        modifier = GlanceModifier.size(d.dp(20f)).clickable(actionRunCallback<RefreshCallback>()),
    )
}

@Composable
private fun BookTile(size: Float, d: Dims) {
    Box(
        modifier = GlanceModifier.size(d.dp(size)).background(ImageProvider(R.drawable.bg_tile)),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(R.drawable.ic_book), null, GlanceModifier.size(d.dp(size * 0.62f)))
    }
}

@Composable
private fun TimeRoomRow(m: WidgetModel.LessonCard, d: Dims, text: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(text + 2f)))
        Spacer(GlanceModifier.width(d.dp(6f)))
        Text(
            m.timeRange,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(text), fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        if (m.room != null) {
            Spacer(GlanceModifier.width(d.dp(8f)))
            Box(GlanceModifier.width(1.dp).height(d.dp(text + 2f)).background(ColorProvider(Divider))) {}
            Spacer(GlanceModifier.width(d.dp(8f)))
            Image(ImageProvider(R.drawable.ic_door), null, GlanceModifier.size(d.dp(text + 2f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                m.room,
                style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(text)),
                maxLines = 1,
            )
        }
    }
}

/** 3×3: плитка с книгой, «NextLesson», значок обновления; предмет; время и кабинет; карточка ДЗ; «Обновлено». */
@Composable
private fun LargeContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val d = Dims(minOf(size.height.value / 220f, size.width.value / 220f).coerceIn(0.6f, 1.3f), context.resources.configuration.fontScale.coerceAtLeast(0.5f))
    Frame(model, d) { m ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BookTile(34f, d)
            Spacer(GlanceModifier.width(d.dp(8f)))
            Text(
                "NextLesson",
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = ColorProvider(Accent), fontSize = d.sp(15f), fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            val ms = m.countdownMs
            when {
                ms != null -> CountdownPill(ms, m.countdownToEnd, d)
                m.dayChip != null -> TextPill(m.dayChip, d)
            }
            Spacer(GlanceModifier.width(d.dp(8f)))
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = "Обновить",
                modifier = GlanceModifier.size(d.dp(26f)).clickable(actionRunCallback<RefreshCallback>()),
            )
        }
        Spacer(GlanceModifier.height(d.dp(10f)))
        Text(
            m.subject,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(26f), fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(d.dp(4f)))
        TimeRoomRow(m, d, 14f)
        Spacer(GlanceModifier.height(d.dp(10f)))
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ImageProvider(R.drawable.bg_card))
                .padding(horizontal = d.dp(12f), vertical = d.dp(8f)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(16f)))
                Spacer(GlanceModifier.width(d.dp(6f)))
                Text("ДЗ", style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(13f)), maxLines = 1)
            }
            Spacer(GlanceModifier.height(d.dp(2f)))
            Text(
                m.homeworkShort,
                style = TextStyle(
                    color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary),
                    fontSize = d.sp(if (m.hasHomework) 15f else 14f),
                ),
                maxLines = if (d.k >= 0.95f) 4 else 2,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Footer(m.footer, m.banner, d, icon = R.drawable.ic_check, refreshable = false)
    }
}

/** Компактный: плитка | предмет и время | ДЗ; внизу «Обновлено» с кнопкой обновления. */
@Composable
private fun SmallContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val d = Dims(minOf(size.height.value / 84f, size.width.value / 290f).coerceIn(0.6f, 1.4f), context.resources.configuration.fontScale.coerceAtLeast(0.5f))
    Frame(model, d) { m ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BookTile(36f, d)
            Spacer(GlanceModifier.width(d.dp(8f)))
            Box(GlanceModifier.width(1.dp).height(d.dp(34f)).background(ColorProvider(Divider))) {}
            Spacer(GlanceModifier.width(d.dp(8f)))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    m.subject,
                    style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(16f), fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(d.dp(2f)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(14f)))
                    Spacer(GlanceModifier.width(d.dp(5f)))
                    Text(
                        m.timeRange,
                        style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(12f)),
                        maxLines = 1,
                    )
                }
            }
            Spacer(GlanceModifier.width(d.dp(8f)))
            Box(GlanceModifier.width(1.dp).height(d.dp(34f)).background(ColorProvider(Divider))) {}
            Spacer(GlanceModifier.width(d.dp(8f)))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(13f)))
                    Spacer(GlanceModifier.width(d.dp(4f)))
                    Text("ДЗ", style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(11f)), maxLines = 1)
                }
                Text(
                    m.homeworkShort,
                    style = TextStyle(
                        color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary),
                        fontSize = d.sp(12f),
                    ),
                    maxLines = 2,
                )
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Footer(m.footer, m.banner, d)
    }
}

/** 2×1: предмет, время, статус ДЗ и кнопка обновления. */
@Composable
private fun MiniContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val d = Dims(minOf(size.height.value / 70f, size.width.value / 120f).coerceIn(0.6f, 1.5f), context.resources.configuration.fontScale.coerceAtLeast(0.5f))
    Frame(model, d, padH = 9f, padV = 5f, bg = R.drawable.widget_bg_small, message = { TinyMessage(it, d, 2) }) { m ->
        Text(
            m.subject,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(15f), fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(13f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                m.timeRange,
                style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(11f)),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(13f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                if (m.hasHomework) "ДЗ есть" else "ДЗ нет",
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary), fontSize = d.sp(11f)),
                maxLines = 1,
            )
            Image(
                provider = ImageProvider(R.drawable.ic_refresh),
                contentDescription = "Обновить",
                modifier = GlanceModifier.size(d.dp(18f)).clickable(actionRunCallback<RefreshCallback>()),
            )
        }
    }
}

/** 1×3: столбик — плитка, предмет, начало и конец урока, ДЗ, кнопка обновления. */
@Composable
private fun TallContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val d = Dims(minOf(size.height.value / 200f, size.width.value / 62f).coerceIn(0.6f, 1.5f), context.resources.configuration.fontScale.coerceAtLeast(0.5f))
    Frame(model, d, padH = 8f, padV = 8f, bg = R.drawable.widget_bg_small, message = { TinyMessage(it, d, 6) }) { m ->
        val parts = m.timeRange.split(" – ")
        BookTile(28f, d)
        Spacer(GlanceModifier.height(d.dp(6f)))
        Text(
            m.subject,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(12f), fontWeight = FontWeight.Bold),
            maxLines = 3,
        )
        Spacer(GlanceModifier.height(d.dp(6f)))
        Text(
            parts.getOrElse(0) { m.timeRange },
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(16f), fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        if (parts.size > 1) {
            Text(
                parts[1],
                style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(12f)),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height(d.dp(8f)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(13f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text("ДЗ", style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(11f)), maxLines = 1)
        }
        Text(
            m.homeworkShort,
            style = TextStyle(
                color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary),
                fontSize = d.sp(10f),
            ),
            maxLines = 8,
        )
        Spacer(GlanceModifier.defaultWeight())
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Обновить",
            modifier = GlanceModifier.size(d.dp(22f)).clickable(actionRunCallback<RefreshCallback>()),
        )
    }
}

@Composable
private fun dimsFor(baseH: Float, baseW: Float, max: Float = 1.5f): Dims {
    val context = LocalContext.current
    val size = LocalSize.current
    return Dims(
        minOf(size.height.value / baseH, size.width.value / baseW).coerceIn(0.6f, max),
        context.resources.configuration.fontScale.coerceAtLeast(0.5f),
    )
}

@Composable
private fun RefreshButton(size: Float, d: Dims) {
    Image(
        provider = ImageProvider(R.drawable.ic_refresh),
        contentDescription = "Обновить",
        modifier = GlanceModifier.size(d.dp(size)).clickable(actionRunCallback<RefreshCallback>()),
    )
}

/** 2×2: плитка и обновление, предмет, время, ДЗ. */
@Composable
private fun SquareContent(model: WidgetModel) {
    val d = dimsFor(110f, 110f)
    Frame(model, d, padH = 9f, padV = 8f, message = { TinyMessage(it, d, 3) }) { m ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BookTile(26f, d)
            Spacer(GlanceModifier.defaultWeight())
            RefreshButton(20f, d)
        }
        Spacer(GlanceModifier.height(d.dp(4f)))
        Text(
            m.subject,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(15f), fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(13f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                m.timeRange,
                style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(11f)),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(13f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                m.homeworkShort,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary), fontSize = d.sp(10f)),
                maxLines = if (d.k >= 1.2f) 3 else 2,
            )
        }
    }
}

/** 2×3: как узкая карточка — плитка и обновление, предмет, время, карточка ДЗ, время обновления. */
@Composable
private fun PortraitContent(model: WidgetModel) {
    val d = dimsFor(180f, 110f)
    Frame(model, d, padH = 9f, padV = 8f, message = { TinyMessage(it, d, 6) }) { m ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BookTile(26f, d)
            Spacer(GlanceModifier.defaultWeight())
            RefreshButton(20f, d)
        }
        Spacer(GlanceModifier.height(d.dp(4f)))
        Text(
            m.subject,
            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(16f), fontWeight = FontWeight.Bold),
            maxLines = 2,
        )
        Spacer(GlanceModifier.height(d.dp(3f)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(13f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                m.timeRange,
                style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(11f)),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height(d.dp(6f)))
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ImageProvider(R.drawable.bg_card))
                .padding(horizontal = d.dp(8f), vertical = d.dp(5f)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(13f)))
                Spacer(GlanceModifier.width(d.dp(4f)))
                Text("ДЗ", style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(11f)), maxLines = 1)
            }
            Text(
                m.homeworkShort,
                style = TextStyle(color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary), fontSize = d.sp(11f)),
                maxLines = (2 + ((d.k - 1f) * 6f).toInt()).coerceIn(2, 6),
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_check), null, GlanceModifier.size(d.dp(14f)))
            Spacer(GlanceModifier.width(d.dp(4f)))
            Text(
                m.footer.removePrefix("Обновлено "),
                style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(10f)),
                maxLines = 1,
            )
        }
    }
}

/** 3×2: плитка, предмет и время, обновление; ДЗ одной карточкой; «Обновлено». */
@Composable
private fun LandscapeContent(model: WidgetModel) {
    val d = dimsFor(110f, 180f)
    Frame(model, d, padH = 11f, padV = 8f) { m ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BookTile(30f, d)
            Spacer(GlanceModifier.width(d.dp(8f)))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    m.subject,
                    style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(17f), fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(R.drawable.ic_clock), null, GlanceModifier.size(d.dp(13f)))
                    Spacer(GlanceModifier.width(d.dp(4f)))
                    Text(
                        m.timeRange + (m.room?.let { " · $it" } ?: ""),
                        style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(12f)),
                        maxLines = 1,
                    )
                }
            }
            RefreshButton(22f, d)
        }
        Spacer(GlanceModifier.height(d.dp(5f)))
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ImageProvider(R.drawable.bg_card))
                .padding(horizontal = d.dp(9f), vertical = d.dp(5f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(R.drawable.ic_home), null, GlanceModifier.size(d.dp(15f)))
            Spacer(GlanceModifier.width(d.dp(6f)))
            Text(
                m.homeworkShort,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary), fontSize = d.sp(12f)),
                maxLines = if (d.k >= 1.25f) 2 else 1,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.ic_check), null, GlanceModifier.size(d.dp(14f)))
            Spacer(GlanceModifier.width(d.dp(5f)))
            Text(m.footer, style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(10f)), maxLines = 1)
            if (m.banner != null) {
                Spacer(GlanceModifier.width(d.dp(6f)))
                Text(
                    m.banner,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = ColorProvider(Warning), fontSize = d.sp(9f)),
                    maxLines = 1,
                )
            }
        }
    }
}
