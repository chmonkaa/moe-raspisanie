package ru.lessonflow.schedule

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.lessonflow.schedule.data.AppDb
import ru.lessonflow.schedule.data.Settings

class ScheduleWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val all = (1..5).flatMap { AppDb.get(context).lessons().day(it) }
                val appearance = Settings(context).get()
                val status = ScheduleEngine.calculate(all)
                ids.forEach { id -> update(context, manager, id, status, appearance.theme, appearance.widgetAlpha) }
            } finally { pending.finish() }
        }
    }

    companion object {
        fun update(context: Context, manager: AppWidgetManager, id: Int, status: Status, theme: String = "MONO", alpha: Int = 90) {
            val views = RemoteViews(context.packageName, R.layout.widget_schedule)
            val background = when (theme) {
                "AMOLED" -> Color.BLACK
                "MIDNIGHT" -> Color.rgb(25, 25, 36)
                "PAPER" -> Color.rgb(238, 238, 238)
                else -> Color.rgb(23, 23, 23)
            }
            val foreground = if (theme == "PAPER") Color.rgb(24, 24, 24) else Color.WHITE
            val secondary = if (theme == "PAPER") Color.DKGRAY else Color.LTGRAY
            val a = (alpha.coerceIn(20, 100) * 255 / 100)
            views.setInt(R.id.widget_root, "setBackgroundColor", Color.argb(a, Color.red(background), Color.green(background), Color.blue(background)))
            views.setTextColor(R.id.w_lesson, foreground)
            views.setTextColor(R.id.w_title, secondary)
            views.setTextColor(R.id.w_detail, secondary)
            views.setTextViewText(R.id.w_lesson, status.title)
            views.setTextViewText(R.id.w_detail, status.detail)
            val launch = android.app.PendingIntent.getActivity(
                context, 8100 + id, Intent(context, MainActivity::class.java),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, launch)
            manager.updateAppWidget(id, views)
        }
    }
}
