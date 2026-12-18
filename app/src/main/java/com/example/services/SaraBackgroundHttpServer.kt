package com.example.services

import com.example.diagnostics.SaraErrorLogger
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

private const val TAG = "SaraBackgroundHttp"

data class BackgroundHttpServerState(
    val isRunning: Boolean = false,
    val host: String = "127.0.0.1",
    val port: Int = 8765,
    val requestCount: Long = 0L,
    val lastError: String? = null,
) {
    val baseUrl: String get() = "http://$host:$port"
}

data class HttpCommandOutcome(
    val reply: String,
    val agent: String = "SARA",
    val runMode: String = "HYBRID",
    val isError: Boolean = false,
)

class SaraBackgroundHttpServer(
    private val indexHtmlProvider: () -> String,
    private val healthJsonProvider: suspend (BackgroundHttpServerState) -> String,
    private val historyJsonProvider: suspend () -> String,
    private val onExecuteCommand: suspend (String) -> HttpCommandOutcome,
    private val onEmergencyStop: suspend () -> Unit,
    private val syncJsonProvider: suspend (BackgroundHttpServerState) -> String = { "{\"status\":\"ready\"}" },
    private val onTriggerSync: suspend () -> String = { "{\"ok\":true,\"synced\":0}" },
) {
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleLock = Any()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    private val _state = MutableStateFlow(BackgroundHttpServerState())
    val state: StateFlow<BackgroundHttpServerState> = _state.asStateFlow()

    fun start(preferredPort: Int = 8765, host: String = "127.0.0.1"): Boolean {
        synchronized(lifecycleLock) {
            val currentSocket = serverSocket
            if (currentSocket != null && !currentSocket.isClosed && _state.value.isRunning) {
                return true
            }
            stopLocked()

            val bindAddress = InetAddress.getByName(host)
            val portsToTry = if (preferredPort == 0) {
                listOf(0)
            } else {
                (0..5).map { (preferredPort + it).coerceAtMost(65535) }
            }

            var opened: ServerSocket? = null
            var lastErr: Throwable? = null
            for (candidate in portsToTry) {
                try {
                    opened = ServerSocket(candidate, 16, bindAddress)
                    break
                } catch (t: Throwable) {
                    lastErr = t
                }
            }

            if (opened == null) {
                val msg = "Unable to bind SARA HTTP server on $host:$preferredPort (${lastErr?.localizedMessage})"
                SaraErrorLogger.error(TAG, msg, lastErr)
                _state.update { it.copy(isRunning = false, lastError = msg) }
                return false
            }

            serverSocket = opened
            val actualPort = opened.localPort
            _state.update {
                BackgroundHttpServerState(
                    isRunning = true,
                    host = host,
                    port = actualPort,
                    requestCount = it.requestCount,
                    lastError = null,
                )
            }
            SaraErrorLogger.info(TAG, "SARA Background HTTP Backend listening on http://$host:$actualPort")

            acceptJob = serverScope.launch {
                while (isActive && !opened.isClosed) {
                    try {
                        val client = opened.accept()
                        launch { handleClient(client) }
                    } catch (e: Throwable) {
                        if (!opened.isClosed) {
                            SaraErrorLogger.warn(TAG, "Server accept loop notice: ${e.localizedMessage}")
                        }
                        break
                    }
                }
            }
            return true
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.update { it.copy(isRunning = false) }
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 10_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = String(headerBytes, StandardCharsets.UTF_8)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().trim()
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                writeResponse(output, 400, "application/json", mapAdapter.toJson(mapOf("error" to "Malformed request")))
                return
            }

            val method = parts[0].uppercase()
            val rawPath = parts[1].substringBefore("?")
            var contentLength = 0
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    if (name == "content-length") {
                        contentLength = value.toIntOrNull()?.coerceIn(0, 1_048_576) ?: 0
                    }
                }
            }

            val bodyString = if (contentLength > 0) {
                val bodyBuf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(bodyBuf, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                String(bodyBuf, 0, readTotal, StandardCharsets.UTF_8)
            } else {
                ""
            }

            _state.update { it.copy(requestCount = it.requestCount + 1L) }

            if (method == "OPTIONS") {
                writeResponse(output, 204, "text/plain", "")
                return
            }

            when {
                method == "GET" && (rawPath == "/" || rawPath == "/index.html") -> {
                    val html = runCatching { indexHtmlProvider() }.getOrElse {
                        "<html><body><h2>SARA Backend Active</h2><p>http://${_state.value.host}:${_state.value.port}</p></body></html>"
                    }
                    writeResponse(output, 200, "text/html; charset=utf-8", html)
                }

                method == "GET" && (rawPath == "/api/health" || rawPath == "/api/status") -> {
                    val json = runCatching { healthJsonProvider(_state.value) }.getOrElse { err ->
                        mapAdapter.toJson(mapOf("status" to "degraded", "error" to (err.localizedMessage ?: "error")))
                    }
                    writeResponse(output, 200, "application/json; charset=utf-8", json)
                }

                method == "GET" && rawPath == "/api/sync" -> {
                    val json = runCatching { syncJsonProvider(_state.value) }.getOrElse { err ->
                        mapAdapter.toJson(mapOf("status" to "offline", "error" to (err.localizedMessage ?: "error")))
                    }
                    writeResponse(output, 200, "application/json; charset=utf-8", json)
                }

                method == "POST" && rawPath == "/api/sync" -> {
                    val json = runCatching { onTriggerSync() }.getOrElse { err ->
                        mapAdapter.toJson(mapOf("ok" to false, "error" to (err.localizedMessage ?: "sync failed")))
                    }
                    writeResponse(output, 200, "application/json; charset=utf-8", json)
                }

                method == "GET" && rawPath == "/api/history" -> {
                    val json = runCatching { historyJsonProvider() }.getOrDefault("{\"items\":[]}")
                    writeResponse(output, 200, "application/json; charset=utf-8", json)
                }

                method == "POST" && rawPath == "/api/command" -> {
                    val cmd = runCatching {
                        (mapAdapter.fromJson(bodyString)?.get("command") as? String).orEmpty()
                    }.getOrDefault("").trim()
                    if (cmd.isBlank()) {
                        writeResponse(
                            output,
                            400,
                            "application/json; charset=utf-8",
                            mapAdapter.toJson(mapOf("ok" to false, "error" to "Missing command field")),
                        )
                        return
                    }
                    val outcome = withTimeoutOrNull(60_000L) {
                        onExecuteCommand(cmd)
                    } ?: HttpCommandOutcome(
                        reply = "Command timed out in background runner.",
                        agent = "SARA",
                        runMode = "HYBRID",
                        isError = true,
                    )
                    val respJson = mapAdapter.toJson(
                        mapOf(
                            "ok" to !outcome.isError,
                            "command" to cmd,
                            "reply" to outcome.reply,
                            "agent" to outcome.agent,
                            "runMode" to outcome.runMode,
                            "isError" to outcome.isError,
                        ),
                    )
                    writeResponse(output, 200, "application/json; charset=utf-8", respJson)
                }

                method == "POST" && rawPath == "/api/stop" -> {
                    runCatching { onEmergencyStop() }
                    writeResponse(
                        output,
                        200,
                        "application/json; charset=utf-8",
                        mapAdapter.toJson(mapOf("ok" to true, "message" to "SARA tasks stopped")),
                    )
                }

                else -> {
                    writeResponse(
                        output,
                        404,
                        "application/json; charset=utf-8",
                        mapAdapter.toJson(mapOf("error" to "Not found: $rawPath")),
                    )
                }
            }
        }
    }

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var matched = 0
        val delimiter = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (out.size() < 16_384) {
            val b = input.read()
            if (b == -1) break
            out.write(b)
            if (b.toByte() == delimiter[matched]) {
                matched++
                if (matched == delimiter.size) {
                    return out.toByteArray()
                }
            } else {
                matched = if (b.toByte() == delimiter[0]) 1 else 0
            }
        }
        return if (out.size() > 0) out.toByteArray() else null
    }

    private fun writeResponse(
        output: OutputStream,
        statusCode: Int,
        contentType: String,
        body: String,
    ) {
        val reason = when (statusCode) {
            200 -> "OK"
            204 -> "No Content"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Internal Server Error"
        }
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.UTF_8)
        output.write(headers)
        if (bodyBytes.isNotEmpty()) {
            output.write(bodyBytes)
        }
        output.flush()
    }
}
