package dev.kai.app.t1

/**
 * Pure contract/request types for the `agy_ide_bridge` localhost HTTP/WebSocket bridge
 * (per task #46 spec). Clean-room: zero code copied from the GPL-3.0 `agy_ide_bridge`.
 *
 * These are request/response DTOs only. The transport (HttpURLConnection/WebSocket) and the
 * actual socket calls are intentionally out of scope here — adding OkHttp for WebSockets
 * requires explicit user approval (spec §1.5).
 */

import java.security.MessageDigest

/** Bridge connection configuration. Default host is loopback only (§1.1). */
data class BridgeConfig(
    val host: String = "127.0.0.1",
    val port: Int = 1234,
    /** 12-character [0-9a-z] CSRF token resolved from user-supplied secure config — never hardcoded. */
    val csrfToken: String,
    val connectTimeoutMs: Int = 20_000,
    val readTimeoutMs: Int = 180_000
) {
    init {
        require(csrfToken.matches(Regex("[0-9a-z]{12}"))) {
            "Bridge CSRF token must be exactly 12 chars from [0-9a-z], got '${csrfToken.length}' chars"
        }
        require(host == "127.0.0.1" || host == "::1" || host == "localhost") {
            "Default bridge connections must be loopback unless an explicit remote endpoint is configured"
        }
    }
}

/** The 20-byte framed CSRF header: "x-ag" + 12-char token + "_9qx" (§1.2). */
object BridgeAuth {
    fun framedHeaderName(csrfToken: String): String = "x-ag${csrfToken}_9qx"

    /** Verify the framed header name is exactly 20 bytes. */
    fun isValidFramedHeader(name: String): Boolean = name.toByteArray(Charsets.UTF_8).size == 20

    /** Auth-exempt paths only bypass AuthMiddleware when there is no WebSocket Upgrade header (§1.2). */
    val authExemptPaths = setOf("/api/health", "/health", "/ping")

    /** WebSocket /ws is never auth-exempt. */
    fun isWebSocketPath(path: String): Boolean = path == "/ws"
}

/** Canonical JSON error envelope shape returned by many bridge handlers (§1.3). */
data class BridgeErrorEnvelope(
    val success: Boolean,
    val error: String?,
    val message: String?
)

/** GET /api/health response shape (auth-exempt without Upgrade). */
data class BridgeHealthResponse(
    val status: String,
    val timestamp: String,
    val version: String?
)

/** GET /api/status response shape (excerpt of the fields Kai consumes). */
data class BridgeStatusResponse(
    val status: String,
    val uptime: Double,
    val timestamp: String,
    val version: String?,
    val hubActive: Boolean,
    val hubCsrfToken: String?,
    val hubAddress: String?
)

/** Client -> server WebSocket frame types (§1.3 B). */
enum class WsFrameType { PING, ATTACH_SESSION, ABORT, SEND_PROMPT }

/** Server -> client WebSocket frame types (§1.3 B). */
enum class WsBroadcastType { HUB_STATUS, ATTENTION, GIT_STATUS_CHANGED, AUTH_LOGIN_URL, AGY_ACCOUNT_CHANGED }

/**
 * SHA-256 helper used to fingerprint adapter requests/responses for the contract layer
 * (AdapterResult.adapterFingerprint §4.3) — pure Kotlin, no external crypto.
 */
fun sha256Hex(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}
