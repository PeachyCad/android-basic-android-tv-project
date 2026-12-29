package dev.peachycad.lumositty

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.*
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.*
import java.net.BindException

class ShellActivity : FlutterActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var channel: MethodChannel
    private var pending: MethodChannel.Result? = null
    private val app get() = application as Lumositty
    private val server get() = app.server

    override fun getDartEntrypointFunctionName() = "mainShell"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "lumositty/tv")
        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "start" -> scope.launch {
                    val response = withContext(app.serverQueue) {
                        runCatching { mapOf("url" to server.start()) }.getOrElse {
                            android.util.Log.e("Lumositty", "Server unavailable", it)
                            val reason = when {
                                it.message == "Нет локальной сети IPv4" -> "Нет локальной сети IPv4"
                                generateSequence(it) { cause -> cause.cause }.any { cause -> cause is BindException } ->
                                    "Порт 8787 занят"
                                else -> "Пульт недоступен"
                            }
                            mapOf("issue" to reason)
                        }
                    }
                    result.success(response + ("source" to server.settings.state.value.source))
                }
                "source" -> scope.launch {
                    val ok = withContext(app.serverQueue) { server.settings.select(call.arguments as String) }
                    if (ok) result.success(null) else result.error("storage", "Не удалось сохранить источник", null)
                }
                "open" -> {
                    val source = server.settings.state.value.source
                    if (pending != null || source != call.arguments) {
                        result.error("source", "Повторите выбор источника", null)
                        return@setMethodCallHandler
                    }
                    pending = result
                    when {
                        source == "demo" -> show()
                        source == "system" && Build.VERSION.SDK_INT < 29 -> fail("Нужен Android 10. Выберите микрофон или демо.")
                        source == "mic" && !packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) ->
                            fail("Микрофона нет. Выберите другой источник.")
                        checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
                        else -> authorize()
                    }
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun authorize() {
        if (server.settings.state.value.source == "mic") return show()
        try {
            startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 42)
        } catch (_: Exception) { fail("Захват недоступен. Выберите демо или микрофон.") }
    }

    private fun fail(text: String) {
        pending?.success(text)
        pending = null
    }

    private fun show(data: Intent? = null) {
        startActivityForResult(Intent(this, SpectrumActivity::class.java).putExtra("projection", data), 43)
        pending?.success(null)
        pending = null
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        if (request == 41 && pending != null) {
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) authorize()
            else fail("Нет доступа к звуку. Выберите демо или разрешите звук в настройках.")
        }
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 42 && pending != null) {
            if (result == RESULT_OK && data != null) show(data)
            else fail("Захват отменён. Выберите микрофон или демо.")
        }
        if (request == 43 && ::channel.isInitialized) channel.invokeMethod("audio", data?.getStringExtra("error"))
    }

    override fun onDestroy() {
        scope.cancel()
        if (isFinishing) app.stopServer()
        super.onDestroy()
    }
}

class Lumositty : Application() {
    val server by lazy { Server(this) }
    // Keep stop/start in lifecycle order even if the user immediately reopens the app.
    val serverQueue = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + serverQueue)

    fun stopServer() {
        scope.launch { server.stop() }
    }
}
