package dev.peachycad.lumositty

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.path
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.InputStream
import java.net.BindException
import java.util.logging.Level
import java.util.logging.Logger

internal fun startRemoteServer(
    host: String,
    port: Int,
    code: String,
    settings: SettingsStore,
    openAsset: (String) -> InputStream,
): EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration> {
    // CIO also reports bind failures on its launch coroutine. Without an engine-local
    // handler Android terminates the process before the shell can offer a retry.
    val errors = CoroutineExceptionHandler { _, error ->
        if (error !is BindException) {
            Logger.getLogger("Lumositty").log(Level.WARNING, "Ktor server failed", error)
        }
    }
    val server = CoroutineScope(errors).embeddedServer(CIO, host = host, port = port) {
        install(WebSockets) { maxFrameSize = 2048 }
        routing {
            webSocket("/ws/{code}") {
                val origin = call.request.headers[HttpHeaders.Origin]
                val authority = call.request.headers[HttpHeaders.Host]
                if (call.request.path() != "/ws/$code" || origin != null && origin != "http://$authority") {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "access"))
                    return@webSocket
                }
                // Subscribe before reading patches so each connection starts with a snapshot.
                val updates = launch(start = CoroutineStart.UNDISPATCHED) {
                    settings.state.collect { send(it.snapshot()) }
                }
                try {
                    for (frame in incoming) {
                        if (frame !is Frame.Text) {
                            close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "text only"))
                            break
                        }
                        val raw = frame.readText()
                        val response = withContext(Dispatchers.IO) { settings.handle(raw) }
                        if (response != null) send(response)
                    }
                } finally {
                    updates.cancel()
                }
            }
            get("/{path...}") {
                val segments = call.pathParameters.getAll("path").orEmpty()
                if (segments.any { it == "." || it == ".." || '/' in it || '\\' in it || '\u0000' in it }) {
                    call.respond(HttpStatusCode.BadRequest)
                    return@get
                }
                val path = segments.joinToString("/").ifEmpty { "index.html" }
                val stream = try {
                    openAsset(path)
                } catch (_: FileNotFoundException) {
                    call.respond(HttpStatusCode.NotFound)
                    return@get
                }
                call.response.header(HttpHeaders.CacheControl, "no-cache")
                call.respondOutputStream(assetType(path)) { stream.use { it.copyTo(this) } }
            }
        }
    }
    try {
        return server.start(wait = false)
    } catch (e: Exception) {
        runCatching { server.stop(0, 200) }
        throw e
    }
}

private fun assetType(path: String): ContentType = when (path.substringAfterLast('.')) {
    "wasm" -> ContentType.parse("application/wasm")
    "js", "mjs" -> ContentType.parse("text/javascript")
    "html" -> ContentType.Text.Html
    "json" -> ContentType.Application.Json
    "ttf" -> ContentType.parse("font/ttf")
    "woff2" -> ContentType.parse("font/woff2")
    "png" -> ContentType.Image.PNG
    "svg" -> ContentType.parse("image/svg+xml")
    "css" -> ContentType.Text.CSS
    else -> ContentType.Application.OctetStream
}
