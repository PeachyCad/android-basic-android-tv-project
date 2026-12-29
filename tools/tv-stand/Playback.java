package dev.peachycad.tvstand;

import android.app.*;
import android.content.Intent;
import android.os.*;

public class Playback extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        ResultReceiver ready = intent.getParcelableExtra("ready");
        try {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("test","Проверка звука",NotificationManager.IMPORTANCE_LOW));
            startForeground(1, new Notification.Builder(this,"test")
                .setContentTitle("Проверка звука ТВ · 15 секунд")
                .setSmallIcon(android.R.drawable.ic_media_play).build());
            ready.send(1,null);
        } catch (RuntimeException e) {
            ready.send(0,null);
            stopSelf();
        }
        return START_NOT_STICKY;
    }
}
