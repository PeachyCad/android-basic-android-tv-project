package dev.peachycad.lumositty

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive

private fun Context.capture(projection: MediaProjection?): AudioRecord {
    check(checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    val format = AudioFormat.Builder()
        .setSampleRate(RATE)
        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .build()
    val builder = AudioRecord.Builder()
        .setAudioFormat(format)
        .setBufferSizeInBytes(maxOf(HOP * 8, AudioRecord.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )))
    if (projection == null) {
        builder.setAudioSource(MediaRecorder.AudioSource.MIC)
    } else {
        if (Build.VERSION.SDK_INT < 29) error("Захват доступен с Android 10")
        val playback = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        builder.setAudioPlaybackCaptureConfig(playback)
    }
    return builder.build()
}

// A non-blocking read lets us release even if a device stops delivering PCM.
private suspend fun AudioRecord.readHop(buffer: ShortArray) {
    val deadline = SystemClock.elapsedRealtime() + 2000
    var offset = 0
    while (offset < buffer.size) {
        currentCoroutineContext().ensureActive()
        val n = read(buffer, offset, buffer.size - offset, AudioRecord.READ_NON_BLOCKING)
        check(n >= 0 && SystemClock.elapsedRealtime() < deadline) { "AudioRecord read: $n" }
        if (n == 0) delay(3)
        offset += n
    }
}

internal suspend fun Context.analyzeAudio(
    source: String,
    projection: MediaProjection?,
    settings: SettingsStore,
    publish: (FloatArray, Boolean) -> Unit
) {
    val record = when (source) {
        "demo" -> null
        "mic" -> capture(null)
        "system" -> capture(requireNotNull(projection))
        else -> error("Unknown audio source")
    }
    try {
        record?.let {
            it.startRecording()
            check(it.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        }
        val analyzer = Analyzer()
        val response = ResponseFilter()
        val silence = SilenceDetector(microphone = source == "mic")
        val pcm = ShortArray(HOP)
        var tick = 0L
        var lastReport = SystemClock.elapsedRealtime()
        var next = SystemClock.elapsedRealtimeNanos()
        while (currentCoroutineContext().isActive) {
            if (record != null) {
                record.readHop(pcm)
            } else {
                // Pace the synthetic signal against an absolute clock, including DSP cost.
                val now = SystemClock.elapsedRealtimeNanos()
                if (now > next + 100_000_000) next = now
                delay((next - now) / 1_000_000)
                next += HOP * 1_000_000_000L / RATE
                demoFrame(pcm, tick)
            }
            val config = settings.state.value
            val input = analyzer.analyze(pcm)
            val quiet = record != null && silence.update(input.volume)
            publish(response.apply(input, config.sensitivity, config.smoothing), quiet)
            if (++tick % 300 == 0L) {
                val now = SystemClock.elapsedRealtime()
                Log.i("Lumositty", "Analysis $source: 300 hops in ${now - lastReport} ms")
                lastReport = now
            }
        }
    } finally {
        record?.release()
    }
}
