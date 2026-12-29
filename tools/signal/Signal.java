package dev.peachycad.signal;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;

// Independent USAGE_MEDIA source for the emulator. No microphone or network.
public final class Signal extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        startForegroundService(new Intent(this, Player.class));
        finish();
    }

    public static final class Player extends Service {
        @Override public IBinder onBind(Intent intent) { return null; }
        @Override public int onStartCommand(Intent intent, int flags, int id) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("test", "Test", NotificationManager.IMPORTANCE_LOW));
            startForeground(1, new Notification.Builder(this, "test")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Lumositty · test signal").build());
            new Thread(() -> {
                try { play(); } finally { stopSelf(id); }
            }, "test-signal").start();
            return START_NOT_STICKY;
        }
    }

    private static void play() {
        int rate = 48000;
        AudioTrack track = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL).build())
            .setAudioFormat(new AudioFormat.Builder()
                .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(rate).build();
        short[] block = new short[rate];
        try {
            track.play();
            for (int second = 0; second < 90; second++) {
                int phase = second % 9;
                int hz = phase < 3 ? 94 : phase < 6 ? 7500 : 0;
                for (int i = 0; i < rate; i++) {
                    block[i] = (short)(2400 * Math.sin(2 * Math.PI * hz * i / rate));
                }
                if (track.write(block, 0, block.length) != block.length) break;
            }
            track.stop();
        } finally {
            track.release();
        }
    }
}
