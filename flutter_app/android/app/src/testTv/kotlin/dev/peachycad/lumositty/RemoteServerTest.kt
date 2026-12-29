package dev.peachycad.lumositty

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.FileNotFoundException
import java.net.BindException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS

class RemoteServerTest {
    private val code = "01234567"
    private val settings = SettingsStore(Settings()) { true }
    private val server = startRemoteServer("127.0.0.1", 0, code, settings) { path ->
        when (path) {
            "index.html" -> "<title>Lumositty</title>".byteInputStream()
            "canvaskit/canvaskit.wasm", "main.dart.js" -> path.byteInputStream()
            else -> throw FileNotFoundException(path)
        }
    }
    private val host = "127.0.0.1:" + runBlocking { server.engine.resolvedConnectors().single().port }
    private val client = OkHttpClient.Builder().connectTimeout(5, SECONDS).readTimeout(5, SECONDS).build()
    private val connections = mutableListOf<WebSocket>()

    @After
    fun close() {
        connections.forEach { it.cancel() }
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
        server.stop(0, 500)
    }

    @Test
    fun servesFlutterAssetsWithCorrectMediaTypes() {
        fun get(path: String) = client.newCall(Request.Builder().url("http://$host/$path").build()).execute()
        for ((path, type) in mapOf(
            "" to "text/html",
            "main.dart.js" to "text/javascript",
            "canvaskit/canvaskit.wasm" to "application/wasm"
        )) {
            get(path).use { response ->
                assertEquals(200, response.code)
                assertTrue(response.header("Content-Type").orEmpty().startsWith(type))
                assertTrue(response.body.string().contains(if (path.isEmpty()) "Lumositty" else path))
            }
        }
        get("main.dart.js?path=ignored").use {
            assertEquals(200, it.code)
            assertEquals("main.dart.js", it.body.string())
        }
        get("not-found").use { assertEquals(404, it.code) }
    }

    @Test
    fun occupiedPortFailsBeforeReportingReady() {
        val occupied = host.substringAfter(':').toInt()
        val cause = assertThrows(Exception::class.java) {
            startRemoteServer("127.0.0.1", occupied, code, settings) { throw FileNotFoundException() }
        }
        assertTrue(cause.toString(), generateSequence<Throwable>(cause) { it.cause }.any { it is BindException })
        assertEquals(examples["initial"], connect().next())
    }

    @Test
    fun rejectsWrongCodeOrMismatchedOrigin() {
        assertEquals(1008, connect("00000000?code=$code").closed.get(5, SECONDS).toInt())
        assertEquals(1008, connect("00000000").closed.get(5, SECONDS).toInt())
        assertEquals(1008, connect(origin = "http://other.invalid").closed.get(5, SECONDS).toInt())
    }

    @Test
    fun twoRemotesReceiveAuthoritativeStateAndOnlySenderGetsErrors() {
        val browser = connect(origin = "http://$host")
        val phone = connect()
        val pair = listOf(browser, phone)
        pair.forEach { assertEquals(examples["initial"], it.next()) }
        for (sample in examples.getValue("invalid").jsonArray) {
            val (message, reason) = sample.jsonArray
            browser.send(message)
            assertEquals(reason, browser.next().jsonObject["code"])
        }
        phone.send(examples.getValue("ping"))
        assertEquals(examples["pong"], phone.next())
        browser.send(examples.getValue("patch"))
        pair.forEach { assertEquals(examples["accepted"], it.next()) }
        val edits = examples.getValue("simultaneous").jsonObject
        browser.send(edits.getValue("browser"))
        pair.forEach { assertEquals(JsonPrimitive(60), it.next().jsonObject.getValue("settings").jsonObject["sensitivity"]) }
        phone.send(edits.getValue("phone"))
        pair.forEach { assertEquals(edits["accepted"], it.next()) }
        assertTrue(settings.select("mic"))
        pair.forEach { assertEquals(JsonPrimitive("mic"), it.next().jsonObject.getValue("settings").jsonObject["source"]) }
    }

    @Test
    fun independentEditsInFlightConvergeWithoutLosingEitherField() {
        val phone = connect()
        val browser = connect()
        val clients = listOf(phone, browser)
        clients.forEach { assertEquals(examples["initial"], it.next()) }
        phone.send(Json.parseToJsonElement("""{"type":"patch","settings":{"sensitivity":13}}"""))
        browser.send(Json.parseToJsonElement("""{"type":"patch","settings":{"hue":359}}"""))
        val expected = Json.parseToJsonElement(Settings(sensitivity = 13, hue = 359).snapshot())
        clients.forEach { remote ->
            // StateFlow may conflate the two edits. Both clients must reach the same final snapshot.
            val first = remote.next()
            if (first != expected) assertEquals(expected, remote.next())
        }
        assertEquals(expected, settings.snapshot())
        assertEquals(2L, settings.state.value.revision)
    }

    @Test
    fun disconnectedPhoneReceivesFreshSnapshotAfterReconnecting() {
        val scenario = examples.getValue("reconnect").jsonObject
        val phone = connect()
        val browser = connect()
        phone.next()
        browser.next()
        phone.send(Json.parseToJsonElement("""{"type":"patch","settings":{"sensitivity":77}}"""))
        assertEquals(scenario["before"], phone.next())
        assertEquals(scenario["before"], browser.next())
        phone.socket.cancel()
        browser.send(scenario.getValue("otherController"))
        assertEquals(scenario["after"], browser.next())
        assertEquals(scenario["after"], connect().next())
    }

    private fun connect(token: String = code, origin: String? = null): Remote {
        val remote = Remote()
        val builder = Request.Builder().url("ws://$host/ws/$token")
        if (origin != null) builder.header("Origin", origin)
        remote.socket = client.newWebSocket(builder.build(), remote)
        connections.add(remote.socket)
        return remote
    }

    private class Remote : WebSocketListener() {
        lateinit var socket: WebSocket
        val closed = CompletableFuture<Int>()
        private val queue = LinkedBlockingQueue<String>()

        fun send(data: JsonElement) {
            check(socket.send(data.toString()))
        }

        fun next() = Json.parseToJsonElement(checkNotNull(queue.poll(5, SECONDS)) { "Missing WebSocket message" })

        override fun onMessage(webSocket: WebSocket, text: String) {
            queue.add(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            closed.complete(code)
            webSocket.close(code, reason)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            closed.completeExceptionally(t)
        }
    }
}
