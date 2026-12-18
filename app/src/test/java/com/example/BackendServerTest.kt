package com.example

import com.example.core.ai.LocalAiServerProvider
import com.example.core.ai.OnlineAiProvider
import com.example.core.device.DeviceActionExecutor
import com.example.core.device.LocalExecutionResult
import com.example.core.device.NetworkStatus
import com.example.core.engine.CommandProgress
import com.example.core.engine.SaraCommandEngine
import com.example.core.model.EffectiveRunMode
import com.example.core.model.LanguageMode
import com.example.core.model.SystemTelemetry
import com.example.services.HttpCommandOutcome
import com.example.services.SaraBackgroundHttpServer
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class BackendServerTest {

    private val client = OkHttpClient()
    private val mapAdapter = Moshi.Builder().build().adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    @Test
    fun `background http server serves index health command stop and cors headers`() {
        var stopCalled = false
        var lastCommand: String? = null

        val server = SaraBackgroundHttpServer(
            indexHtmlProvider = { "<!DOCTYPE html><html><body>SARA_WEB_OK</body></html>" },
            healthJsonProvider = { st ->
                mapAdapter.toJson(
                    mapOf(
                        "status" to "ok",
                        "serverRunning" to st.isRunning,
                        "port" to st.port,
                    ),
                )
            },
            historyJsonProvider = {
                mapAdapter.toJson(
                    mapOf("items" to listOf(mapOf("role" to "sara", "text" to "Ready"))),
                )
            },
            onExecuteCommand = { cmd ->
                lastCommand = cmd
                HttpCommandOutcome(reply = "Executed: $cmd", agent = "Phone Control", runMode = "OFFLINE LOCAL")
            },
            onEmergencyStop = {
                stopCalled = true
            },
        )

        assertTrue(server.start(preferredPort = 0))
        val port = server.state.value.port
        assertTrue(port > 0)

        try {
            // GET /
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("*", resp.header("Access-Control-Allow-Origin"))
                assertTrue(resp.body?.string().orEmpty().contains("SARA_WEB_OK"))
            }

            // GET /api/health
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/api/health").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val body = resp.body?.string().orEmpty()
                assertTrue(body.contains("\"status\":\"ok\""))
                assertTrue(body.contains("\"serverRunning\":true"))
            }

            // GET /api/history
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/api/history").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(resp.body?.string().orEmpty().contains("Ready"))
            }

            // POST /api/command
            val cmdBody = mapAdapter.toJson(mapOf("command" to "YouTube kholo"))
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/api/command").post(cmdBody).build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val parsed = mapAdapter.fromJson(resp.body?.string().orEmpty())!!
                assertEquals(true, parsed["ok"])
                assertEquals("Executed: YouTube kholo", parsed["reply"])
                assertEquals("YouTube kholo", lastCommand)
            }

            // POST /api/stop
            val emptyBody = "{}".toRequestBody("application/json; charset=utf-8".toMediaType())
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/api/stop").post(emptyBody).build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(stopCalled)
            }
        } finally {
            server.stop()
            assertFalse(server.state.value.isRunning)
        }
    }

    @Test
    fun `local ai server provider health check and sse completion work against local endpoint`() = runBlocking(Dispatchers.IO) {
        val mockSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val mockPort = mockSocket.localPort

        val serverThread = thread(start = true, isDaemon = true) {
            repeat(2) {
                mockSocket.accept().use { sock ->
                    val reader = sock.getInputStream().bufferedReader()
                    val requestLine = reader.readLine().orEmpty()
                    var contentLength = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("content-length:")) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val buf = CharArray(contentLength)
                        reader.read(buf, 0, contentLength)
                    }
                    val out = sock.getOutputStream()
                    if (requestLine.contains("/v1/models")) {
                        val body = """{"data":[{"id":"llama-3.2-3b-instruct"}]}"""
                        val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n"
                        out.write((headers + body).toByteArray())
                    } else {
                        val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"Namaste \"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"from Local AI\"}}]}\n\ndata: [DONE]\n\n"
                        val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${sse.length}\r\nConnection: close\r\n\r\n"
                        out.write((headers + sse).toByteArray())
                    }
                    out.flush()
                }
            }
        }

        try {
            val provider = LocalAiServerProvider()
            val health = provider.checkHealth("http://127.0.0.1:$mockPort")
            assertTrue(health.reachable)
            assertTrue(health.models.contains("llama-3.2-3b-instruct"))

            val chunks = provider.streamChatCompletion(
                endpoint = "http://127.0.0.1:$mockPort",
                model = "llama-3.2-3b-instruct",
                systemPrompt = "",
                userPrompt = "Hello",
                languageMode = LanguageMode.HINGLISH,
            ).toList()
            assertEquals("Namaste from Local AI", chunks.last())
        } finally {
            runCatching { mockSocket.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun `command engine falls back to local ai server when online ai fails`() = runBlocking {
        val mockSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val mockPort = mockSocket.localPort

        val serverThread = thread(start = true, isDaemon = true) {
            repeat(2) {
                mockSocket.accept().use { sock ->
                    val reader = sock.getInputStream().bufferedReader()
                    val requestLine = reader.readLine().orEmpty()
                    var contentLength = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("content-length:")) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val buf = CharArray(contentLength)
                        reader.read(buf, 0, contentLength)
                    }
                    val out = sock.getOutputStream()
                    if (requestLine.contains("/v1/models")) {
                        val body = """{"data":[{"id":"llama-3.2-3b-instruct"}]}"""
                        val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n"
                        out.write((headers + body).toByteArray())
                    } else {
                        val body = """{"choices":[{"message":{"content":"Failover local answer ready"}}]}"""
                        val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n"
                        out.write((headers + body).toByteArray())
                    }
                    out.flush()
                }
            }
        }

        try {
            val noOpDevice = object : DeviceActionExecutor {
                override fun executeLocalIntent(
                    rawCommand: String,
                    telemetry: SystemTelemetry,
                    networkStatus: NetworkStatus,
                ) = LocalExecutionResult(false, "")
            }
            val failingOnline = object : OnlineAiProvider {
                override fun streamResponse(userCommand: String, languageMode: LanguageMode): Flow<String> = flow {
                    throw IOException("Simulated cloud outage")
                }
            }

            val engine = SaraCommandEngine(
                deviceExecutor = noOpDevice,
                onlineAiProvider = failingOnline,
                localAiProvider = LocalAiServerProvider(),
                localEndpointProvider = { "http://127.0.0.1:$mockPort" },
            )

            val events = engine.executeCommand(
                rawCommand = "Explain Kotlin coroutines briefly",
                effectiveRunMode = EffectiveRunMode.ONLINE,
                languageMode = LanguageMode.ENGLISH,
                telemetry = SystemTelemetry(),
                networkStatus = NetworkStatus(true, "Wi-Fi"),
            ).toList()

            val done = events.last() as CommandProgress.Completed
            assertFalse(done.isError)
            assertEquals("Failover local answer ready", done.finalText)
        } finally {
            runCatching { mockSocket.close() }
            serverThread.join(1000)
        }
    }
}
