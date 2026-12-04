package com.bigyancodes.lazytap.net

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

internal val NoMixer: StateFlow<List<AppVolume>?> = MutableStateFlow<List<AppVolume>?>(null).asStateFlow()
internal val NoClipboard: SharedFlow<String> = MutableSharedFlow<String>().asSharedFlow()
internal val NoScreenFrame: StateFlow<ScreenFrame?> = MutableStateFlow<ScreenFrame?>(null).asStateFlow()
internal val NoScreenCursor: StateFlow<ScreenCursor?> = MutableStateFlow<ScreenCursor?>(null).asStateFlow()
internal val NoScreenDenied: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

/**
 * Anything the remote screens can drive: the full LazyTap Agent connection (Wi-Fi or Bluetooth)
 * or the zero-install Bluetooth keyboard/mouse mode.
 */
interface Remote {
    /** Round-trip time to the PC, if measurable. */
    val pingMs: StateFlow<Long?>

    /** Now playing / volume / brightness, if the other side reports it. */
    val pcState: StateFlow<PcState?>
    val artwork: StateFlow<Artwork?>

    val isConnected: Boolean

    /** The PC's per-app volumes, refreshed by sending "MIXER". Null if unknown / not available. */
    val mixer: StateFlow<List<AppVolume>?> get() = NoMixer

    /** The latest picture of the PC's screen, while "VIEW START" is on. */
    val screenFrame: StateFlow<ScreenFrame?> get() = NoScreenFrame

    /** The PC's pointer on the viewed monitor, or null when it's on another monitor. */
    val screenCursor: StateFlow<ScreenCursor?> get() = NoScreenCursor

    /** The PC has screen viewing switched off. */
    val screenDenied: StateFlow<Boolean> get() = NoScreenDenied

    /** Text from the PC's clipboard, each time it answers "GETCLIP". */
    val pcClipboard: SharedFlow<String> get() = NoClipboard

    /** True in zero-install Bluetooth mode: only keyboard, mouse and media keys are available. */
    val isBasic: Boolean

    /** Relative pointer movement in PC pixels. */
    fun move(dx: Float, dy: Float)

    /** Wheel amount; 120 = one notch, negative = scroll down. */
    fun scroll(amount: Float)

    /** A protocol command such as "CLICK L", "KEY ENTER" or "MEDIA PLAYPAUSE" (docs/protocol-v2.md). */
    fun command(line: String)

    fun typeText(text: String)

    fun disconnect()
}
