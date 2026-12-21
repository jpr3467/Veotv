package com.example.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

data class LocalWifiSyncSession(
    val hostIp: String,
    val port: Int,
    val code: String
) {
    val displayAddress: String get() = "$hostIp:$port"
}

/**
 * Temporary local-LAN HTTP sender for transferring an encrypted .vortex snapshot directly
 * from a phone to an Android TV on the same Wi-Fi network without a file manager or USB drive.
 */
class LocalWifiSyncServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var autoStopJob: Job? = null

    private val _session = MutableStateFlow<LocalWifiSyncSession?>(null)
    val session: StateFlow<LocalWifiSyncSession?> = _session.asStateFlow()

    private val _servedCount = MutableStateFlow(0)
    val servedCount: StateFlow<Int> = _servedCount.asStateFlow()

    fun start(encryptedEnvelopeJson: String): Result<LocalWifiSyncSession> {
        stop()
        return runCatching {
            val payloadBytes = encryptedEnvelopeJson.toByteArray(Charsets.UTF_8)
            require(payloadBytes.size <= MAX_PAYLOAD_BYTES) {
                "El respaldo excede el tamaño máximo permitido (2 MB)."
            }
            val hostIp = findLocalLanIpv4()
                ?: throw IllegalStateException("Conecta este dispositivo al Wi-Fi para enviar a tu TV.")
            val code = "%04d".format(1000 + SecureRandom().nextInt(9000))
            val socket = runCatching { ServerSocket(DEFAULT_PORT) }
                .getOrElse { ServerSocket(0) }
                .apply { soTimeout = 1_500 }

            val activeSession = LocalWifiSyncSession(
                hostIp = hostIp,
                port = socket.localPort,
                code = code
            )
            serverSocket = socket
            _servedCount.value = 0
            _session.value = activeSession

            acceptJob = scope.launch {
                val expectedCodeBytes = code.toByteArray(Charsets.UTF_8)
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: continue
                    launch {
                        handleClient(client, expectedCodeBytes, payloadBytes)
                    }
                }
            }

            // Auto-shutdown after 10 minutes so no temporary listener stays open indefinitely.
            autoStopJob = scope.launch {
                kotlinx.coroutines.delay(10 * 60 * 1000L)
                stop()
            }

            activeSession
        }
    }

    private fun handleClient(
        socket: Socket,
        expectedCodeBytes: ByteArray,
        payloadBytes: ByteArray
    ) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 4_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                val requestLine = reader.readLine()?.trim().orEmpty()
                if (!requestLine.startsWith("GET ")) {
                    writeHttpResponse(client, 405, "text/plain", "Method Not Allowed".toByteArray(Charsets.UTF_8))
                    return
                }
                val target = requestLine.split(" ").getOrNull(1).orEmpty()
                val path = target.substringBefore('?')
                if (path != "/sync") {
                    writeHttpResponse(client, 404, "text/plain", "Not Found".toByteArray(Charsets.UTF_8))
                    return
                }
                val query = target.substringAfter('?', "")
                val providedCode = query.split('&')
                    .mapNotNull { param ->
                        val kv = param.split('=', limit = 2)
                        if (kv.size == 2 && kv[0] == "code") kv[1].trim() else null
                    }
                    .firstOrNull()
                    .orEmpty()

                val isValidCode = MessageDigest.isEqual(
                    providedCode.toByteArray(Charsets.UTF_8),
                    expectedCodeBytes
                )
                if (!isValidCode) {
                    writeHttpResponse(client, 403, "text/plain", "Forbidden".toByteArray(Charsets.UTF_8))
                    return
                }

                writeHttpResponse(client, 200, "application/json; charset=utf-8", payloadBytes)
                _servedCount.value = _servedCount.value + 1
            }
        }
    }

    private fun writeHttpResponse(socket: Socket, statusCode: Int, contentType: String, body: ByteArray) {
        val reason = when (statusCode) {
            200 -> "OK"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Error"
        }
        val headers = "HTTP/1.1 $statusCode $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    fun stop() {
        autoStopJob?.cancel()
        autoStopJob = null
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _session.value = null
    }

    companion object {
        const val DEFAULT_PORT = 8765
        const val MAX_PAYLOAD_BYTES = 2 * 1024 * 1024

        fun findLocalLanIpv4(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
                val candidates = mutableListOf<String>()
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    for (addr in intf.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val ip = addr.hostAddress.orEmpty()
                            if (isPrivateLanIpv4(ip, allowLoopback = false)) {
                                candidates.add(ip)
                            }
                        }
                    }
                }
                candidates.firstOrNull { it.startsWith("192.168.") }
                    ?: candidates.firstOrNull { it.startsWith("10.") }
                    ?: candidates.firstOrNull()
            }.getOrNull()
        }

        fun isPrivateLanIpv4(host: String, allowLoopback: Boolean = true): Boolean {
            val parts = host.trim().split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b) = octets
            return when {
                a == 192 && b == 168 -> true
                a == 10 -> true
                a == 172 && b in 16..31 -> true
                allowLoopback && a == 127 -> true
                else -> false
            }
        }
    }
}

object LocalWifiSyncClient {
    fun parseHostAndPort(rawInput: String): Pair<String, Int>? {
        val cleaned = rawInput.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
            .trim()
        if (cleaned.isBlank()) return null

        val host: String
        val port: Int
        if (cleaned.contains(':')) {
            val parts = cleaned.split(':', limit = 2)
            host = parts[0].trim()
            port = parts[1].trim().toIntOrNull() ?: return null
        } else {
            host = cleaned
            port = LocalWifiSyncServer.DEFAULT_PORT
        }
        if (port !in 1024..65535) return null
        if (!LocalWifiSyncServer.isPrivateLanIpv4(host, allowLoopback = true)) return null
        return host to port
    }

    suspend fun fetchFromPhone(rawHostAndPort: String, rawCode: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = parseHostAndPort(rawHostAndPort)
                    ?: throw IllegalArgumentException("Ingresa la IP local del celular (ej. 192.168.1.25:8765).")
                val code = rawCode.trim().filter { it.isDigit() }
                require(code.length == 4) { "Ingresa el código de 4 dígitos que aparece en tu celular." }

                val (host, port) = parsed
                val url = URL("http://$host:$port/sync?code=$code")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 20_000
                    instanceFollowRedirects = false
                }
                try {
                    val status = conn.responseCode
                    when (status) {
                        200 -> {
                            val bytes = conn.inputStream.use { input ->
                                val buffer = ByteArray(8 * 1024)
                                val out = java.io.ByteArrayOutputStream()
                                var total = 0
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    total += read
                                    if (total > LocalWifiSyncServer.MAX_PAYLOAD_BYTES) {
                                        throw IllegalStateException("El respaldo recibido supera el límite permitido.")
                                    }
                                    out.write(buffer, 0, read)
                                }
                                out.toByteArray()
                            }
                            String(bytes, Charsets.UTF_8)
                        }
                        403 -> throw IllegalArgumentException("Código incorrecto. Verifica los 4 dígitos en tu celular.")
                        else -> throw IllegalStateException("El celular no pudo enviar el respaldo (HTTP $status).")
                    }
                } catch (err: java.net.SocketTimeoutException) {
                    throw IllegalStateException("No se pudo conectar al celular. Verifica que ambos estén en el mismo Wi-Fi y la ventana siga abierta.", err)
                } catch (err: java.net.ConnectException) {
                    throw IllegalStateException("Conexión rechazada. Verifica la IP, el código y que el celular siga enviando por Wi-Fi.", err)
                } finally {
                    conn.disconnect()
                }
            }
        }
}
