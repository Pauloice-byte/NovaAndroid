package com.nova.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Worker
import androidx.work.WorkerParameters

class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel("nova_reminders", "Nova reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val message = inputData.getString("message") ?: "Your reminder"
        val notification = NotificationCompat.Builder(applicationContext, "nova_reminders")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nova reminder")
            .setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true).build()
        manager.notify(id.hashCode(), notification)
        return Result.success()
    }
}
