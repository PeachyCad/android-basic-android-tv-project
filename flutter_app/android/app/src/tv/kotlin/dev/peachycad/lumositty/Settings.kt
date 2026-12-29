package dev.peachycad.lumositty

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*
import java.io.IOException

data class Settings(
    val sensitivity: Int = 50,
    val smoothing: Int = 35,
    val hue: Int = 168,
    val brightness: Int = 85,
    val source: String = "system",
    val revision: Long = 0,
) {
    fun snapshot() = buildJsonObject {
        put("type", "snapshot")
        putJsonObject("settings") {
            put("sensitivity", sensitivity)
            put("smoothing", smoothing)
            put("hue", hue)
            put("brightness", brightness)
            put("source", source)
        }
    }.toString()
}

private val sources = setOf("system", "mic", "demo")

// Preserve valid preferences even if one key has an obsolete type or range.
internal fun restoredSettings(values: Map<String, *>): Settings {
    val defaults = Settings()
    fun number(key: String, fallback: Int, max: Int = 100): Int =
        (values[key] as? Int)?.takeIf { it in 0..max } ?: fallback

    return Settings(
        sensitivity = number("sensitivity", defaults.sensitivity),
        smoothing = number("smoothing", defaults.smoothing),
        hue = number("hue", defaults.hue, 359),
        brightness = number("brightness", defaults.brightness),
        source = (values["source"] as? String)?.takeIf { it in sources } ?: defaults.source,
    )
}

// Serialise validation, durable write and publication across all controllers.
class SettingsStore(initial: Settings, private val save: (Settings) -> Boolean) {
    private val current = MutableStateFlow(initial)
    val state = current.asStateFlow()

    private fun commit(next: Settings): String? {
        val saved = try {
            save(next)
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
        if (!saved) return "storage"
        current.value = next.copy(revision = current.value.revision + 1)
        return null
    }

    @Synchronized
    fun select(source: String): Boolean {
        if (source !in sources) return false
        return commit(current.value.copy(source = source)) == null
    }

    // A successful patch is acknowledged by the next full snapshot on state.
    internal fun handle(raw: String): String? {
        val data = try {
            Json.parseToJsonElement(raw) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: return errorMessage("invalid_message")
        if (data.size == 1 && data["type"] == JsonPrimitive("ping")) return """{"type":"pong"}"""
        return patch(data)?.let(::errorMessage)
    }

    private fun errorMessage(code: String) = """{"type":"error","code":"$code"}"""

    @Synchronized
    private fun patch(data: JsonObject): String? {
        val fields = data["settings"] as? JsonObject ?: return "invalid_message"
        if (data.size != 2 || data["type"] != JsonPrimitive("patch") || fields.isEmpty()) {
            return "invalid_message"
        }
        var next = current.value
        for ((key, field) in fields) {
            val max = when (key) {
                "sensitivity", "smoothing", "brightness" -> 100
                "hue" -> 359
                else -> return "unknown_field"
            }
            if (field !is JsonPrimitive || field.isString) return "invalid_value"
            val value = field.content.toIntOrNull() ?: return "invalid_value"
            // JsonElement retains unquoted literals such as +1 or 01. Kotlin's
            // toIntOrNull() accepts those even though they are not JSON numbers.
            if (value !in 0..max || field.content != value.toString() && field.content != "-0") {
                return "invalid_value"
            }
            next = when (key) {
                "sensitivity" -> next.copy(sensitivity = value)
                "smoothing" -> next.copy(smoothing = value)
                "brightness" -> next.copy(brightness = value)
                else -> next.copy(hue = value)
            }
        }
        return commit(next)
    }
}
