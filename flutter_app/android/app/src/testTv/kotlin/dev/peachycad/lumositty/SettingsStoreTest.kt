package dev.peachycad.lumositty

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

internal val examples = Json.parseToJsonElement(
    checkNotNull(SettingsStoreTest::class.java.getResourceAsStream("/examples.json")) {
        "Missing contract/examples.json on test classpath"
    }.bufferedReader().use { it.readText() }
).jsonObject

internal fun SettingsStore.snapshot() = Json.parseToJsonElement(state.value.snapshot())

class SettingsStoreTest {
    @Test
    fun contractAndPersistence() {
        var disk = Settings()
        val store = SettingsStore(disk) { disk = it; true }
        assertEquals(examples["initial"], store.snapshot())
        assertNull(store.handle(examples.getValue("patch").toString()))
        assertEquals(examples["accepted"], store.snapshot())
        assertEquals(examples["accepted"], SettingsStore(disk) { true }.snapshot())
        assertTrue(store.select("demo"))
        assertFalse(store.select("invalid"))
        assertEquals("demo", disk.source)
        assertEquals(72, disk.sensitivity)
    }

    @Test
    fun invalidPatchesAreAtomic() {
        val store = SettingsStore(Settings()) { error("Invalid request reached persistence") }
        for (sample in examples.getValue("invalid").jsonArray) {
            val (message, reason) = sample.jsonArray
            val response = Json.parseToJsonElement(checkNotNull(store.handle(message.toString())))
            assertEquals(buildJsonObject { put("type", "error"); put("code", reason) }, response)
        }
        for (raw in listOf("no json", "null", "[]", "{}", """{"type":"ping","settings":{}}""")) {
            assertEquals("""{"type":"error","code":"invalid_message"}""", store.handle(raw))
        }
        assertEquals(Settings(), store.state.value)
    }

    @Test
    fun writeFailureCannotPublishUncommittedValues() {
        val store = SettingsStore(Settings()) { false }
        assertEquals("""{"type":"error","code":"storage"}""", store.handle(examples["patch"].toString()))
        assertFalse(store.select("mic"))
        assertEquals(Settings(), store.state.value)
    }

    @Test
    fun acceptsBoundsAndAcknowledgesUnchangedValues() {
        val store = SettingsStore(Settings()) { true }
        val message = """{"type":"patch","settings":{"sensitivity":0,"smoothing":100,"brightness":0,"hue":359}}"""
        repeat(2) { assertNull(store.handle(message)) }
        assertEquals(Settings(0, 100, 359, 0, revision = 2), store.state.value)
        assertEquals("""{"type":"pong"}""", store.handle("""{ "type" : "ping" }"""))
    }

    @Test
    fun restoresOnlyValidSettingsAndKeepsOtherKeys() {
        val values = mapOf(
            "source" to "invalid",
            "sensitivity" to "72",
            "smoothing" to 101,
            "brightness" to 0,
            "hue" to 359,
        )
        assertEquals(Settings(brightness = 0, hue = 359), restoredSettings(values))
        assertEquals(Settings(source = "demo"), restoredSettings(mapOf("source" to "demo")))
    }

    @Test
    fun pairingCodeRequiresSuccessfulCommitEvenAfterFailedAttempt() {
        val cached = mutableMapOf<String, String>()
        val initial = cached.toMap()
        var writes = 0
        val code by lazy {
            pairingCode(initial["code"]) {
                cached["code"] = it
                ++writes == 2
            }
        }
        assertThrows(IllegalStateException::class.java) { code.length }
        assertTrue(code.matches(Regex("[0-9]{8}")))
        assertEquals(cached["code"], code)
        assertEquals(2, writes)
        assertEquals("01234567", pairingCode("01234567") { error("no write expected") })
        assertThrows(IllegalStateException::class.java) { pairingCode("broken") { false } }
    }

    @Test
    fun storageExceptionDoesNotChangeStateAndNextRequestStillWorks() {
        var writable = false
        val store = SettingsStore(Settings()) {
            if (!writable) throw IOException("test write failure")
            true
        }
        val patch = examples.getValue("patch").toString()
        assertEquals("""{"type":"error","code":"storage"}""", store.handle(patch))
        assertEquals(Settings(), store.state.value)
        writable = true
        assertNull(store.handle(patch))
        assertEquals(examples["accepted"], store.snapshot())
    }

    @Test
    fun rejectsNonJsonIntegerLiterals() {
        val store = SettingsStore(Settings()) { error("Bad number reached persistence") }
        for (number in listOf("01", "+1", "001", "1e2", "1.0")) {
            val result = store.handle("""{"type":"patch","settings":{"hue":$number}}""")
            assertEquals(JsonPrimitive("error"), Json.parseToJsonElement(checkNotNull(result)).jsonObject["type"])
        }
        assertEquals(Settings(), store.state.value)
    }
}
