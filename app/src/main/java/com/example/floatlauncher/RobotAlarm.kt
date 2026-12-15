package com.example.floatlauncher

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.Calendar

object RobotAlarm {
    private fun pending(ctx: Context, kind: String): PendingIntent {
        val i = Intent(ctx, RobotAlarmReceiver::class.java)
            .setAction("com.example.floatlauncher.REMIND")
            .putExtra("kind", kind)
        return PendingIntent.getBroadcast(
            ctx, if (kind == "sleep") 11 else 12, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun scheduleAll(ctx: Context) {
        schedule(ctx, "sleep")
        schedule(ctx, "wake")
    }

    fun schedule(ctx: Context, kind: String) {
        val app = ctx.applicationContext
        val sp = app.getSharedPreferences("robot", Context.MODE_PRIVATE)
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(app, kind)
        if (!sp.getBoolean("${kind}_on", false)) {
            am.cancel(pi)
            return
        }
        val hh = sp.getInt("${kind}_h", if (kind == "sleep") 22 else 6)
        val mm = sp.getInt("${kind}_m", 0)
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hh)
            set(Calendar.MINUTE, mm)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val show = PendingIntent.getActivity(
            app, 0, Intent(app, RobotSettingsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        runCatching {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(cal.timeInMillis, show), pi)
        }
    }

    fun fallbackNotify(ctx: Context, kind: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("robi_alarm", "Pengingat Robi", NotificationManager.IMPORTANCE_HIGH)
        )
        val text = if (kind == "sleep") "Waktunya tidur! Simpan HP-nya ya." else "Selamat pagi! Waktunya bangun."
        val n = Notification.Builder(ctx, "robi_alarm")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Robi")
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        nm.notify(if (kind == "sleep") 31 else 32, n)
    }
}

class RobotAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind") ?: return
        val app = context.applicationContext
        RobotAlarm.schedule(app, kind)
        val pr = goAsync()
        if (RobotController.instance == null) {
            runCatching { app.startForegroundService(Intent(app, OverlayService::class.java)) }
        }
        Handler(Looper.getMainLooper()).postDelayed({
            val rc = RobotController.instance
            if (rc != null) rc.remind(kind) else RobotAlarm.fallbackNotify(app, kind)
            pr.finish()
        }, 2500)
    }
}
