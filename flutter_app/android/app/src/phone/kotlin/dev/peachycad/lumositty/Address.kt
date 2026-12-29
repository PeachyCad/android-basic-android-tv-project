package dev.peachycad.lumositty

private val pattern = Regex("""(?:http://)?([0-9]{1,3}(?:\.[0-9]{1,3}){3}):8787/?#([0-9]{8})""")

fun normalizeAddress(raw: String): String? {
    val (ip, code) = pattern.matchEntire(raw.trim())?.destructured ?: return null
    val parts = ip.split('.').map { it.toInt() }
    if (parts.any { it > 255 } || parts.joinToString(".") != ip) return null
    val (a, b) = parts
    val privateNetwork = a == 10 || a == 172 && b in 16..31 || a == 192 && b == 168
    return if (privateNetwork) "http://$ip:8787/#$code" else null
}
