package dev.kai.app.bridge

import dev.kai.app.t1.BridgeAuth
import dev.kai.app.t1.BridgeConfig
import dev.kai.app.t1.BridgeHealthResponse
import dev.kai.app.t1.BridgeStatusResponse
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Thrown when a bridge request fails either at the HTTP status level (401/409/429/503/…)
 * or at the JSON-envelope level (HTTP 200 with `"success": false` / `"error"`).
 */
class BridgeHttpException(
    val statusCode: Int,
    message: String,
    val errorCode: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)

/** Result of a bridge call — captures both HTTP-status and JSON-envelope failures. */
sealed interface BridgeResult<out T> {
    data class Ok<T>(val value: T) : BridgeResult<T>
    data class Err(
        val statusCode: Int,
        val errorCode: String?,
        val errorMessage: String?,
        val cause: Throwable? = null
    ) : BridgeResult<Nothing> {
        override fun toString(): String =
            "BridgeResult.Err(statusCode=$statusCode, errorCode=$errorCode, errorMessage=$errorMessage)"
    }
}

/**
 * Clean-room HTTP adapter for the localhost `agy_ide_bridge` (§1.1–1.3).
 *
 * Uses only standard `java.net.HttpURLConnection` + Android `org.json` — zero new Gradle
 * dependencies, zero code copied from the GPL-3.0 bridge.
 *
 * Security invariants (§1.2):
 *  - The 20-byte framed header `x-ag<12-char-token>_9qx` is sent as a header, never in URL/query.
 *  - Default connections are loopback-only (`127.0.0.1` / `::1` / `localhost`).
 *  - `/api/health` is auth-exempt; all other calls carry the framed header.
 *  - Both HTTP status codes AND `"success": false` / `"error"` JSON envelopes are checked,
 *    since some Go handlers return HTTP 200 with `"success": false`.
 */
class AgyBridgeHttpClient(private val config: BridgeConfig) {

    private val baseUrl = "http://${config.host}:${config.port}"

    private fun framedHeaderName() = BridgeAuth.framedHeaderName(config.csrfToken)

    // ------------------------------------------------------------------
    // Endpoints
    // ------------------------------------------------------------------

    fun health(): BridgeResult<BridgeHealthResponse> =
        request("GET", "/api/health", authExempt = true, body = null) { json ->
            BridgeHealthResponse(
                status = json.optString("status", "") ?: "",
                timestamp = json.optString("timestamp", "") ?: "",
                version = json.optString("version", "").takeIf { it.isNotBlank() }
            )
        }

    fun status(): BridgeResult<BridgeStatusResponse> =
        request("GET", "/api/status", authExempt = false, body = null) { json ->
            val hub = json.optJSONObject("hub")
            BridgeStatusResponse(
                status = json.optString("status", "") ?: "",
                uptime = json.optDouble("uptime", 0.0),
                timestamp = json.optString("timestamp", "") ?: "",
                version = json.optString("version", "").takeIf { it.isNotBlank() },
                hubActive = hub?.optBoolean("active", false) ?: false,
                hubCsrfToken = hub?.optString("csrf_token", "")?.takeIf { it.isNotBlank() },
                hubAddress = hub?.optString("address", "")?.takeIf { it.isNotBlank() }
            )
        }

    fun attention(): BridgeResult<List<BridgeChat>> =
        request("GET", "/api/attention", authExempt = false, body = null) { json ->
            val chats = json.optJSONArray("chats")
            if (chats == null) emptyList()
            else (0 until chats.length()).map { i ->
                val c = chats.getJSONObject(i)
                chatFromJson(c)
            }
        }

    fun answerAttention(request: BridgeAttentionAnswerRequest): BridgeResult<Unit> =
        request("POST", "/api/attention/answer", authExempt = false, body = answerRequestToJson(request)) { json ->
            Unit
        }

    fun abort(conversationId: String): BridgeResult<Unit> =
        request("POST", "/api/abort", authExempt = false, body = abortRequestToJson(conversationId)) { json ->
            Unit
        }

    // ------------------------------------------------------------------
    // Generic request: checks JSON envelope THEN HTTP status
    // ------------------------------------------------------------------

    private fun <T> request(
        method: String,
        path: String,
        authExempt: Boolean,
        body: String?,
        parser: (JSONObject) -> T
    ): BridgeResult<T> {
        val conn = openConnection(path).apply {
            requestMethod = method
            connectTimeout = config.connectTimeoutMs
            readTimeout = config.readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            if (!authExempt) {
                setRequestProperty(framedHeaderName(), "1") // any non-empty value (§1.2)
            }
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            }
        }

        var statusCode = 0
        var responseBody = ""
        try {
            statusCode = conn.responseCode
            responseBody = readBody(conn)
        } finally {
            conn.disconnect()
        }

        return evaluateResponse(statusCode, responseBody, parser)
    }

    private fun openConnection(path: String): HttpURLConnection {
        val url = URL("$baseUrl$path") // token never placed in URL/query (§1.2)
        return url.openConnection() as HttpURLConnection
    }

    private fun readBody(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode >= 400) conn.errorStream else conn.inputStream
        return stream?.use { it.bufferedReader().readText() } ?: ""
    }

    private fun <T> evaluateResponse(
        statusCode: Int,
        responseBody: String,
        parser: (JSONObject) -> T
    ): BridgeResult<T> {
        // Attempt to parse the JSON error/success envelope.
        var json: JSONObject? = null
        var parseError: Exception? = null
        try {
            json = JSONObject(responseBody)
        } catch (e: Exception) {
            parseError = e
        }

        val errorCode = json?.optString("error", "")?.takeIf { it.isNotBlank() }
        val errorMessage = json?.optString("message", "")?.takeIf { it.isNotBlank() }

        // Some Go handlers return HTTP 200 with "success": false — catch that first (§1.3).
        if (json != null && json.has("success") && !json.getBoolean("success")) {
            return BridgeResult.Err(
                statusCode,
                errorCode,
                errorMessage ?: "bridge request returned success=false"
            )
        }

        // HTTP status failures (401/409/429/503/…).
        if (statusCode >= 400) {
            return BridgeResult.Err(
                statusCode,
                errorCode,
                errorMessage ?: "HTTP $statusCode",
                parseError
            )
        }

        return BridgeResult.Ok(parser(json ?: JSONObject("{}")))
    }

    // ------------------------------------------------------------------
    // JSON request / response helpers
    // ------------------------------------------------------------------

    private fun answerRequestToJson(request: BridgeAttentionAnswerRequest): String {
        val json = JSONObject().apply {
            put("agent", request.agent)
            put("chat_id", request.chatId)
            put("item_id", request.itemId)
            put("action", request.action)
            request.answer?.let { put("answer", it) }
            request.message?.let { put("message", it) }
        }
        return json.toString()
    }

    private fun abortRequestToJson(conversationId: String): String {
        return JSONObject().apply { put("conversationId", conversationId) }.toString()
    }

    private fun chatFromJson(c: JSONObject): BridgeChat {
        val waiting = c.optJSONArray("waiting")
        val items = if (waiting == null) emptyList() else (0 until waiting.length()).map { i ->
            itemFromJson(waiting.getJSONObject(i))
        }
        val stepObj = c.optJSONObject("step")
        return BridgeChat(
            agent = c.optString("agent", "") ?: "",
            id = c.optString("id", "") ?: "",
            state = c.optString("state", "") ?: "",
            step = if (stepObj == null) null else BridgeStep(stepObj.optString("kind", ""), stepObj.optString("text", "").takeIf { it.isNotBlank() }),
            waiting = items,
            started = c.optLong("started", 0L).takeIf { it > 0 },
            ended = c.optLong("ended", 0L).takeIf { it > 0 },
            finalText = c.optString("final", "").takeIf { it.isNotBlank() },
            error = c.optString("error", "").takeIf { it.isNotBlank() },
            seq = c.optLong("seq", 0L).takeIf { it > 0 }
        )
    }

    private fun itemFromJson(i: JSONObject): BridgeItem =
        BridgeItem(
            id = i.optString("id", "") ?: "",
            kind = i.optString("kind", "") ?: "",
            tool = i.optString("tool", "").takeIf { it.isNotBlank() },
            text = i.optString("text", "").takeIf { it.isNotBlank() },
            full = i.optString("full", "").takeIf { it.isNotBlank() },
            options = i.optJSONArray("options")?.let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            },
            since = i.optLong("since", 0L).takeIf { it > 0 }
        )
}

/** Request body for `POST /api/attention/answer` (§1.3 B). */
data class BridgeAttentionAnswerRequest(
    val agent: String,
    val chatId: String,
    val itemId: String,
    val action: String, // "approve" | "deny" | "answer"
    val answer: String? = null,
    val message: String? = null
)
