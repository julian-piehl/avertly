package de.rimuru.avertly.data.report

import java.net.URI

/**
 * Stands in for hosts and Wi-Fi names in a bug report, which ends up in a public issue: each gets a
 * placeholder by its kind, the same one wherever it appears, so the report still shows which
 * address is which and whether the Wi-Fi is a home network.
 */
class Placeholders {
    private val hosts = mutableMapOf<String, String>()
    private val networks = mutableMapOf<String, String>()

    /** [url] with its host replaced; scheme, port and path stay. */
    fun url(url: String?): String {
        if (url.isNullOrBlank()) return "-"
        val uri = runCatching { URI(url) }.getOrNull()
        val host = uri?.host ?: return "<unreadable address>"
        val port = if (uri.port >= 0) ":${uri.port}" else ""
        return "${uri.scheme}://${host(host)}$port${uri.rawPath.orEmpty()}"
    }

    fun host(host: String): String =
        hosts.getOrPut(host.lowercase().removeSurrounding("[", "]")) {
            val kind = kind(host.lowercase().removeSurrounding("[", "]"))
            "<$kind ${'A' + hosts.values.count { it.startsWith("<$kind ") }}>"
        }

    fun network(ssid: String?): String =
        if (ssid.isNullOrBlank()) "-"
        else networks.getOrPut(ssid) { "<network ${networks.size + 1}>" }

    private fun kind(host: String) =
        when {
            host.endsWith(".ui.nabu.casa") -> "Nabu Casa"
            IPV4.matches(host) -> if (privateIpv4(host)) "local IP" else "public IP"
            ':' in host ->
                if (host.startsWith("fd") || host.startsWith("fe80")) "local IP" else "public IP"
            '.' !in host || LOCAL_SUFFIXES.any { host.endsWith(it) } -> "local name"
            else -> "domain"
        }

    private fun privateIpv4(host: String): Boolean {
        val (a, b) = host.split('.').map { it.toInt() }
        return a == 10 ||
            a == 127 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 100 && b in 64..127)
    }

    private companion object {
        val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        val LOCAL_SUFFIXES =
            listOf(".local", ".lan", ".home", ".internal", ".home.arpa", ".localdomain")
    }
}
