package dev.peachycad.lumositty

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.ResultReceiver

// The activity waits for READY before redeeming the one-use consent intent.
class ProjectionService : Service() {
    override fun onBind(intent: Intent): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val reply = intent?.getParcelableExtra<ResultReceiver>("ready")
        if (reply == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("capture", "Захват звука", NotificationManager.IMPORTANCE_LOW)
            )
            startForeground(
                1, Notification.Builder(this, "capture")
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentTitle("Lumositty · захват звука ТВ")
                    .setContentText("Вернитесь к выбору источника, чтобы остановить захват.")
                    .setOngoing(true)
                    .build()
            )
            reply.send(READY, null)
        } catch (e: RuntimeException) {
            android.util.Log.w("Lumositty", "Projection service unavailable", e)
            reply.send(0, null)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    companion object {
        const val READY = 1
    }
}
