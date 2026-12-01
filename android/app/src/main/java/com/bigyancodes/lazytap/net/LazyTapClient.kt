package com.bigyancodes.lazytap.net

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import com.bigyancodes.lazytap.data.PairedPc
import com.bigyancodes.lazytap.data.PairingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val label: String) : ConnectionState
    data class Connected(val pcName: String, val host: String) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

/**
 * Talks to the LazyTap Agent on the PC (protocol: docs/protocol-v2.md).
 *
 * - TCP 47800 over TLS, with the PC's certificate pinned at pairing: pairing, login, commands
 * - UDP 47801: pointer motion, signed with a per-connection HMAC key
 * - UDP 47802: finds the PC if its IP address changed
 */
class LazyTapClient {

    companion object {
        private const val PROTOCOL = "LT2"
        private const val CONNECT_TIMEOUT_MS = 2_500
        private const val HANDSHAKE_TIMEOUT_MS = 6_000
        private const val MOTION_INTERVAL_MS = 8L   // ~120 Hz
        private const val PING_INTERVAL_MS = 2_000L
        private const val UDP_PORT = 47801
        private const val PACKET_SIZE = 32
    }

    private class Io(socket: SSLSocket) {
        val reader: BufferedReader = socket.inputStream.bufferedReader(Charsets.UTF_8)
        val writer: BufferedWriter = socket.outputStream.bufferedWriter(Charsets.UTF_8)

        fun send(line: String) {
            writer.write(line)
            writer.write("\n")
            writer.flush()
        }

        fun readReply(): String = reader.readLine() ?: throw IOException("The PC closed the connection.")
    }

    private class Opened(val socket: SSLSocket, val io: Io, val host: String) {
        /** Closes the socket if [block] fails, so a refused pairing doesn't leak a connection. */
        inline fun <T> closeOnError(block: () -> T): T = try {
            block()
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private class Session(
        val socket: SSLSocket,
        val udp: DatagramSocket,
        val address: InetAddress,
        val sessionId: Int,
        key: ByteArray,
        val outbox: Channel<String>,
    ) {
        val sequence = AtomicInteger(0)
        val mac: Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }

        fun close() {
            outbox.close()
            runCatching { socket.close() }
            runCatching { udp.close() }
        }
    }

    /** The PC says no (wrong code, removed phone, …): show its reason as-is. */
    private class DeniedException(message: String) : IOException(message)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generation = AtomicInteger(0)

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _pingMs = MutableStateFlow<Long?>(null)
    val pingMs: StateFlow<Long?> = _pingMs.asStateFlow()

    /** What's playing, volume and brightness on the PC (null until the first update). */
    private val _pcState = MutableStateFlow<PcState?>(null)
    val pcState: StateFlow<PcState?> = _pcState.asStateFlow()

    private val _artwork = MutableStateFlow<Artwork?>(null)
    val artwork: StateFlow<Artwork?> = _artwork.asStateFlow()

    @Volatile
    private var session: Session? = null

    val isConnected: Boolean get() = session != null

    private val motionLock = Any()
    private var pendingX = 0f
    private var pendingY = 0f
    private var pendingScroll = 0f

    // ---------- Public API ----------

    /** First-time pairing using the PC's QR code. Saves the PC, then stays connected. */
    fun pair(link: PairingLink, phoneName: String, store: PairingStore) {
        start("Pairing with ${link.pcName}…") {
            val opened = openTls(link.hosts, link.port, link.fingerprint, discover = false)
            opened.closeOnError {
                opened.io.send("PAIR $PROTOCOL ${link.code} ${base64(phoneName)}")
                val parts = expect(opened.io.readReply(), "PAIRED", minParts = 3)
                store.save(
                    PairedPc(
                        fingerprint = link.fingerprint,
                        name = link.pcName,
                        hosts = (listOf(opened.host) + link.hosts).distinct(),
                        port = link.port,
                        deviceId = parts[1],
                        deviceKey = parts[2],
                    ),
                )
            }
            opened
        }
    }

    /** Connects to an already-paired PC. Finds it on the network if its IP changed. */
    fun connect(pc: PairedPc, store: PairingStore) {
        start("Connecting to ${pc.name}…") {
            val opened = openTls(pc.hosts, pc.port, pc.fingerprint, discover = true)
            if (opened.host != pc.hosts.firstOrNull()) store.rememberHost(pc.fingerprint, opened.host)
            opened.closeOnError { opened.io.send("AUTH $PROTOCOL ${pc.deviceId} ${pc.deviceKey}") }
            opened
        }
    }

    fun disconnect() {
        closeSession()
        _state.value = ConnectionState.Disconnected
        _pingMs.value = null
        _pcState.value = null
        _artwork.value = null
    }

    /** Relative pointer movement in PC pixels (fractions carry over to the next packet). */
    fun move(dx: Float, dy: Float) {
        if (session == null) return
        synchronized(motionLock) {
            pendingX += dx
            pendingY += dy
        }
    }

    /** Wheel amount; 120 = one notch, negative = scroll down. */
    fun scroll(amount: Float) {
        if (session == null) return
        synchronized(motionLock) { pendingScroll += amount }
    }

    /** Sends a command such as "CLICK L" or "MEDIA PLAYPAUSE". */
    fun command(line: String) {
        session?.outbox?.trySend(line)
    }

    fun typeText(text: String) {
        if (text.isNotEmpty()) command("TEXT ${base64(text)}")
    }

    // ---------- Session lifecycle ----------

    private fun start(label: String, open: suspend () -> Opened) {
        val gen = closeSession()
        _state.value = ConnectionState.Connecting(label)
        _pingMs.value = null
        _pcState.value = null
        _artwork.value = null
        synchronized(motionLock) { pendingX = 0f; pendingY = 0f; pendingScroll = 0f }

        scope.launch {
            var socket: SSLSocket? = null
            try {
                val opened = open()
                socket = opened.socket

                // WELCOME <sessionId hex> <key hex> <base64 pcName>
                val welcome = expect(opened.io.readReply(), "WELCOME", minParts = 3)
                val sessionId = welcome[1].toLongOrNull(16)?.toInt() ?: throw IOException("Invalid reply from the PC.")
                val key = hexToBytes(welcome[2])?.takeIf { it.size == 32 } ?: throw IOException("Invalid reply from the PC.")
                val pcName = welcome.getOrNull(3)?.let(::fromBase64) ?: opened.host
                opened.socket.soTimeout = 0

                val current = Session(
                    socket = opened.socket,
                    udp = DatagramSocket(),
                    address = opened.socket.inetAddress,
                    sessionId = sessionId,
                    key = key,
                    outbox = Channel(Channel.UNLIMITED),
                )
                if (generation.get() != gen) {
                    current.close()
                    return@launch
                }
                session = current
                _state.value = ConnectionState.Connected(pcName, opened.host)
                current.outbox.trySend("SUBSCRIBE") // live now-playing, volume and brightness

                coroutineScope {
                    launch {
                        for (line in current.outbox) opened.io.send(line)
                    }
                    launch {
                        while (isActive) {
                            delay(MOTION_INTERVAL_MS)
                            flushMotion(current)
                        }
                    }
                    launch {
                        while (isActive) {
                            current.outbox.trySend("PING ${System.nanoTime()}")
                            delay(PING_INTERVAL_MS)
                        }
                    }
                    while (true) {
                        val line = opened.io.reader.readLine() ?: break
                        handleLine(line)
                    }
                    throw IOException("The PC disconnected.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation.get() == gen) _state.value = ConnectionState.Failed(friendlyMessage(e))
            } finally {
                runCatching { socket?.close() }
                if (generation.get() == gen) {
                    session?.close()
                    session = null
                }
            }
        }
    }

    /** Messages the PC sends on its own: ping replies, live state and artwork. */
    private fun handleLine(line: String) {
        when {
            line.startsWith("PONG ") -> line.substring(5).toLongOrNull()?.let { sent ->
                _pingMs.value = (System.nanoTime() - sent) / 1_000_000
            }

            line.startsWith("STATE ") -> fromBase64(line.substring(6))
                ?.let { PcState.parse(it, SystemClock.elapsedRealtime()) }
                ?.let { _pcState.value = it }

            line.startsWith("ART ") -> {
                // ART <id> <base64 jpeg>
                val parts = line.split(' ', limit = 3)
                if (parts.size == 3) {
                    val bytes = runCatching { Base64.decode(parts[2], Base64.NO_WRAP) }.getOrNull()
                    val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    if (bitmap != null) _artwork.value = Artwork(parts[1], bitmap)
                }
            }
        }
    }

    /** Invalidates the current session; returns the new generation number. */
    private fun closeSession(): Int {
        val gen = generation.incrementAndGet()
        session?.close()
        session = null
        return gen
    }

    /** Splits a reply and checks its first word, turning "DENIED …" into a readable error. */
    private fun expect(reply: String, word: String, minParts: Int): List<String> {
        val parts = reply.split(' ')
        if (parts.firstOrNull() == "DENIED") throw DeniedException(reply.substringAfter(' ', "The PC refused."))
        if (parts.firstOrNull() != word || parts.size < minParts) throw IOException("Unexpected reply from the PC.")
        return parts
    }

    // ---------- TLS with certificate pinning ----------

    /** Tries each known address, then (optionally) asks the network where the PC is. */
    private fun openTls(hosts: List<String>, port: Int, fingerprint: String, discover: Boolean): Opened {
        var lastError: Exception? = null
        val tried = mutableSetOf<String>()

        fun attempt(host: String): Opened? {
            if (!tried.add(host)) return null
            return try {
                val socket = tlsSocket(host, port, fingerprint)
                Opened(socket, Io(socket), host)
            } catch (e: SSLHandshakeException) {
                throw e // wrong PC or tampering: don't silently try elsewhere
            } catch (e: IOException) {
                lastError = e
                null
            }
        }

        for (host in hosts) attempt(host)?.let { return it }
        if (discover) Discovery.find(fingerprint)?.let { host -> attempt(host)?.let { return it } }
        throw lastError ?: IOException("Couldn't reach the PC.")
    }

    private fun tlsSocket(host: String, port: Int, fingerprint: String): SSLSocket {
        val context = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(PinnedTrustManager(fingerprint)), SecureRandom())
        }
        val raw = Socket()
        try {
            raw.tcpNoDelay = true
            raw.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            val ssl = context.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.enabledProtocols = ssl.supportedProtocols
                .filter { it == "TLSv1.3" || it == "TLSv1.2" }
                .toTypedArray()
            ssl.soTimeout = HANDSHAKE_TIMEOUT_MS
            ssl.startHandshake()
            return ssl
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw e
        }
    }

    /** Accepts only the exact certificate the PC showed in its QR code. */
    @SuppressLint("CustomX509TrustManager")
    private class PinnedTrustManager(fingerprintHex: String) : X509TrustManager {
        private val expected = hexToBytes(fingerprintHex)

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val certificate = chain?.firstOrNull() ?: throw CertificateException("The PC sent no certificate.")
            val actual = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            if (expected == null || !MessageDigest.isEqual(actual, expected)) {
                throw CertificateException("This isn't the PC you paired with.")
            }
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Not used.")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    // ---------- UDP motion ----------

    private fun flushMotion(s: Session) {
        val values = synchronized(motionLock) {
            val dx = pendingX.toInt()
            val dy = pendingY.toInt()
            val wheel = pendingScroll.toInt()
            pendingX -= dx
            pendingY -= dy
            pendingScroll -= wheel
            intArrayOf(dx, dy, wheel)
        }
        if (values[0] != 0 || values[1] != 0) sendDatagram(s, type = 1, dx = values[0], dy = values[1])
        if (values[2] != 0) sendDatagram(s, type = 2, dx = 0, dy = values[2])
    }

    /** "LT" | ver 2 | type | sessionId | seq | dx | dy | HMAC-SHA256(key, first 16 bytes)[0..16] */
    private fun sendDatagram(s: Session, type: Int, dx: Int, dy: Int) {
        val buffer = ByteBuffer.allocate(PACKET_SIZE).order(ByteOrder.BIG_ENDIAN)
        buffer.put('L'.code.toByte())
        buffer.put('T'.code.toByte())
        buffer.put(2.toByte())
        buffer.put(type.toByte())
        buffer.putInt(s.sessionId)
        buffer.putInt(s.sequence.incrementAndGet())
        buffer.putShort(dx.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        buffer.putShort(dy.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        val tag = s.mac.doFinal(buffer.array().copyOfRange(0, 16))
        buffer.put(tag, 0, 16)

        val packet = buffer.array()
        try {
            s.udp.send(DatagramPacket(packet, packet.size, s.address, UDP_PORT))
        } catch (_: IOException) {
            // A lost motion packet is harmless; the next one carries on.
        }
    }

    // ---------- Errors ----------

    private fun friendlyMessage(e: Exception): String = when (e) {
        is DeniedException -> e.message ?: "The PC refused the connection."
        is SSLHandshakeException ->
            "Security check failed: this isn't the PC you paired with, or LazyTap was reinstalled on it. Remove it here and pair again."
        is UnknownHostException, is NoRouteToHostException ->
            "Couldn't find your PC. Make sure it's on and on the same Wi-Fi."
        is SocketTimeoutException, is ConnectException ->
            "Your PC didn't answer. Is LazyTap Agent running (purple tray icon), and are both on the same Wi-Fi?"
        else -> e.message ?: "Connection failed."
    }
}
