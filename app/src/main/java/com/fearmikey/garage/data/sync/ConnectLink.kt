package com.fearmikey.garage.data.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import java.net.URI
import java.net.URLDecoder

/**
 * Scan to connect: the QR code (or tapped link) Vectura Garage Server shows right after its
 * first-run setup and in its Settings › Connect a phone, each with a new app password.
 *
 * `vecturagarage://connect?v=1&url=<base URL>&user=<username>&pass=<app password>`
 *
 * Values are percent-encoded. Unknown extra parameters are ignored (so the server can add some
 * later within version 1); a different version is refused. Nothing is saved from here: the
 * settings screen shows the result in a confirmation sheet first. Pure Kotlin, unit-tested on the JVM.
 */
object ConnectLink {
    const val SCHEME = "vecturagarage"
    const val HOST = "connect"
    const val VERSION = 1

    data class Payload(val serverUrl: String, val username: String, val password: String) {
        /** WebDAV Cloud Sync uses the same server and app password under `/dav/`. */
        val webDavUrl: String get() = "$serverUrl/dav/"
        override fun toString(): String = "Payload(serverUrl=$serverUrl, username=$username, password=***)"
    }

    sealed interface Result {
        data class Ok(val payload: Payload) : Result
        data class Invalid(val reason: Reason) : Result
    }

    enum class Reason {
        /** Not a Vectura Garage Server code at all (another QR code, a VIN, a web link). */
        NOT_A_CONNECT_CODE,
        /** From a newer Vectura Garage Server than this app understands. */
        UNSUPPORTED_VERSION,
        /** The server address is missing or not an http(s) URL. */
        BAD_URL,
        /** Username or password missing. */
        MISSING_FIELDS,
    }

    fun looksLikeConnectLink(text: String?): Boolean = text?.trim()?.lowercase()?.startsWith("$SCHEME://") == true

    fun parse(text: String?): Result {
        val raw = text?.trim().orEmpty()
        val schemeEnd = raw.indexOf("://")
        if (schemeEnd <= 0 || !raw.substring(0, schemeEnd).equals(SCHEME, ignoreCase = true)) return Result.Invalid(Reason.NOT_A_CONNECT_CODE)
        val rest = raw.substring(schemeEnd + 3)
        val host = rest.substringBefore('?').substringBefore('#').trimEnd('/')
        if (!host.equals(HOST, ignoreCase = true) || '?' !in rest) return Result.Invalid(Reason.NOT_A_CONNECT_CODE)
        val params = LinkedHashMap<String, String>()
        for (pair in rest.substringAfter('?').substringBefore('#').split('&')) {
            if (pair.isEmpty()) continue
            val key = decode(pair.substringBefore('=')) ?: return Result.Invalid(Reason.NOT_A_CONNECT_CODE)
            val value = decode(pair.substringAfter('=', "")) ?: return Result.Invalid(Reason.NOT_A_CONNECT_CODE)
            // The first value wins; a repeated key can't override what was already read.
            params.putIfAbsent(key, value)
        }
        val version = params["v"]?.toIntOrNull() ?: return Result.Invalid(Reason.NOT_A_CONNECT_CODE)
        if (version != VERSION) return Result.Invalid(Reason.UNSUPPORTED_VERSION)
        val url = normalizeServerUrl(params["url"]) ?: return Result.Invalid(Reason.BAD_URL)
        val user = params["user"]?.trim().orEmpty()
        val pass = params["pass"].orEmpty()
        if (user.isEmpty() || pass.isEmpty()) return Result.Invalid(Reason.MISSING_FIELDS)
        return Result.Ok(Payload(url, user, pass))
    }

    /** An http(s) URL with a host and no credentials, without a trailing slash; null otherwise. */
    internal fun normalizeServerUrl(value: String?): String? {
        val v = value?.trim().orEmpty()
        if (v.isEmpty() || v.any { it.isWhitespace() || it.isISOControl() }) return null
        val uri = runCatching { URI(v) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        return v.trimEnd('/')
    }

    private fun decode(s: String): String? = runCatching { URLDecoder.decode(s, Charsets.UTF_8.name()) }.getOrNull()
}

/**
 * A tapped `vecturagarage://connect` link waiting for the sync screen (kept in memory only, never
 * in navigation arguments or saved state, because it carries the app password). The screen still
 * asks before anything is saved.
 */
object ConnectLinkInbox {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    fun offer(link: String) { _pending.value = link }

    /** Returns the waiting link once. */
    fun take(): String? = _pending.getAndUpdate { null }
}
