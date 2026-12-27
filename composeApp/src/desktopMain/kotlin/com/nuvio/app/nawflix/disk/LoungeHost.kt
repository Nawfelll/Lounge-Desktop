package com.nuvio.app.nawflix.disk

import com.sun.net.httpserver.*
import java.io.Closeable
import java.net.*
import java.nio.channels.FileChannel
import java.nio.ByteBuffer
import java.nio.file.*
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

@Serializable
internal data class ScreenKey(val hash: String, val name: String)
internal data class ScreenRequest(val key: ScreenKey, val code: String, val expires: Long)
internal const val LOUNGE_PORT = 49286

internal fun localAddresses() = NetworkInterface.getNetworkInterfaces().toList()
    .filter { it.isUp && !it.isLoopback }
    .flatMap { it.inetAddresses.toList() }
    .filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }

internal class LoungeHost(
    private val dir: Path,
    private val port: Int = LOUNGE_PORT,
    private val bind: InetAddress? = null
) : Closeable {
    private val random = SecureRandom()
    private val devices = dir.resolve("screens.json")
    private val workers = ThreadPoolExecutor(4, 12, 30, TimeUnit.SECONDS, SynchronousQueue(),
        ThreadFactory { r -> Thread(r, "Lounge • diffusion").apply { isDaemon = true } })
    val known = MutableStateFlow<List<ScreenKey>>(emptyList())
    val request = MutableStateFlow<ScreenRequest?>(null)
    val expires = MutableStateFlow(0L)
    val streams = MutableStateFlow(0)
    val cinema = MutableStateFlow(SharedCinema.empty)
    private var https: HttpsServer? = null
    private var udp: DatagramSocket? = null
    @Volatile private var running = false
    private val certificate by lazy {
        Files.createDirectories(dir)
        val pem = dir.resolve("identity.pem")
        if (Files.exists(pem)) HeldCertificate.decode(Files.readString(pem))
        else HeldCertificate.Builder().commonName("Lounge Server").duration(3650, TimeUnit.DAYS)
            .addSubjectAlternativeName("lounge.local").build().also {
                Files.writeString(pem, it.certificatePem() + it.privateKeyPkcs8Pem(), StandardOpenOption.CREATE_NEW)
            }
    }
    val publicId get() = digest(certificate.certificate.encoded).take(8).uppercase()

    @Synchronized fun start() {
        check(!running)
        known.value = if (Files.exists(devices)) Json.decodeFromString<List<ScreenKey>>(Files.readString(devices)) else emptyList()
        val ssl = HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val answer = ("LOUNGE/1 " + Base64.getEncoder().encodeToString(certificate.certificate.encoded)).toByteArray()
        try {
            val socket = DatagramSocket(InetSocketAddress(bind, port))
            udp = socket
            val listener = HttpsServer.create(InetSocketAddress(bind, port), 16)
            https = listener
            listener.httpsConfigurator = HttpsConfigurator(ssl)
            listener.executor = workers
            listener.createContext("/") { exchange ->
                try { serve(exchange) } catch (_: Exception) {
                    runCatching { exchange.sendResponseHeaders(500, -1) }
                } finally { exchange.close() }
            }
            running = true
            listener.start()
            Thread({
                while (!socket.isClosed) {
                    try {
                        val query = DatagramPacket(ByteArray(40), 40)
                        socket.receive(query)
                        if (local(query.address) && String(query.data, 0, query.length) == "LOUNGE/1 DISCOVER")
                            socket.send(DatagramPacket(answer, answer.size, query.socketAddress))
                    } catch (_: Exception) { if (socket.isClosed) break }
                }
            }, "Lounge • découverte").apply { isDaemon = true; start() }
        } catch (e: Exception) { close(); throw e }
    }

    private fun local(ip: InetAddress) = ip.isLoopbackAddress || (ip is Inet4Address && ip.isSiteLocalAddress)

    @Synchronized fun pairing(enable: Boolean) {
        request.value = null
        expires.value = if (enable) System.currentTimeMillis() + 120_000L else 0
    }

    private fun persist(list: List<ScreenKey>) {
        val temp = dir.resolve("screens.tmp")
        Files.writeString(temp, Json.encodeToString(list))
        Files.move(temp, devices, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        known.value = list
    }

    @Synchronized fun approve(item: ScreenRequest) {
        if (running && item == request.value && item.expires > System.currentTimeMillis()) {
            persist(known.value + item.key)
            pairing(false)
        }
    }

    @Synchronized fun revoke(key: ScreenKey) = persist(known.value - key)

    @Synchronized private fun ask(hash: String, label: String): ScreenRequest? {
        val now = System.currentTimeMillis()
        if (!running || expires.value <= now || known.value.size >= 24) return null
        val current = request.value
        if (current != null && current.expires > now) return current.takeIf { it.key.hash == hash }
        val name = label.filter { it.isLetterOrDigit() || it in " ._-" }.take(40).trim().ifEmpty { "Android TV" }
        return ScreenRequest(ScreenKey(hash, name), random.nextInt(1_000_000).toString().padStart(6,'0'),
            expires.value).also { request.value = it }
    }

    private fun serve(x: HttpExchange) {
        fun end(status: Int) = x.sendResponseHeaders(status, -1)
        if (!running || !local(x.remoteAddress.address) || !local(x.localAddress.address)) return end(403)
        if (x.requestMethod != "GET" && x.requestMethod != "HEAD") return end(405)
        val path = x.requestURI.rawPath
        val secret = x.requestHeaders.getFirst("Authorization")?.takeIf { it.startsWith("Bearer ") }
            ?.drop(7)?.takeIf { it.matches(Regex("[a-f0-9]{64}")) } ?: return end(401)
        val hash = digest(secret.toByteArray())
        fun allowed() = running && known.value.any { it.hash == hash }
        x.responseHeaders.set("Cache-Control", "private, no-store")
        fun body(code: Int, bytes: ByteArray) {
            if (x.requestMethod == "HEAD") {
                x.responseHeaders.set("Content-Length", bytes.size.toString())
                return end(code)
            }
            x.sendResponseHeaders(code, bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        if (!allowed()) {
            if (path != "/pair") return end(401)
            val item = ask(hash, x.requestHeaders.getFirst("X-Screen").orEmpty()) ?: return end(403)
            return body(202, item.code.toByteArray())
        }
        if (path == "/pair") return end(204)
        val snapshot = cinema.value
        if (path == "/index") {
            val tag = "\"${snapshot.revision}\""
            x.responseHeaders.set("ETag", tag)
            if (tag == x.requestHeaders.getFirst("If-None-Match")) return end(304)
            x.responseHeaders.set("Content-Type","application/json; charset=utf-8")
            return body(200, snapshot.bytes)
        }
        if (!path.startsWith("/media/")) return end(404)
        val id = path.removePrefix("/media/")
        val asset = snapshot.assets[id] ?: return end(404)
        val file = asset.resolve() ?: return end(404)
        val type = when (file.toFile().extension.lowercase()) {
            "mp4","m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "ts","m2ts" -> "video/mp2t"
            "vtt" -> "text/vtt"
            "srt" -> "application/x-subrip"
            "ssa","ass" -> "text/x-ssa"
            else -> "application/octet-stream"
        }
        FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { input ->
            val size = input.size()
            val range = x.requestHeaders.getFirst("Range")
            val slice = byteSlice(range, size)
            x.responseHeaders.set("Accept-Ranges", "bytes")
            if (slice == null) {
                x.responseHeaders.set("Content-Range", "bytes */$size")
                return end(416)
            }
            val code = if (range == null) 200 else 206
            var remaining = slice.last - slice.first + 1
            if (range != null) x.responseHeaders.set("Content-Range","bytes ${slice.first}-${slice.last}/$size")
            x.responseHeaders.set("Content-Type", type)
            x.responseHeaders.set("Content-Length", remaining.toString())
            if (x.requestMethod == "HEAD" || remaining == 0L) return end(code)
            input.position(slice.first)
            x.sendResponseHeaders(code, remaining)
            streams.update { it + 1 }
            try {
                x.responseBody.use { output ->
                    val buffer = ByteBuffer.allocate(128 * 1024)
                    while (remaining > 0 && allowed() && cinema.value.assets[id] == asset) {
                        buffer.clear()
                        buffer.limit(minOf(buffer.capacity().toLong(), remaining).toInt())
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer.array(), 0, n)
                        remaining -= n
                    }
                }
            } finally { streams.update { it - 1 } }
        }
    }

    @Synchronized override fun close() {
        running = false
        pairing(false)
        udp?.close()
        https?.stop(0)
        workers.shutdownNow()
        cinema.value = SharedCinema.empty
    }
}
