package kz.nextlesson.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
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
import kz.nextlesson.R
import kz.nextlesson.data.SyncPrefs
import kz.nextlesson.data.SyncRepository
import kz.nextlesson.domain.NextLessonResolver

private val Red = Color(0xFFFF3D5A)
private val Dim = Color(0xFF5F6673)

object DayBoardDataSource {
    suspend fun load(context: Context): DayBoardModel {
        val repo = SyncRepository(context)
        return DayBoardBuilder.build(
            hasSession = repo.hasSession(),
            lessons = repo.lessons(),
            snap = SyncPrefs.snapshot(context),
            now = NextLessonResolver.nowAlmaty(),
        )
    }
}

/** Виджет «День»: чёрный фон, красный акцент, список уроков дня справа. */
class NextLessonDayWidget : BaseLessonWidget() {
    @Composable
    override fun Content(model: WidgetModel) {
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val model = try {
            DayBoardDataSource.load(context)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            DayBoardModel.Msg(
                WidgetModel.Message("Ошибка загрузки данных", "${e.javaClass.simpleName}: ${e.message?.take(80)}", null),
            )
        }
        provideContent { GlanceTheme { DayContent(model) } }
    }
}

class NextLessonDayReceiver : BaseLessonReceiver() {
    override val glanceAppWidget = NextLessonDayWidget()
}

/** Кольцо-прогресс рисуется в Bitmap: Glance не умеет рисовать дуги. */
internal object RingRenderer {
    fun draw(px: Int, fraction: Float, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val stroke = px * 0.09f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        val rect = RectF(stroke / 2, stroke / 2, px - stroke / 2, px - stroke / 2)
        paint.color = 0x33FFFFFF
        canvas.drawArc(rect, 0f, 360f, false, paint)
        if (fraction > 0.005f) {
            paint.color = color
            canvas.drawArc(rect, -90f, 360f * fraction.coerceIn(0f, 1f), false, paint)
        }
        return bmp
    }
}

@Composable
private fun DayContent(model: DayBoardModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val d = Dims(
        minOf(size.height.value / 150f, size.width.value / 300f).coerceIn(0.6f, 1.4f),
        context.resources.configuration.fontScale.coerceAtLeast(0.5f),
    )
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.day_bg))
            .padding(horizontal = d.dp(16f), vertical = d.dp(12f))
            .clickable(bilimAction(context, model is DayBoardModel.Msg)),
    ) {
        when (model) {
            is DayBoardModel.Board -> BoardContent(
                model.board, d,
                // ширина под название: весь виджет минус отступы, список справа, зазор и значок книги
                availDp = size.width.value - d.k * 186f,
                // кольцо не выше свободного места: высота минус отступы, строка «УРОК», заголовок и зазоры
                ringLimitDp = minOf(50f * d.k, size.height.value - d.k * 90f),
            )
            is DayBoardModel.Msg -> MessageContent(model.message, d)
        }
    }
}

@Composable
private fun BoardContent(b: DayBoard, d: Dims, availDp: Float, ringLimitDp: Float) {
    Row(modifier = GlanceModifier.fillMaxSize()) {
        Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (b.room != null) {
                    Text(b.room, style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(13f)), maxLines = 1)
                    Spacer(GlanceModifier.width(d.dp(6f)))
                }
                Text(
                    b.topLabel,
                    style = TextStyle(color = ColorProvider(Red), fontSize = d.sp(14f), fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.height(d.dp(6f)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_book_red), null, GlanceModifier.size(d.dp(22f)))
                Spacer(GlanceModifier.width(d.dp(6f)))
                val (fs, lines) = fitSubject(b.subject, availDp, 27f * d.k)
                Text(
                    b.subject,
                    style = TextStyle(
                        color = ColorProvider(TextMain),
                        fontSize = d.spAbs(fs),
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = lines,
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(b, d, ringLimitDp)
                Spacer(GlanceModifier.width(d.dp(10f)))
                Column {
                    Text("Далее:", style = TextStyle(color = ColorProvider(TextSecondary), fontSize = d.sp(12f)), maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(ImageProvider(R.drawable.ic_book_dim), null, GlanceModifier.size(d.dp(14f)))
                        Spacer(GlanceModifier.width(d.dp(4f)))
                        Text(
                            b.next ?: "нет уроков",
                            style = TextStyle(color = ColorProvider(TextMain), fontSize = d.sp(14f), fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Spacer(GlanceModifier.width(d.dp(8f)))
        Column(
            modifier = GlanceModifier.width(d.dp(118f)).fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val rows = b.rows.takeLast(8)
            val fs = if (rows.size > 7) 11f else 12.5f
            rows.forEach { r ->
                val color = when (r.state) {
                    RowState.PAST -> Dim
                    RowState.CURRENT -> Red
                    RowState.FUTURE -> TextMain
                }
                Text(
                    "${r.number}.  ${r.subject}" + (r.room?.let { " ($it)" } ?: ""),
                    style = TextStyle(
                        color = ColorProvider(color),
                        fontSize = d.sp(fs),
                        fontWeight = if (r.state == RowState.CURRENT) FontWeight.Bold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
            if (b.banner != null) {
                Spacer(GlanceModifier.height(d.dp(3f)))
                Text(b.banner, style = TextStyle(color = ColorProvider(Warning), fontSize = d.sp(8.5f)), maxLines = 2)
            }
        }
    }
}

/**
 * Подбирает размер шрифта и число строк (1–2), чтобы название предмета помещалось целиком.
 * Ширина символа жирного кириллического шрифта оценивается как 0,62 em с запасом.
 */
internal fun fitSubject(label: String, availDp: Float, maxFs: Float): Pair<Float, Int> {
    val cw = 0.62f
    val len = label.length.coerceAtLeast(1)
    val one = availDp / (cw * len)
    if (one >= maxFs * 0.7f) return minOf(maxFs, one) to 1
    val longest = label.split(' ').maxOf { it.length }.coerceAtLeast(1)
    val wordFit = availDp / (cw * longest)
    val two = availDp * 2f * 0.92f / (cw * len)
    return minOf(maxFs, wordFit, two).coerceAtLeast(12f) to 2
}

/** Кольцо: дуга — доля прошедшего урока, внутри живой таймер (Chronometer) или день недели. */
@Composable
private fun Ring(b: DayBoard, d: Dims, maxSizeDp: Float) {
    val context = LocalContext.current
    // Три фиксированных размера кольца: система точно знает его размер, и оно не обрезается.
    val (layout, sizeDp) = when {
        maxSizeDp >= 62f -> R.layout.widget_ring_l to 62f
        maxSizeDp >= 54f -> R.layout.widget_ring_m to 54f
        maxSizeDp >= 46f -> R.layout.widget_ring_s to 46f
        else -> R.layout.widget_ring_xs to 38f
    }
    val px = (sizeDp * context.resources.displayMetrics.density).toInt().coerceIn(48, 320)
    val views = RemoteViews(context.packageName, layout)
    views.setImageViewBitmap(R.id.ring_image, RingRenderer.draw(px, b.ringFraction, Red.toArgb()))
    val inner = sizeDp * 0.80f
    if (b.ringKind == RingKind.DAY_LABEL) {
        views.setViewVisibility(R.id.ring_chrono, View.GONE)
        views.setViewVisibility(R.id.ring_text, View.VISIBLE)
        views.setTextViewText(R.id.ring_text, b.dayLabel ?: "")
        views.setTextViewTextSize(R.id.ring_text, TypedValue.COMPLEX_UNIT_DIP, minOf(16f, inner * 0.4f))
    } else {
        views.setViewVisibility(R.id.ring_text, View.GONE)
        views.setViewVisibility(R.id.ring_chrono, View.VISIBLE)
        views.setChronometerCountDown(R.id.ring_chrono, true)
        views.setChronometer(R.id.ring_chrono, SystemClock.elapsedRealtime() + b.ringMs, null, true)
        // Размер цифр подбирается под самую длинную запись («ММ:СС», «Ч:ММ:СС», «ЧЧ:ММ:СС»), чтобы они были внутри кольца.
        val chars = when {
            b.ringMs < 3_600_000L -> 5
            b.ringMs < 36_000_000L -> 7
            else -> 8
        }
        val fs = minOf(15f, inner * 0.92f / (0.6f * chars)).coerceAtLeast(7f)
        views.setTextViewTextSize(R.id.ring_chrono, TypedValue.COMPLEX_UNIT_DIP, fs)
    }
    AndroidRemoteViews(remoteViews = views)
}

private fun Color.toArgb(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt(),
)
