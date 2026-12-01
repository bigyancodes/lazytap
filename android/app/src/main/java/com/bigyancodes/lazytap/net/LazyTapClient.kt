package com.bigyancodes.lazytap.net

import android.util.Base64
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
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val pcName: String, val host: String) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

/**
 * Talks to the LazyTap Agent on the PC (protocol: docs/protocol-v0.md).
 *
 * - TCP 47800: pairing + commands (reliable)
 * - UDP 47801: pointer motion + scroll (fast; a lost packet never delays the next one)
 */
class LazyTapClient {

    companion object {
        const val TCP_PORT = 47800
        const val UDP_PORT = 47801
        private const val PROTOCOL = "LT1"
        private const val CONNECT_TIMEOUT_MS = 4_000
        private const val HELLO_TIMEOUT_MS = 5_000
        private const val MOTION_INTERVAL_MS = 8L   // ~120 Hz
        private const val PING_INTERVAL_MS = 2_000L
        private const val PACKET_SIZE = 28
    }

    private class Session(
        val socket: Socket,
        val udp: DatagramSocket,
        val address: InetAddress,
        val token: ByteArray,
        val outbox: Channel<String>,
    ) {
        val sequence = AtomicInteger(0)

        fun close() {
            outbox.close()
            runCatching { socket.close() }
            runCatching { udp.close() }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generation = AtomicInteger(0)

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _pingMs = MutableStateFlow<Long?>(null)
    val pingMs: StateFlow<Long?> = _pingMs.asStateFlow()

    @Volatile
    private var session: Session? = null

    val isConnected: Boolean get() = session != null

    // Motion is accumulated here and flushed every MOTION_INTERVAL_MS.
    private val motionLock = Any()
    private var pendingX = 0f
    private var pendingY = 0f
    private var pendingScroll = 0f

    // ---------- Public API ----------

    fun connect(host: String, pin: String, deviceName: String) {
        val gen = closeSession()
        _state.value = ConnectionState.Connecting
        _pingMs.value = null
        synchronized(motionLock) { pendingX = 0f; pendingY = 0f; pendingScroll = 0f }

        scope.launch {
            var socket: Socket? = null
            try {
                socket = Socket().apply {
                    tcpNoDelay = true
                    connect(InetSocketAddress(host, TCP_PORT), CONNECT_TIMEOUT_MS)
                    soTimeout = HELLO_TIMEOUT_MS
                }
                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                val writer = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)

                writer.write("HELLO $PROTOCOL $pin ${encode(deviceName)}\n")
                writer.flush()

                val reply = reader.readLine() ?: throw IOException("The PC closed the connection.")
                val parts = reply.split(' ')
                if (parts.firstOrNull() != "WELCOME") {
                    throw IOException(reply.substringAfter(' ', "Pairing was refused."))
                }
                val token = parts.getOrNull(1)?.let(::hexToBytes)
                if (token == null || token.size != 16) throw IOException("The PC sent an invalid reply.")
                socket.soTimeout = 0

                val current = Session(socket, DatagramSocket(), socket.inetAddress, token, Channel(Channel.UNLIMITED))
                if (generation.get() != gen) { current.close(); return@launch }
                session = current
                _state.value = ConnectionState.Connected(
                    pcName = parts.getOrNull(2)?.let(::decode) ?: host,
                    host = host,
                )

                coroutineScope {
                    // Writer: sends queued commands in order.
                    launch {
                        for (line in current.outbox) {
                            writer.write(line)
                            writer.write("\n")
                            writer.flush()
                        }
                    }
                    // Motion: batches finger movement into UDP packets.
                    launch {
                        while (isActive) {
                            delay(MOTION_INTERVAL_MS)
                            flushMotion(current)
                        }
                    }
                    // Ping: measures round-trip time.
                    launch {
                        while (isActive) {
                            current.outbox.trySend("PING ${System.nanoTime()}")
                            delay(PING_INTERVAL_MS)
                        }
                    }
                    // Reader: blocks until the PC closes the connection.
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.startsWith("PONG ")) {
                            line.substring(5).toLongOrNull()?.let { sent ->
                                _pingMs.value = (System.nanoTime() - sent) / 1_000_000
                            }
                        }
                    }
                    throw IOException("The PC disconnected.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation.get() == gen) {
                    _state.value = ConnectionState.Failed(friendlyMessage(e))
                }
            } finally {
                runCatching { socket?.close() }
                if (generation.get() == gen) {
                    session?.close()
                    session = null
                }
            }
        }
    }

    fun disconnect() {
        closeSession()
        _state.value = ConnectionState.Disconnected
        _pingMs.value = null
    }

    /** Relative pointer movement in PC pixels (fractions are kept for the next packet). */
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

    /** Sends a protocol command such as "CLICK L" or "MEDIA PLAYPAUSE". */
    fun command(line: String) {
        session?.outbox?.trySend(line)
    }

    fun typeText(text: String) {
        if (text.isNotEmpty()) command("TEXT ${encode(text)}")
    }

    // ---------- Internals ----------

    /** Invalidates the current session; returns the new generation number. */
    private fun closeSession(): Int {
        val gen = generation.incrementAndGet()
        session?.close()
        session = null
        return gen
    }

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

    private fun sendDatagram(s: Session, type: Int, dx: Int, dy: Int) {
        val packet = ByteBuffer.allocate(PACKET_SIZE).order(ByteOrder.BIG_ENDIAN).apply {
            put('L'.code.toByte())
            put('T'.code.toByte())
            put(1)                       // version
            put(type.toByte())
            put(s.token)
            putInt(s.sequence.incrementAndGet())
            putShort(dx.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            putShort(dy.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
        }.array()
        try {
            s.udp.send(DatagramPacket(packet, packet.size, s.address, UDP_PORT))
        } catch (_: IOException) {
            // A dropped motion packet is harmless; the next one carries on.
        }
    }

    private fun friendlyMessage(e: Exception): String = when (e) {
        is UnknownHostException -> "Couldn't find that address. Check the IP shown on your PC."
        is SocketTimeoutException -> "No answer from the PC. Is LazyTap Agent running, and are both on the same Wi-Fi?"
        is java.net.ConnectException -> "The PC refused the connection. Is LazyTap Agent running? Allow it through Windows Firewall."
        else -> e.message ?: "Connection failed."
    }

    private fun encode(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun decode(value: String): String? = runCatching {
        String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }
}
