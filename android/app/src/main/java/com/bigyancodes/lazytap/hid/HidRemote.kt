package com.bigyancodes.lazytap.hid

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.bigyancodes.lazytap.net.Artwork
import com.bigyancodes.lazytap.net.PcState
import com.bigyancodes.lazytap.net.Remote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

sealed interface HidState {
    data object Off : HidState
    data object Starting : HidState
    /** Registered and waiting for a computer to connect (pair it from the computer's Bluetooth settings). */
    data object WaitingForComputer : HidState
    data class Connecting(val name: String) : HidState
    data class Connected(val name: String) : HidState
    data class Failed(val message: String) : HidState
}

/** A computer this phone is Bluetooth-paired with. */
data class BondedComputer(val name: String, val address: String)

/**
 * Zero-install mode: the phone shows up as a normal Bluetooth keyboard + mouse + media remote,
 * so it works on any computer (or TV, tablet…) with no LazyTap app installed.
 * Uses Android's Bluetooth HID Device profile (Android 9+).
 */
@SuppressLint("MissingPermission") // every entry point checks hasPermissions() first
class HidRemote(context: Context) : Remote {

    private val appContext = context.applicationContext
    private val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter
    private val prefs = appContext.getSharedPreferences("lazytap_hid", Context.MODE_PRIVATE)

    /** All Bluetooth calls and reports go through one thread, so they stay in order. */
    private val worker = Executors.newSingleThreadExecutor()

    private val _state = MutableStateFlow<HidState>(HidState.Off)
    val state: StateFlow<HidState> = _state.asStateFlow()

    // Not available in this mode.
    override val pingMs: StateFlow<Long?> = MutableStateFlow<Long?>(null).asStateFlow()
    override val pcState: StateFlow<PcState?> = MutableStateFlow<PcState?>(null).asStateFlow()
    override val artwork: StateFlow<Artwork?> = MutableStateFlow<Artwork?>(null).asStateFlow()
    override val isBasic: Boolean = true

    @Volatile private var hid: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    @Volatile private var pendingTarget: BluetoothDevice? = null

    private var buttons = 0
    private var remainderX = 0f
    private var remainderY = 0f
    private var remainderWheel = 0f

    override val isConnected: Boolean get() = host != null && _state.value is HidState.Connected

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && adapter != null

    val isBluetoothOn: Boolean get() = adapter?.isEnabled == true

    /** Permissions to ask for before [start] (Android 12+). */
    val requiredPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            emptyArray()
        }

    fun hasPermissions(): Boolean = requiredPermissions.all {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Computers already paired with this phone, the last one used first. */
    fun bondedComputers(): List<BondedComputer> {
        if (!hasPermissions()) return emptyList()
        val last = prefs.getString(KEY_LAST, null)
        return try {
            adapter?.bondedDevices.orEmpty()
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER }
                .map { BondedComputer(it.name ?: it.address, it.address) }
                .sortedBy { if (it.address == last) 0 else 1 }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /**
     * Turns on keyboard/mouse mode. If [address] is given (or a computer was used before),
     * connects to it; otherwise waits for a computer to pair and connect.
     */
    fun start(address: String? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return fail("This needs Android 9 or newer.")
        val adapter = adapter ?: return fail("This phone has no Bluetooth.")
        if (!hasPermissions()) return fail("Allow the Nearby devices permission to use Bluetooth mode.")
        if (!adapter.isEnabled) return fail("Turn on Bluetooth first.")

        pendingTarget = runCatching {
            (address ?: prefs.getString(KEY_LAST, null))?.let { adapter.getRemoteDevice(it) }
        }.getOrNull()

        val proxy = hid
        if (proxy != null) {
            // Already registered: just connect.
            pendingTarget?.let { connectTo(proxy, it) } ?: run { _state.value = HidState.WaitingForComputer }
            return
        }

        _state.value = HidState.Starting
        val ok = adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE)
        if (!ok) fail("This phone doesn't support Bluetooth keyboard mode.")
    }

    /** Turns keyboard/mouse mode off and frees Bluetooth for other apps. */
    fun stop() {
        val proxy = hid
        hid = null
        host = null
        pendingTarget = null
        _state.value = HidState.Off
        if (proxy == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        worker.execute {
            runCatching {
                proxy.connectedDevices.forEach { proxy.disconnect(it) }
                proxy.unregisterApp()
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
            }
        }
    }

    override fun disconnect() = stop()

    // ---------- Bluetooth plumbing ----------

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
            val device = proxy as BluetoothHidDevice
            hid = device
            register(device)
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null
            host = null
            _state.value = HidState.Off
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun register(proxy: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "LazyTap",
            "LazyTap keyboard, mouse and media remote",
            "LazyTap",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HidDescriptor.REPORT_MAP,
        )
        val ok = runCatching { proxy.registerApp(sdp, null, null, worker, callback) }.getOrDefault(false)
        if (!ok) fail("Couldn't start keyboard mode. Close other Bluetooth keyboard/mouse apps and try again.")
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun connectTo(proxy: BluetoothHidDevice, device: BluetoothDevice) {
        _state.value = HidState.Connecting(device.name ?: "computer")
        worker.execute {
            if (!runCatching { proxy.connect(device) }.getOrDefault(false)) {
                _state.value = HidState.WaitingForComputer
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (!registered) {
                if (_state.value !is HidState.Off && _state.value !is HidState.Failed) _state.value = HidState.Off
                return
            }
            val proxy = hid ?: return
            val target = pluggedDevice ?: pendingTarget
            if (target != null) connectTo(proxy, target) else _state.value = HidState.WaitingForComputer
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    host = device
                    buttons = 0
                    prefs.edit().putString(KEY_LAST, device.address).apply()
                    _state.value = HidState.Connected(device.name ?: "computer")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host == null || host == device) {
                        host = null
                        if (hid != null) _state.value = HidState.WaitingForComputer
                    }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            hid?.replyReport(device, type, id, HidDescriptor.emptyReport(id.toInt()))
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    private fun fail(message: String) {
        _state.value = HidState.Failed(message)
    }

    // ---------- Sending reports ----------

    private fun send(id: Int, data: ByteArray) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val proxy = hid ?: return
        val device = host ?: return
        runCatching { proxy.sendReport(device, id, data) }
    }

    private fun mouseReport(dx: Int, dy: Int, wheel: Int) =
        send(HidDescriptor.ID_MOUSE, byteArrayOf(buttons.toByte(), dx.toByte(), dy.toByte(), wheel.toByte()))

    private fun keyReport(modifiers: Int, usage: Int) =
        send(HidDescriptor.ID_KEYBOARD, byteArrayOf(modifiers.toByte(), 0, usage.toByte(), 0, 0, 0, 0, 0))

    private fun tap(stroke: HidKeys.Stroke) {
        keyReport(stroke.modifiers, stroke.usage)
        keyReport(0, 0)
    }

    private fun media(usage: Int) = worker.execute {
        send(HidDescriptor.ID_CONSUMER, byteArrayOf((usage and 0xFF).toByte(), (usage shr 8).toByte()))
        send(HidDescriptor.ID_CONSUMER, byteArrayOf(0, 0))
    }

    private fun key(stroke: HidKeys.Stroke?) {
        if (stroke != null) worker.execute { tap(stroke) }
    }

    // ---------- Remote ----------

    override fun move(dx: Float, dy: Float) {
        if (!isConnected) return
        worker.execute {
            remainderX += dx
            remainderY += dy
            var x = remainderX.toInt()
            var y = remainderY.toInt()
            remainderX -= x
            remainderY -= y
            // Each report can move at most 127 units, so split big moves.
            while (x != 0 || y != 0) {
                val stepX = x.coerceIn(-127, 127)
                val stepY = y.coerceIn(-127, 127)
                mouseReport(stepX, stepY, 0)
                x -= stepX
                y -= stepY
            }
        }
    }

    override fun scroll(amount: Float) {
        if (!isConnected) return
        worker.execute {
            remainderWheel += amount / WHEEL_UNITS_PER_NOTCH
            val notches = remainderWheel.toInt()
            remainderWheel -= notches
            if (notches != 0) mouseReport(0, 0, notches.coerceIn(-127, 127))
        }
    }

    override fun typeText(text: String) {
        if (!isConnected) return
        worker.execute {
            for (c in text) {
                val stroke = HidKeys.forChar(c) ?: continue // emoji / non-English letters can't be typed as keys
                tap(stroke)
                Thread.sleep(TYPING_DELAY_MS)
            }
        }
    }

    /** Translates the same commands the full app uses into keyboard/mouse/media reports. */
    override fun command(line: String) {
        if (!isConnected) return
        val name = line.substringBefore(' ')
        val arg = line.substringAfter(' ', "")
        when (name) {
            "CLICK" -> worker.execute {
                val bit = buttonBit(arg)
                buttons = buttons or bit
                mouseReport(0, 0, 0)
                buttons = buttons and bit.inv()
                mouseReport(0, 0, 0)
            }
            "DOWN" -> worker.execute {
                buttons = buttons or buttonBit(arg)
                mouseReport(0, 0, 0)
            }
            "UP" -> worker.execute {
                buttons = buttons and buttonBit(arg).inv()
                mouseReport(0, 0, 0)
            }
            "KEY" -> key(HidKeys.named(arg))
            "COMBO" -> key(HidKeys.combo(arg))
            "VOL" -> when (arg) {
                "UP" -> media(MediaUsage.VOLUME_UP)
                "DOWN" -> media(MediaUsage.VOLUME_DOWN)
                "MUTE" -> media(MediaUsage.MUTE)
            }
            "MEDIA" -> when (arg) {
                "PLAYPAUSE" -> media(MediaUsage.PLAY_PAUSE)
                "NEXT" -> media(MediaUsage.NEXT)
                "PREV" -> media(MediaUsage.PREVIOUS)
                "STOP" -> media(MediaUsage.STOP)
            }
            "SEEKBY" -> key(HidKeys.named(if (arg.startsWith("-")) "LEFT" else "RIGHT"))
            "BRIGHTKEY" -> media(if (arg == "UP") MediaUsage.BRIGHTNESS_UP else MediaUsage.BRIGHTNESS_DOWN)
            "POWER" -> if (arg == "LOCK") key(HidKeys.combo("WIN+L"))
            // Everything else (exact volume, sleep, shutdown, now playing…) needs the PC app.
        }
    }

    private fun buttonBit(button: String) = when (button.trim()) {
        "R" -> 0x02
        "M" -> 0x04
        else -> 0x01
    }

    private companion object {
        const val KEY_LAST = "last_computer"
        const val WHEEL_UNITS_PER_NOTCH = 120f
        const val TYPING_DELAY_MS = 12L
    }
}
