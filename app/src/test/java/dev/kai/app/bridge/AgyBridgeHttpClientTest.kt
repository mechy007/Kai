package dev.kai.app.bridge

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import dev.kai.app.bridge.AgyBridgeHttpClient
import dev.kai.app.bridge.BridgeResult
import dev.kai.app.bridge.BridgeResult.Err
import dev.kai.app.bridge.BridgeResult.Ok
import dev.kai.app.t1.BridgeConfig
import dev.kai.app.t1.BridgeHealthResponse
import dev.kai.app.t1.BridgeStatusResponse
import dev.kai.app.t1.RiskTier

class AgyBridgeHttpClientTest {

    private lateinit var serverSocket: ServerSocket
    private lateinit var client: AgyBridgeHttpClient
    private var serverPort = 0

    private val executor: ExecutorService = Executors.newFixedThreadPool(4)

    private var lastRequestPath: String? = null
    private var lastRequestHeaders: Map<String, List<String>> = emptyMap()
    private var responseBody: String = "{}"
    private var responseCode: Int = 200

    @Before
    fun setUp() {
        serverSocket = ServerSocket(0)
        serverPort = serverSocket.localPort

        executor.submit {
            while (!serverSocket.isClosed) {
                try {
                    val socket = serverSocket.accept()
                    executor.submit { handleConnection(socket) }
                } catch (_: Exception) {
                    break
                }
            }
        }

        client = AgyBridgeHttpClient(
            BridgeConfig(
                host = "127.0.0.1",
                port = serverPort,
                csrfToken = "abcdefghijkl" // exactly 12 chars [0-9a-z]
            )
        )
    }

    @After
    fun tearDown() {
        serverSocket.close()
        executor.shutdownNow()
    }

    private fun handleConnection(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val output = socket.getOutputStream()

            // Read request line
            var requestLine: String? = null
            val headers = mutableMapOf<String, String>()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (line!!.isBlank()) break
                if (requestLine == null) {
                    requestLine = line
                } else {
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                    }
                }
            }

            lastRequestPath = requestLine?.substringAfter(' ')?.substringBefore(' ')
            lastRequestHeaders = headers.entries.associate { it.key.lowercase() to listOf(it.value) }

            val response = if (responseBody.isNotEmpty()) responseBody else "{}"
            val bytes = response.toByteArray(StandardCharsets.UTF_8)
            val responseStr = "HTTP/1.1 $responseCode OK\r\n" +
                "Content-Type: application/json\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "\r\n" +
                response
            output.write(responseStr.toByteArray(StandardCharsets.UTF_8))
            output.flush()
            socket.close()
        } catch (_: Exception) {
            // ignore
        }
    }

    @Test
    fun statusSendsFramedHeaderNotInUrlAndHealthIsAuthExempt() {
        val token = "abcdefghijkl"
        val expectedHeader = "x-ag${token}_9qx"
        assertThat(expectedHeader.length).isEqualTo(20)

        responseBody = """{"status":"ok","version":"1.0.0","timestamp":"2026-12-16T00:00:00Z"}"""
        val healthResult = client.health()
        assertThat(healthResult).isInstanceOf(Ok::class.java)
        val ok = healthResult as Ok<BridgeHealthResponse>
        assertThat(ok.value.status).isEqualTo("ok")
        assertThat(ok.value.version).isEqualTo("1.0.0")
        assertThat(lastRequestHeaders.containsKey(expectedHeader.lowercase())).isFalse()
        assertThat(lastRequestPath).isEqualTo("/api/health")
        assertThat(lastRequestPath!!).doesNotContain(token)

        responseBody = """{"status":"running","uptime":1.0,"timestamp":"2026-12-16T00:00:00Z"}"""
        val statusResult = client.status()
        assertThat(statusResult).isInstanceOf(Ok::class.java)
        assertThat(lastRequestHeaders.containsKey(expectedHeader.lowercase())).isTrue()
        assertThat(lastRequestPath).isEqualTo("/api/status")
        assertThat(lastRequestPath!!).doesNotContain(token)
    }

    @Test
    fun healthMissingVersionKeyReturnsNullVersion() {
        responseBody = """{"status":"ok","timestamp":"2026-12-16T00:00:00Z"}"""
        val result = client.health()
        val ok = result as Ok<BridgeHealthResponse>
        assertThat(ok.value.version).isNull()
    }

    @Test
    fun statusEndpointWorks() {
        responseBody = """{"status":"running","uptime":123.5,"timestamp":"2026-12-16T00:00:00Z","version":"2.0","hub":{"active":true,"csrf_token":"tok","address":"127.0.0.1:1234"}}"""
        val result = client.status()
        assertThat(result).isInstanceOf(Ok::class.java)
        val ok = result as Ok<BridgeStatusResponse>
        assertThat(ok.value.status).isEqualTo("running")
        assertThat(ok.value.uptime).isEqualTo(123.5)
        assertThat(ok.value.hubActive).isTrue()
    }

    @Test
    fun http200WithSuccessFalseReturnsError() {
        responseBody = """{"success":false,"error":"rate_limited","message":"too many requests"}"""
        responseCode = 200
        val result = client.health()
        assertThat(result).isInstanceOf(Err::class.java)
        val err = result as Err
        assertThat(err.statusCode).isEqualTo(200)
        assertThat(err.errorCode).isEqualTo("rate_limited")
        assertThat(err.errorMessage).isEqualTo("too many requests")
    }

    @Test
    fun http401ReturnsError() {
        responseBody = """{"error":"unauthorized"}"""
        responseCode = 401
        val result = client.status()
        assertThat(result).isInstanceOf(Err::class.java)
        val err = result as Err
        assertThat(err.statusCode).isEqualTo(401)
    }

    @Test
    fun http429ReturnsError() {
        responseBody = """{"error":"too_many_requests"}"""
        responseCode = 429
        val result = client.attention()
        assertThat(result).isInstanceOf(Err::class.java)
        val err = result as Err
        assertThat(err.statusCode).isEqualTo(429)
    }

    @Test
    fun attentionParsesChatsAndWaitingItems() {
        responseBody = """{"chats":[{"id":"chat-1","agent":"claude","state":"working","step":{"kind":"run","text":"running"},"waiting":[{"id":"item-1","kind":"approval","text":"clipped","full":"dangerous tail here","options":["approve","deny"]}]}]}"""
        val result = client.attention()
        val ok = result as Ok<List<BridgeChat>>
        assertThat(ok.value).hasSize(1)
        val chat = ok.value[0]
        assertThat(chat.id).isEqualTo("chat-1")
        assertThat(chat.waiting).hasSize(1)
        assertThat(chat.waiting[0].id).isEqualTo("item-1")
        assertThat(chat.waiting[0].text).isEqualTo("clipped")
        assertThat(chat.waiting[0].full).isEqualTo("dangerous tail here")
    }

    // ------------------------------------------------------------------
    // BridgeAttentionSafety: full vs text, R2/R3 denial
    // ------------------------------------------------------------------

    @Test
    fun safetyEvaluatesFullWhenPresent() {
        val item = BridgeItem(
            id = "i1", kind = "approval", tool = null,
            text = "read file",
            full = "rm -rf /",
            options = null, since = null
        )
        val verdict = BridgeAttentionSafety.evaluate(item)
        assertThat(verdict.approved).isFalse()
        assertThat(verdict.riskTier).isEqualTo(RiskTier.R2_CONSEQUENTIAL_EXEC)
        assertThat(verdict.evaluatedText).isEqualTo("rm -rf /")
    }

    @Test
    fun safetyFallsBackToTextWhenFullAbsent() {
        val item = BridgeItem(
            id = "i1", kind = "approval", tool = null,
            text = "edit config",
            full = null,
            options = null, since = null
        )
        val verdict = BridgeAttentionSafety.evaluate(item)
        assertThat(verdict.approved).isTrue()
        assertThat(verdict.riskTier).isEqualTo(RiskTier.R1_REVERSIBLE_LOCAL)
        assertThat(verdict.evaluatedText).isEqualTo("edit config")
    }

    @Test
    fun safetyDeniesR3ExternalIrreversible() {
        val item = BridgeItem(
            id = "i1", kind = "approval", tool = null,
            text = null, full = "git push --force origin main",
            options = null, since = null
        )
        val verdict = BridgeAttentionSafety.evaluate(item)
        assertThat(verdict.approved).isFalse()
        assertThat(verdict.riskTier).isEqualTo(RiskTier.R3_EXTERNAL_IRREVERSIBLE)
        assertThat(verdict.evaluatedText).contains("git push")
    }

    @Test
    fun safetyApprovesR0ReadOnly() {
        val item = BridgeItem(
            id = "i1", kind = "question", tool = null,
            text = null, full = "read the config file",
            options = null, since = null
        )
        val verdict = BridgeAttentionSafety.evaluate(item)
        assertThat(verdict.approved).isTrue()
        assertThat(verdict.riskTier).isEqualTo(RiskTier.R0_READ_ONLY)
    }
}
