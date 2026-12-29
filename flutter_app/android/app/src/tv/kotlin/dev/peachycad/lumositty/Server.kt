package dev.peachycad.lumositty

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import java.net.Inet4Address
import java.security.SecureRandom

private const val PORT = 8787

// KTX edit(commit = true) returns Unit. The client must see a storage error
// when the synchronous disk write fails, so retain the editor's Boolean result.
private fun SharedPreferences.commitChecked(write: SharedPreferences.Editor.() -> Unit): Boolean =
    edit().apply(write).commit()

class Server(private val context: Context) {
    private val prefs = context.getSharedPreferences("lumositty", Context.MODE_PRIVATE)
    private val initial = prefs.all
    val settings = SettingsStore(restoredSettings(initial)) { value ->
        prefs.commitChecked {
            putInt("sensitivity", value.sensitivity)
            putInt("smoothing", value.smoothing)
            putInt("hue", value.hue)
            putInt("brightness", value.brightness)
            putString("source", value.source)
        }
    }

    // SharedPreferences may update its memory cache even if commit() fails.
    // A retry must not use that cache as proof that the pairing code was saved.
    private val code by lazy {
        pairingCode(initial["code"]) { candidate ->
            prefs.commitChecked { putString("code", candidate) }
        }
    }
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    // A Wi-Fi network without internet may not be the default network. We only need
    // a one-time inventory when displaying the QR, not a continuously registered callback.
    @Suppress("DEPRECATION")
    private fun lanAddress(): String {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val networks = (listOfNotNull(cm.activeNetwork) + cm.allNetworks).distinct()
        for (network in networks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
            val links = cm.getLinkProperties(network)?.linkAddresses ?: continue
            for (link in links) {
                val ip = link.address
                if (ip is Inet4Address && ip.isSiteLocalAddress) return ip.hostAddress ?: continue
            }
        }
        stop()
        error("Нет локальной сети IPv4")
    }

    @Synchronized
    fun start(): String {
        val ip = lanAddress()
        if (engine == null) {
            engine = startRemoteServer("0.0.0.0", PORT, code, settings) { path ->
                context.assets.open("remote/$path")
            }
        }
        return "http://$ip:$PORT/#$code"
    }

    @Synchronized
    fun stop() {
        val running = engine ?: return
        engine = null
        running.stop(100, 500)
    }
}

internal fun pairingCode(saved: Any?, persist: (String) -> Boolean): String {
    if (saved is String && saved.matches(Regex("[0-9]{8}"))) return saved
    val code = SecureRandom().nextInt(100_000_000).toString().padStart(8, '0')
    check(persist(code)) { "Не удалось сохранить код ТВ" }
    return code
}
