package dev.peachycad.tvstand;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.view.*;
import android.widget.*;

public class Stand extends Activity {
    private TextView level;
    private Button mic, system;
    private AudioRecord recorder;
    private MediaProjection projection;
    private boolean running;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finishTest("Время истекло");
    private final Runnable poll = this::readLevel;

    private TextView line(LinearLayout box, String value, int size) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(0xffe3edf8);
        box.addView(text);
        return text;
    }

    private Button button(LinearLayout box, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        box.addView(button);
        return button;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xff101b2a);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad,pad,pad,pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        box.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(box);
        setContentView(scroll);
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            SharedPreferences prefs = getPreferences(MODE_PRIVATE);
            if (!prefs.contains("first")) prefs.edit().putInt("first", info.versionCode).apply();
            line(box, "Светомузыка  /  Стенд " + info.versionName + "  ·  код " + info.versionCode
                + "  ·  первый запуск на коде " + prefs.getInt("first", 0), 21);
        } catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
        line(box, Build.MANUFACTURER + "  " + Build.MODEL + "  ·  Android " + Build.VERSION.RELEASE
            + "  /  API " + Build.VERSION.SDK_INT, 17);
        boolean declared = getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE);
        line(box, "Микрофон " + (declared ? "заявлен" : "не заявлен") +
            "  ·  тест 15 с, без сохранения и отправки звука", 15);
        LinearLayout bar = new LinearLayout(this);
        box.addView(bar);
        mic = button(bar, "Микрофон", () -> request(1));
        system = button(bar, "Звук ТВ", () -> request(2));
        system.setEnabled(Build.VERSION.SDK_INT >= 29);
        button(bar, "Стоп", () -> finishTest("Остановлено"));
        level = line(box, "Включите музыку в фоне или проверьте микрофон голосом.", 16);
        level.setTextColor(0xff6ce5c7);
        mic.requestFocus();
    }

    private void request(int source) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, source);
        else begin(source);
    }

    @Override public void onRequestPermissionsResult(int source, String[] names, int[] values) {
        if (values.length > 0 && values[0] == PackageManager.PERMISSION_GRANTED) begin(source);
        else level.setText("Доступ к звуку не предоставлен");
    }

    private void begin(int source) {
        if (source == 1) measure(null);
        else try {
            startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 2);
        } catch (RuntimeException e) { finishTest("Запрос захвата недоступен"); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != 2) return;
        if (result != RESULT_OK || data == null) {
            level.setText("Согласие на захват не получено");
            return;
        }
        running = true;
        ResultReceiver ready = new ResultReceiver(main) {
            @Override protected void onReceiveResult(int code, Bundle unused) {
                if (!running) return;
                if (code == 1) measure(data);
                else finishTest("Служба захвата недоступна");
            }
        };
        try { startForegroundService(new Intent(this, Playback.class).putExtra("ready",ready)); }
        catch (RuntimeException e) { finishTest("Служба захвата недоступна"); }
    }

    private void measure(Intent data) {
        running = true;
        mic.setEnabled(false);
        system.setEnabled(false);
        try {
            AudioFormat format = new AudioFormat.Builder().setSampleRate(48000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
            AudioRecord.Builder builder = new AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(48000);
            if (data == null) builder.setAudioSource(MediaRecorder.AudioSource.MIC);
            else {
                projection = getSystemService(MediaProjectionManager.class).getMediaProjection(RESULT_OK, data);
                projection.registerCallback(new MediaProjection.Callback() {
                    @Override public void onStop() {
                        if (projection != null) finishTest("Доступ к захвату отозван");
                    }
                }, main);
                builder.setAudioPlaybackCaptureConfig(new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build());
            }
            recorder = builder.build();
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                throw new IllegalStateException();
            main.postDelayed(timeout, 15000);
            readLevel();
        } catch (RuntimeException e) { finishTest("Источник недоступен · " + e.getClass().getSimpleName()); }
    }

    private final short[] samples = new short[9600];
    private int peak, total;
    private void readLevel() {
        if (!running || recorder == null) return;
        int count = recorder.read(samples, 0, samples.length, AudioRecord.READ_NON_BLOCKING);
        if (count < 0) { finishTest("Ошибка чтения " + count); return; }
        int current = 0;
        for (int i=0; i<count; i++) current = Math.max(current, Math.abs((int)samples[i]));
        peak = Math.max(peak,current);
        total += count;
        level.setText((projection == null ? "Микрофон" : "Звук ТВ") + "  ·  уровень " + current + " / 32768  ·  пик " + peak);
        main.postDelayed(poll, 120);
    }

    private void finishTest(String why) {
        main.removeCallbacks(timeout);
        main.removeCallbacks(poll);
        running = false;
        if (recorder != null) { recorder.release(); recorder = null; }
        if (projection != null) { projection.stop(); projection = null; }
        stopService(new Intent(this, Playback.class));
        level.setText(why + (total > 0 ? "  ·  пик " + peak + " / 32768" : "  ·  нет данных"));
        peak = total = 0;
        mic.setEnabled(true);
        system.setEnabled(Build.VERSION.SDK_INT >= 29);
    }

    @Override protected void onStop() {
        if (running) finishTest("Экран закрыт");
        super.onStop();
    }
}
