package cz.kinovna.core.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Normalization of a server address entered by the user ("192.168.1.10" → "http://192.168.1.10:8096/"). */
object ServerUrl {
    const val DEFAULT_PORT = 8096

    private val explicitPort = Regex("^[a-zA-Z]+://[^/]+:\\d+")

    /**
     * Candidates to verify, in order. With a scheme only the entered address; without a scheme first
     * `https://` (a domain behind a reverse proxy, e.g. "kinovna.example.com"), then `http://…:8096`.
     * With a port but no scheme only http (the port is Kinovna directly).
     */
    fun candidates(input: String): List<HttpUrl> {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.contains("://")) return listOfNotNull(normalize(trimmed))
        val plain = normalize(trimmed) ?: return emptyList()
        val hasPort = Regex("^[^/]+:[0-9]+").containsMatchIn(trimmed)
        val https = if (hasPort) null else normalize("https://$trimmed")
        return listOfNotNull(https, plain)
    }

    fun normalize(input: String): HttpUrl? {
        val trimmed = input.trim()
        val hasScheme = trimmed.contains("://")
        var text = trimmed.trimEnd('/')
        if (text.isEmpty() || (hasScheme && !text.contains("://"))) return null
        if (!hasScheme) text = "http://$text"
        val parsed = "$text/".toHttpUrlOrNull() ?: return null
        // Without a port, http gets the default Kinovna port; https keeps 443 (reverse proxy).
        return if (parsed.scheme == "http" && !explicitPort.containsMatchIn(text)) {
            parsed.newBuilder().port(DEFAULT_PORT).build()
        } else {
            parsed
        }
    }
}
