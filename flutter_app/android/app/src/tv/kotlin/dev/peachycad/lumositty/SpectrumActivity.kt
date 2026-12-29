package dev.peachycad.lumositty

import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SpectrumActivity : ComponentActivity() {
    private val silence = MutableStateFlow(false)
    private val bars = MutableStateFlow(FloatArray(BARS))
    private val settings get() = (application as Lumositty).server.settings
    private val source by lazy { settings.state.value.source }
    private var projection: MediaProjection? = null
    private var job: Job? = null
    private var requestedService = false
    private val revoked = object : MediaProjection.Callback() {
        override fun onStop() {
            if (projection != null) fail("Доступ к захвату отозван. Выберите источник.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Never replay a projection token or restart a microphone after process death.
        if (savedInstanceState != null) {
            fail("Сеанс завершён. Запустите светомузыку снова.")
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        val state = settings.state
        setContent {
            val config by state.collectAsState()
            val quiet by silence.collectAsState()
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                SpectrumCanvas(bars, config.hue, config.brightness)
                if (quiet) BasicText(
                    "Нет сигнала. Нажмите «Назад», чтобы сменить источник.",
                    style = TextStyle(color = Color.White, fontSize = 19.sp)
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        if (source == "system") requestProjection() else analyze()
    }

    @Suppress("DEPRECATION")
    private fun requestProjection() {
        val grant = intent.getParcelableExtra<Intent>("projection")
        intent.removeExtra("projection")
        if (grant == null || Build.VERSION.SDK_INT < 29) return fail("Захват звука недоступен.")
        val main = Handler(Looper.getMainLooper())
        val reply = object : ResultReceiver(main) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (isFinishing || isDestroyed || !requestedService) return
                if (resultCode != ProjectionService.READY) return fail("Служба захвата недоступна.")
                try {
                    val manager = getSystemService(MediaProjectionManager::class.java)
                    projection = requireNotNull(manager.getMediaProjection(RESULT_OK, grant))
                    projection?.registerCallback(revoked, main)
                    analyze()
                } catch (e: RuntimeException) {
                    fail("Захват недоступен. Выберите микрофон или демо.", e)
                }
            }
        }
        try {
            startForegroundService(Intent(this, ProjectionService::class.java).putExtra("ready", reply))
            requestedService = true
        } catch (e: RuntimeException) {
            fail("Служба захвата недоступна.", e)
        }
    }

    private fun analyze() {
        val token = projection
        val input = source
        val store = settings
        job = lifecycleScope.launch {
            try {
                withContext(Dispatchers.Default) {
                    analyzeAudio(input, token, store) { frame, quiet ->
                        bars.value = frame
                        silence.value = quiet
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Источник недоступен. Выберите другой.", e)
            }
        }
    }

    private fun fail(message: String, cause: Throwable? = null) {
        if (isFinishing) return
        if (cause != null) Log.w("Lumositty", message, cause)
        setResult(RESULT_CANCELED, Intent().putExtra("error", message))
        finish()
    }

    override fun onStop() {
        job?.cancel()
        projection?.let {
            projection = null
            it.unregisterCallback(revoked)
            it.stop()
        }
        if (requestedService) {
            requestedService = false
            stopService(Intent(this, ProjectionService::class.java))
        }
        if (!isFinishing) finish()
        super.onStop()
    }
}

@Composable
private fun SpectrumCanvas(bars: StateFlow<FloatArray>, hue: Int, brightness: Int) {
    val current = bars.collectAsState()
    val brushes = remember(hue, brightness) {
        List(BARS) { i ->
            val c = Color.hsv((hue + i * 105f / BARS) % 360f, .90f, brightness / 100f)
            Brush.verticalGradient(listOf(c.copy(alpha = .5f), c, c.copy(alpha = .5f)))
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val levels = current.value
        val step = size.width * (14f / 960f)
        val width = step * .65f
        val radius = width / 3f
        for (i in levels.indices) {
            val fraction = .92f * levels[i]
            if (size.height * fraction < 1f) continue
            // Scale a fixed gradient with each bar, avoiding shader allocation per frame.
            scale(scaleX = 1f, scaleY = fraction, pivot = center) {
                drawRoundRect(
                    brush = brushes[i],
                    topLeft = Offset(size.width / 30 + i * step, 0f),
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(radius, radius / fraction)
                )
            }
        }
    }
}
