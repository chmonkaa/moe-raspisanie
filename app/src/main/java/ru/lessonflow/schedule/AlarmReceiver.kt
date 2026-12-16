package ru.lessonflow.schedule

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.lessonflow.schedule.data.AppDb
import ru.lessonflow.schedule.data.Settings

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { refresh(context.applicationContext) } finally { pending.finish() }
        }
    }
    companion object {
        suspend fun refresh(context: Context) {
            val lessons = (1..5).flatMap { AppDb.get(context).lessons().day(it) }
            val status = ScheduleEngine.calculate(lessons)
            val appearance = Settings(context).get()
            if (appearance.notice) NotificationHelper.show(context, status.title, status.detail) else NotificationHelper.cancel(context)
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java)).forEach {
                ScheduleWidgetProvider.update(context, manager, it, status, appearance.theme, appearance.widgetAlpha)
            }
            AlarmScheduler.schedule(context)
        }
    }
}
