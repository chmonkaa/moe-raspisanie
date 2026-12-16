package ru.lessonflow.schedule
import android.app.*
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
object NotificationHelper {
    private const val CHANNEL="schedule_channel"
    fun show(c:Context,title:String,detail:String) {
        val nm=c.getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=26 && nm.getNotificationChannel(CHANNEL)==null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL,"Расписание уроков",NotificationManager.IMPORTANCE_LOW).apply {
                description="Текущий урок и перемена"; setSound(null,null); enableVibration(false)
            })
        val n=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_today)
            .setContentTitle(title).setContentText(detail).setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setOngoing(true).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW).build()
        try { NotificationManagerCompat.from(c).notify(5101,n) } catch(_:SecurityException) {}
    }
    fun cancel(c:Context) { NotificationManagerCompat.from(c).cancel(5101) }
}
