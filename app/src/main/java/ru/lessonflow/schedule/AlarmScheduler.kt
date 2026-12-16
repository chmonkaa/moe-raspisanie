package ru.lessonflow.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lessonflow.schedule.data.AppDb
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object AlarmScheduler {
    private const val REQUEST_CODE = 702
    suspend fun schedule(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val all = (1..5).flatMap { AppDb.get(app).lessons().day(it) }
        val now = LocalDateTime.now()
        val candidates = (0..7).flatMap { offset ->
            val date = now.toLocalDate().plusDays(offset.toLong())
            if (date.dayOfWeek.value !in 1..5) emptyList() else all.filter { it.day == date.dayOfWeek.value }.flatMap { lesson ->
                val start = runCatching { LocalTime.parse(lesson.start) }.getOrNull()
                val end = runCatching { LocalTime.parse(lesson.end) }.getOrNull()
                listOfNotNull(start?.let { LocalDateTime.of(date, it) }, end?.let { LocalDateTime.of(date, it) })
            }
        }
        val manager = app.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(app, REQUEST_CODE, Intent(app, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val next = candidates.filter { it.isAfter(now) }.minOrNull()
        if (next == null) { manager.cancel(pending); return@withContext }
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pending)
        } else manager.cancel(pending)
    }
    fun requestExact(context: Context) {
        if (Build.VERSION.SDK_INT >= 31) runCatching {
            context.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
