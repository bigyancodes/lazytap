package com.bigyancodes.lazytap.net

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.ContextCompat
import com.bigyancodes.lazytap.data.PairedPc
import com.bigyancodes.lazytap.data.PairingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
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
import java.util.Timer
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.schedule

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val label: String) : ConnectionState
    /** [via] is "Wi-Fi" or "Bluetooth". */
    data class Connected(val pcName: String, val host: String, val via: String) : ConnectionState
    /** The connection dropped; trying again by itself ([attempt] counts from 1). */
    data class Reconnecting(val pcName: String, val via: String, val attempt: Int) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

/**
 * Talks to the LazyTap Agent on the PC (protocol: docs/protocol-v2.md).
 *
 * - Wi-Fi: TLS on TCP 47800 with the PC's certificate pinned at pairing; signed UDP 47801 for the
 *   pointer; UDP 47802 to find the PC if its IP changed.
 * - Bluetooth (fallback when Wi-Fi fails): RFCOMM to a PC already paired in Bluetooth settings.
 *   The Bluetooth link itself is encrypted; pointer movement goes over the same stream.
 */
class LazyTapClient(private val appContext: Context) : Remote {

    companion object {
        /** Must match BluetoothServer.ServiceUuid in the Windows agent. */
        val BLUETOOTH_SERVICE_UUID: UUID = UUID.fromString("6c4df600-1a2b-4c3d-8e9f-4c617a795461")

        private const val PROTOCOL = "LT2"
        private const val CONNECT_TIMEOUT_MS = 2_500
        private const val HANDSHAKE_TIMEOUT_MS = 6_000
        private const val WELCOME_TIMEOUT_MS = 10_000L
        private const val BLUETOOTH_HELLO_TIMEOUT_MS = 5_000L
        private const val MOTION_INTERVAL_MS = 8L    // ~120 Hz over Wi-Fi
        private const val BT_MOTION_INTERVAL_MS = 16L // ~60 Hz over Bluetooth
        private const val PING_INTERVAL_MS = 2_000L
        /** Pings in a row with no answer before we call the link dead (~8 s of the phone being awake). */
        private const val MAX_UNANSWERED_PINGS = 4
        private const val DATA_SILENCE_MS = 6_000L
        private const val UDP_PORT = 47801
        private const val PACKET_SIZE = 32
        private const val VIA_WIFI = "Wi-Fi"
        private const val VIA_BLUETOOTH = "Bluetooth"

        /** Waits between reconnect attempts; the last one repeats until [MAX_RECONNECT_ATTEMPTS]. */
        private val RECONNECT_DELAYS_MS = longArrayOf(500, 1_000, 2_000, 3_000, 5_000)
        private const val MAX_RECONNECT_ATTEMPTS = 30 // ~2 minutes in total
    }

    /** Line-based text over any byte stream (TLS socket or Bluetooth socket). */
    /** Remembers when the last bytes arrived, even in the middle of a long line (a screen picture). */
    private class ActivityInputStream(inner: InputStream) : FilterInputStream(inner) {
        @Volatile
        var lastReadAt: Long = SystemClock.elapsedRealtime()
            private set

        override fun read(): Int = super.read().also { if (it >= 0) lastReadAt = SystemClock.elapsedRealtime() }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) lastReadAt = SystemClock.elapsedRealtime() }
    }

    private class Io(input: InputStream, output: OutputStream, private val closer: () -> Unit) {
        private val activity = ActivityInputStream(input)
        val reader: BufferedReader = activity.bufferedReader(Charsets.UTF_8)

        /** SystemClock.elapsedRealtime() of the last data received. */
        val lastReadAt: Long get() = activity.lastReadAt
        private val writer: BufferedWriter = output.bufferedWriter(Charsets.UTF_8)

        fun send(line: String) {
            writer.write(line)
            writer.write("\n")
            writer.flush()
        }

        fun readReply(): String = reader.readLine() ?: throw IOException("The PC closed the connection.")

        fun close() {
            runCatching { closer() }
        }
    }

    private class Opened(
        val io: Io,
        val host: String,
        val via: String,
        /** Where to send UDP motion; null over Bluetooth. */
        val udpAddress: InetAddress?,
        val tls: SSLSocket?,
    ) {
        /** Closes the connection if [block] fails, so a refused login doesn't leak it. */
        inline fun <T> closeOnError(block: () -> T): T = try {
            block()
        } catch (e: Exception) {
            io.close()
            throw e
        }
    }

    private class Session(
        val io: Io,
        val udp: DatagramSocket?,
        val address: InetAddress?,
        val sessionId: Int,
        key: ByteArray,
        val outbox: Channel<String>,
    ) {
        val sequence = AtomicInteger(0)
        val mac: Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }

        fun close() {
            outbox.close()
            io.close()
            runCatching { udp?.close() }
        }
    }

    /** The PC says no (wrong code, removed phone, …): show its reason as-is. */
    private class DeniedException(message: String) : IOException(message)

    /** How one connection attempt ended: [pcName] is set if it got connected before ending. */
    private class Ended(val pcName: String?, val via: String?, val error: Exception)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generation = AtomicInteger(0)

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _pingMs = MutableStateFlow<Long?>(null)
    override val pingMs: StateFlow<Long?> = _pingMs.asStateFlow()

    private val _pcState = MutableStateFlow<PcState?>(null)
    override val pcState: StateFlow<PcState?> = _pcState.asStateFlow()

    private val _artwork = MutableStateFlow<Artwork?>(null)
    override val artwork: StateFlow<Artwork?> = _artwork.asStateFlow()

    private val _mixer = MutableStateFlow<List<AppVolume>?>(null)
    override val mixer: StateFlow<List<AppVolume>?> = _mixer.asStateFlow()

    private val _screenFrame = MutableStateFlow<ScreenFrame?>(null)
    override val screenFrame: StateFlow<ScreenFrame?> = _screenFrame.asStateFlow()

    private val _screenCursor = MutableStateFlow<ScreenCursor?>(null)
    override val screenCursor: StateFlow<ScreenCursor?> = _screenCursor.asStateFlow()

    private val _screenDenied = MutableStateFlow(false)
    override val screenDenied: StateFlow<Boolean> = _screenDenied.asStateFlow()

    private val _pcClipboard = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val pcClipboard: SharedFlow<String> = _pcClipboard.asSharedFlow()

    @Volatile
    private var session: Session? = null

    override val isConnected: Boolean get() = session != null
    override val isBasic: Boolean = false

    private val motionLock = Any()
    private var pendingX = 0f
    private var pendingY = 0f
    private var pendingScroll = 0f

    // ---------- Public API ----------

    /** First-time pairing using the PC's QR code (Wi-Fi). Saves the PC, then stays connected. */
    fun pair(link: PairingLink, phoneName: String, store: PairingStore) {
        var saved: PairedPc? = null
        start(
            label = "Pairing with ${link.pcName}…",
            open = {
                val opened = openTls(link.hosts, link.port, link.fingerprint, discover = false)
                opened.closeOnError {
                    opened.io.send("PAIR $PROTOCOL ${link.code} ${base64(phoneName)}")
                    val parts = expect(opened.io.readReply(), "PAIRED", minParts = 3)
                    val pc = PairedPc(
                        fingerprint = link.fingerprint,
                        name = link.pcName,
                        hosts = (listOf(opened.host) + link.hosts).distinct(),
                        port = link.port,
                        deviceId = parts[1],
                        deviceKey = parts[2],
                    )
                    store.save(pc)
                    saved = pc
                }
                opened
            },
            // The pairing code only works once, so reconnect with the saved login instead.
            reopen = { openPaired(saved ?: throw IOException("Not paired."), store) },
        )
    }

    /** Connects to a paired PC: Wi-Fi first (finding it if its IP changed), then Bluetooth. */
    fun connect(pc: PairedPc, store: PairingStore) {
        start(
            label = "Connecting to ${pc.name}…",
            open = { openPaired(pc, store) },
            reopen = { openPaired(pc, store) },
        )
    }

    private fun openPaired(pc: PairedPc, store: PairingStore): Opened {
        val opened = try {
            openTls(pc.hosts, pc.port, pc.fingerprint, discover = true)
        } catch (e: SSLHandshakeException) {
            throw e // a different PC answered: never fall back silently
        } catch (e: IOException) {
            val current = _state.value
            if (current is ConnectionState.Connecting) {
                _state.value = ConnectionState.Connecting("No Wi-Fi answer. Trying Bluetooth…")
            }
            openBluetooth(pc, store) ?: throw e
        }
        if (opened.via == VIA_WIFI && opened.host != pc.hosts.firstOrNull()) {
            store.rememberHost(pc.fingerprint, opened.host)
        }
        opened.closeOnError { opened.io.send("AUTH $PROTOCOL ${pc.deviceId} ${pc.deviceKey}") }
        return opened
    }

    override fun disconnect() {
        closeSession()
        _state.value = ConnectionState.Disconnected
        clearLiveState()
    }

    override fun move(dx: Float, dy: Float) {
        if (session == null) return
        synchronized(motionLock) {
            pendingX += dx
            pendingY += dy
        }
    }

    override fun scroll(amount: Float) {
        if (session == null) return
        synchronized(motionLock) { pendingScroll += amount }
    }

    override fun command(line: String) {
        session?.outbox?.trySend(line)
    }

    override fun typeText(text: String) {
        if (text.isNotEmpty()) command("TEXT ${base64(text)}")
    }

    // ---------- Session lifecycle ----------

    /**
     * Opens a connection with [open]. If an established connection drops (Wi-Fi blip, PC asleep for a
     * moment…), keeps trying again with [reopen] for about two minutes before giving up.
     */
    private fun start(label: String, open: suspend () -> Opened, reopen: suspend () -> Opened) {
        val gen = closeSession()
        _state.value = ConnectionState.Connecting(label)
        clearLiveState()

        scope.launch {
            var lastName: String? = null
            var lastVia = VIA_WIFI
            var attempt = 0
            var opener = open
            while (true) {
                val ended = runSession(gen, opener)
                if (generation.get() != gen) return@launch // disconnected or replaced on purpose

                if (ended.pcName != null) {
                    lastName = ended.pcName
                    lastVia = ended.via ?: lastVia
                    attempt = 0
                }
                val name = lastName
                val giveUp = name == null || // never got connected: report the first error
                    ended.error is DeniedException || // phone removed on the PC
                    ended.error is SSLHandshakeException || // a different PC answered
                    attempt >= MAX_RECONNECT_ATTEMPTS
                if (giveUp) {
                    _state.value = ConnectionState.Failed(
                        if (name != null && attempt >= MAX_RECONNECT_ATTEMPTS) {
                            "Lost the connection to $name. Check that the PC is on and LazyTap Agent is running, then tap Connect."
                        } else {
                            friendlyMessage(ended.error)
                        },
                    )
                    return@launch
                }

                attempt++
                _state.value = ConnectionState.Reconnecting(name!!, lastVia, attempt)
                clearLiveState()
                delay(RECONNECT_DELAYS_MS[minOf(attempt - 1, RECONNECT_DELAYS_MS.size - 1)])
                if (generation.get() != gen) return@launch
                opener = reopen
            }
        }
    }

    /** FRAME <id> <monitor> <monitorCount> <width> <height> <base64 jpeg> */
    private fun handleFrame(line: String) {
        val parts = line.split(' ', limit = 7)
        if (parts.size < 7) return
        val id = parts[1].toLongOrNull() ?: return
        val bytes = runCatching { Base64.decode(parts[6], Base64.NO_WRAP) }.getOrNull() ?: return
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        // Acknowledge after decoding, so a slow phone gets fewer frames instead of a growing delay.
        session?.outbox?.trySend("VIEWACK $id")
        if (bitmap == null) return
        _screenDenied.value = false
        _screenFrame.value = ScreenFrame(
            id = id,
            monitor = parts[2].toIntOrNull() ?: 0,
            monitorCount = parts[3].toIntOrNull() ?: 1,
            bitmap = bitmap,
            bytes = bytes.size,
        )
    }

    private fun clearLiveState() {
        _pingMs.value = null
        _pcState.value = null
        _artwork.value = null
        _mixer.value = null
        _screenFrame.value = null
        _screenCursor.value = null
        _screenDenied.value = false
        synchronized(motionLock) { pendingX = 0f; pendingY = 0f; pendingScroll = 0f }
    }

    /** One connection: open, log in, then run until it drops. Never throws (except cancellation). */
    private suspend fun runSession(gen: Int, open: suspend () -> Opened): Ended {
        var opened: Opened? = null
        var connectedName: String? = null
        try {
            val op = open()
            opened = op
            val io = op.io

            return coroutineScope {
                // If the PC never answers, close the connection so the read below fails.
                val watchdog = launch {
                    delay(WELCOME_TIMEOUT_MS)
                    io.close()
                }

                // WELCOME <sessionId hex> <key hex> <base64 pcName>
                val welcome = expect(io.readReply(), "WELCOME", minParts = 3)
                watchdog.cancel()
                val sessionId = welcome[1].toLongOrNull(16)?.toInt() ?: throw IOException("Invalid reply from the PC.")
                val key = hexToBytes(welcome[2])?.takeIf { it.size == 32 } ?: throw IOException("Invalid reply from the PC.")
                val pcName = welcome.getOrNull(3)?.let(::fromBase64) ?: op.host
                op.tls?.soTimeout = 0

                val current = Session(
                    io = io,
                    udp = op.udpAddress?.let { DatagramSocket() },
                    address = op.udpAddress,
                    sessionId = sessionId,
                    key = key,
                    outbox = Channel(Channel.UNLIMITED),
                )
                if (generation.get() != gen) {
                    current.close()
                    throw CancellationException("Replaced by a newer connection.")
                }
                session = current
                connectedName = pcName
                _state.value = ConnectionState.Connected(pcName, op.host, op.via)
                current.outbox.trySend("SUBSCRIBE") // live now-playing, volume and brightness

                // Counts pings sent since the PC last said anything. Counting pings (not clock time)
                // means a phone that dozes with the screen off isn't mistaken for a dead link.
                val unanswered = AtomicInteger(0)
                val writer = launch {
                    try {
                        for (line in current.outbox) io.send(line)
                    } catch (_: IOException) {
                        io.close() // ends the read loop below
                    }
                }
                // The PC answers every ping, so several unanswered ones mean the link is gone
                // (Wi-Fi dropped, PC asleep). Close it, so we notice in seconds instead of minutes.
                val liveness = launch {
                    while (isActive) {
                        delay(1_000)
                        // Dead = pings unanswered AND nothing at all arriving (a big screen picture
                        // still on its way over Bluetooth keeps the link alive).
                        if (unanswered.get() > MAX_UNANSWERED_PINGS &&
                            SystemClock.elapsedRealtime() - io.lastReadAt > DATA_SILENCE_MS
                        ) {
                            io.close()
                            break
                        }
                    }
                }
                val motion = launch {
                    val interval = if (current.udp != null) MOTION_INTERVAL_MS else BT_MOTION_INTERVAL_MS
                    while (isActive) {
                        delay(interval)
                        flushMotion(current)
                    }
                }
                val pinger = launch {
                    while (isActive) {
                        current.outbox.trySend("PING ${System.nanoTime()}")
                        unanswered.incrementAndGet()
                        delay(PING_INTERVAL_MS)
                    }
                }
                val error: Exception = try {
                    while (true) {
                        val line = io.reader.readLine() ?: break
                        unanswered.set(0)
                        handleLine(line)
                    }
                    IOException("The PC disconnected.")
                } catch (e: IOException) {
                    e
                }
                writer.cancel()
                liveness.cancel()
                motion.cancel()
                pinger.cancel()
                Ended(pcName, op.via, error)
            }
        } catch (e: CancellationException) {
            if (generation.get() != gen) return Ended(connectedName, opened?.via, IOException("Closed."))
            throw e
        } catch (e: Exception) {
            return Ended(connectedName, opened?.via, e)
        } finally {
            opened?.io?.close()
            if (generation.get() == gen) {
                session?.close()
                session = null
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

            line.startsWith("FRAME ") -> handleFrame(line)

            line.startsWith("CURSOR ") -> {
                val parts = line.split(' ')
                val x = parts.getOrNull(1)?.toFloatOrNull()
                val y = parts.getOrNull(2)?.toFloatOrNull()
                _screenCursor.value = if (x != null && y != null && x >= 0f && y >= 0f) ScreenCursor(x, y) else null
            }

            line == "VIEWDENIED" -> _screenDenied.value = true

            line.startsWith("MIXER ") -> fromBase64(line.substring(6))
                ?.let(AppVolume::parseList)
                ?.let { _mixer.value = it }

            line.startsWith("CLIP ") -> {
                val text = if (line.length > 5) fromBase64(line.substring(5)) else ""
                if (text != null) _pcClipboard.tryEmit(text)
            }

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

    // ---------- Wi-Fi: TLS with certificate pinning ----------

    /** Tries each known address, then (optionally) asks the network where the PC is. */
    private fun openTls(hosts: List<String>, port: Int, fingerprint: String, discover: Boolean): Opened {
        var lastError: Exception? = null
        val tried = mutableSetOf<String>()

        fun attempt(host: String): Opened? {
            if (!tried.add(host)) return null
            return try {
                val socket = tlsSocket(host, port, fingerprint)
                Opened(Io(socket.inputStream, socket.outputStream) { socket.close() }, host, VIA_WIFI, socket.inetAddress, socket)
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

    // ---------- Bluetooth (RFCOMM) ----------

    /**
     * Tries paired computers (the one that worked last time first) until one answers as this PC.
     * Returns null if Bluetooth is off, not allowed, or no paired computer is running LazyTap.
     */
    @SuppressLint("MissingPermission")
    private fun openBluetooth(pc: PairedPc, store: PairingStore): Opened? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) return null

        val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        if (!adapter.isEnabled) return null

        val candidates = try {
            adapter.bondedDevices.orEmpty()
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER }
                .sortedBy { if (it.address == pc.bluetoothAddress) 0 else 1 }
        } catch (_: SecurityException) {
            return null
        }

        for (device in candidates) {
            val socket = try {
                device.createRfcommSocketToServiceRecord(BLUETOOTH_SERVICE_UUID).apply { connect() }
            } catch (_: IOException) {
                continue // not running LazyTap, or out of range
            } catch (_: SecurityException) {
                return null
            }

            val io = Io(socket.inputStream, socket.outputStream) { socket.close() }
            // The PC introduces itself first: "LTPC <fingerprint> <base64 name>"
            val timer = Timer()
            timer.schedule(BLUETOOTH_HELLO_TIMEOUT_MS) { io.close() }
            val intro = try {
                io.readReply()
            } catch (_: IOException) {
                null
            } finally {
                timer.cancel()
            }

            val parts = intro?.split(' ').orEmpty()
            if (parts.size >= 2 && parts[0] == "LTPC" && parts[1].equals(pc.fingerprint, ignoreCase = true)) {
                if (device.address != pc.bluetoothAddress) store.rememberBluetooth(pc.fingerprint, device.address)
                val name = parts.getOrNull(2)?.let(::fromBase64) ?: pc.name
                return Opened(io, name, VIA_BLUETOOTH, udpAddress = null, tls = null)
            }
            io.close()
        }
        return null
    }

    // ---------- Pointer motion ----------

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
        val (dx, dy, wheel) = values
        if (s.udp != null) {
            if (dx != 0 || dy != 0) sendDatagram(s, type = 1, dx = dx, dy = dy)
            if (wheel != 0) sendDatagram(s, type = 2, dx = 0, dy = wheel)
        } else {
            // Bluetooth: no UDP, so movement rides along with the commands.
            if (dx != 0 || dy != 0) s.outbox.trySend("MOVE $dx $dy")
            if (wheel != 0) s.outbox.trySend("SCROLL $wheel")
        }
    }

    /** "LT" | ver 2 | type | sessionId | seq | dx | dy | HMAC-SHA256(key, first 16 bytes)[0..16] */
    private fun sendDatagram(s: Session, type: Int, dx: Int, dy: Int) {
        val udp = s.udp ?: return
        val address = s.address ?: return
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
            udp.send(DatagramPacket(packet, packet.size, address, UDP_PORT))
        } catch (_: IOException) {
            // A lost motion packet is harmless; the next one carries on.
        }
    }

    // ---------- Errors ----------

    private fun friendlyMessage(e: Exception): String = when (e) {
        is DeniedException -> e.message ?: "The PC refused the connection."
        is SSLHandshakeException ->
            "Security check failed: this isn't the PC you paired with, or LazyTap was reinstalled on it. Forget it here and pair again."
        is UnknownHostException, is NoRouteToHostException, is SocketTimeoutException, is ConnectException ->
            "Your PC didn't answer over Wi-Fi or Bluetooth. Is LazyTap Agent running (purple tray icon)? " +
                "Same Wi-Fi? For Bluetooth, pair the phone in Windows Bluetooth settings first."
        else -> e.message ?: "Connection failed."
    }
}
