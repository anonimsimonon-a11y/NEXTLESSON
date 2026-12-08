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
    override suspend fun onCompositionError(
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
    val tall = LocalSize.current.height >= 150.dp
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(14.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
    ) {
        when (model) {
            is WidgetModel.LessonCard -> LessonCardContent(model, tall)
            is WidgetModel.Message -> MessageContent(model)
        }
    }
}

@Composable
private fun Header(label: String) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = ColorProvider(Accent), fontSize = 11.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        Image(
            provider = ImageProvider(R.drawable.ic_refresh),
            contentDescription = "Обновить",
            modifier = GlanceModifier.size(22.dp).clickable(actionRunCallback<RefreshCallback>()),
        )
    }
}

@Composable
private fun ColumnScope.LessonCardContent(m: WidgetModel.LessonCard, tall: Boolean) {
    Header(m.label)
    Spacer(GlanceModifier.height(4.dp))
    Text(
        m.subject,
        style = TextStyle(color = ColorProvider(TextMain), fontSize = 20.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
    Text(
        m.time,
        style = TextStyle(color = ColorProvider(TextSecondary), fontSize = 13.sp),
        maxLines = 1,
    )
    Spacer(GlanceModifier.height(6.dp))
    Box(GlanceModifier.fillMaxWidth().height(1.dp).background(ColorProvider(Divider))) {}
    Spacer(GlanceModifier.height(6.dp))
    Text(
        "HOMEWORK",
        style = TextStyle(color = ColorProvider(Accent), fontSize = 10.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
    Text(
        m.homeworkShort,
        style = TextStyle(
            color = ColorProvider(if (m.hasHomework) TextMain else TextSecondary),
            fontSize = 14.sp,
        ),
        maxLines = if (tall) 4 else 2,
    )
    Spacer(GlanceModifier.defaultWeight())
    Footer(m.footer, m.banner)
}

@Composable
private fun ColumnScope.MessageContent(m: WidgetModel.Message) {
    Header("NEXT LESSON")
    Spacer(GlanceModifier.height(6.dp))
    Text(
        m.title,
        style = TextStyle(color = ColorProvider(TextMain), fontSize = 18.sp, fontWeight = FontWeight.Bold),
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

@Composable
private fun Footer(footer: String, banner: String?) {
    if (banner != null) {
        Text(
            banner,
            style = TextStyle(color = ColorProvider(Warning), fontSize = 11.sp),
            maxLines = 1,
        )
    }
    Text(
        footer,
        style = TextStyle(color = ColorProvider(TextSecondary), fontSize = 11.sp),
        maxLines = 1,
    )
}
