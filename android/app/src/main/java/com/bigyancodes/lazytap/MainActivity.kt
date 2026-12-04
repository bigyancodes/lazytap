package com.bigyancodes.lazytap

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.data.PairingStore
import com.bigyancodes.lazytap.data.Settings
import com.bigyancodes.lazytap.hid.HidRemote
import com.bigyancodes.lazytap.hid.HidState
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.LazyTapClient
import com.bigyancodes.lazytap.net.Remote
import com.bigyancodes.lazytap.service.RemoteService
import com.bigyancodes.lazytap.ui.BluetoothModeScreen
import com.bigyancodes.lazytap.ui.HomeScreen
import com.bigyancodes.lazytap.ui.RemoteScreen
import com.bigyancodes.lazytap.ui.SettingsScreen
import com.bigyancodes.lazytap.ui.WelcomeScreen
import com.bigyancodes.lazytap.ui.theme.LazyTapTheme

/** App-wide singletons, so connections survive screen rotation and the app going to the background. */
object LazyTap {
    @Volatile private var client: LazyTapClient? = null
    @Volatile private var hid: HidRemote? = null
    @Volatile private var store: PairingStore? = null
    @Volatile private var settings: Settings? = null

    /** Set after the first automatic connection attempt of this app launch. */
    @Volatile
    var autoConnectDone = false

    /** True while the Slides tab is open: the volume buttons change slides instead of volume. */
    @Volatile
    var slideMode = false

    /** "Show the welcome tour again" was tapped in Settings. */
    var forceWelcome by mutableStateOf(false)

    /** Asked for the notification permission already (this app launch). */
    @Volatile
    var askedForNotifications = false

    fun client(context: Context): LazyTapClient =
        client ?: synchronized(this) { client ?: LazyTapClient(context.applicationContext).also { client = it } }

    fun hid(context: Context): HidRemote =
        hid ?: synchronized(this) { hid ?: HidRemote(context.applicationContext).also { hid = it } }

    fun store(context: Context): PairingStore =
        store ?: synchronized(this) { store ?: PairingStore(context.applicationContext).also { store = it } }

    fun settings(context: Context): Settings =
        settings ?: synchronized(this) { settings ?: Settings(context.applicationContext).also { settings = it } }

    /** Whichever mode is connected right now (full app first). */
    fun activeRemote(context: Context): Remote? = when {
        client(context).isConnected -> client(context)
        hid(context).isConnected -> hid(context)
        else -> null
    }

    /** Connects to the PC you used last, unless already connected or connecting. */
    fun connectLast(context: Context) {
        val client = client(context)
        when (client.state.value) {
            is ConnectionState.Connected, is ConnectionState.Connecting, is ConnectionState.Reconnecting -> return
            else -> Unit
        }
        val store = store(context)
        store.all().firstOrNull()?.let { client.connect(it, store) }
    }
}

class MainActivity : ComponentActivity() {

    companion object {
        /** Set by the Quick Settings tile and the widget: connect to the last PC on open. */
        const val EXTRA_CONNECT = "com.bigyancodes.lazytap.CONNECT"

        /** Action of [connectIntent] (declared in the manifest, so the intent matches a filter). */
        const val ACTION_CONNECT = "com.bigyancodes.lazytap.action.OPEN_AND_CONNECT"

        /** Opens LazyTap and connects to the last PC. */
        fun connectIntent(context: Context): Intent =
            Intent(ACTION_CONNECT)
                .setClass(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_CONNECT, true)

        /** Just opens LazyTap, like tapping its icon. */
        fun openIntent(context: Context): Intent =
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClass(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val client = LazyTap.client(this)
        val hid = LazyTap.hid(this)
        val store = LazyTap.store(this)
        if (savedInstanceState == null) handleConnectRequest(intent)
        val settings = LazyTap.settings(this)
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle()
            val dark = when (theme) {
                Settings.Theme.Light -> false
                Settings.Theme.Dark -> true
                Settings.Theme.System -> isSystemInDarkTheme()
            }
            LazyTapTheme(darkTheme = dark) {
                LazyTapApp(client, hid, store, settings)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleConnectRequest(intent)
    }

    private fun handleConnectRequest(intent: Intent?) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_CONNECT, false)) return
        intent.removeExtra(EXTRA_CONNECT)
        LazyTap.autoConnectDone = true
        LazyTap.connectLast(this)
    }

    /**
     * While connected, the phone's volume buttons change the PC's volume,
     * or flip slides when the Slides tab is open (up = previous, down = next).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val remote = LazyTap.activeRemote(this)
        val up = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        val down = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (remote != null && (up || down)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val command = when {
                    LazyTap.slideMode -> if (up) "KEY LEFT" else "KEY RIGHT"
                    else -> if (up) "VOL UP" else "VOL DOWN"
                }
                // Holding the button repeats volume changes, but never skips a pile of slides.
                if (!LazyTap.slideMode || event.repeatCount == 0) remote.command(command)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        // The full-app connection keeps running in the background (with its notification);
        // only the Bluetooth keyboard mode ends with the app.
        if (isFinishing) LazyTap.hid(this).stop()
    }
}

@Composable
fun LazyTapApp(client: LazyTapClient, hid: HidRemote, store: PairingStore, settings: Settings) {
    val context = LocalContext.current
    val state by client.state.collectAsStateWithLifecycle()
    val hidState by hid.state.collectAsStateWithLifecycle()
    val hapticsOn by settings.haptics.collectAsStateWithLifecycle()
    val welcomeDone by settings.welcomeDone.collectAsStateWithLifecycle()
    var showBluetooth by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // First launch with nothing paired yet → the welcome tour.
    val nothingPaired = remember { store.all().isEmpty() }
    val showWelcome = !welcomeDone && nothingPaired

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Either way the connection works; the permission only shows the media notification.
    }

    // Connected → keep the connection alive in the background and show the media notification.
    val connected = state is ConnectionState.Connected
    LaunchedEffect(connected) {
        if (!connected) return@LaunchedEffect
        RemoteService.start(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !LazyTap.askedForNotifications &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            LazyTap.askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = showSettings) { showSettings = false }
    BackHandler(enabled = !showSettings && showBluetooth && hidState !is HidState.Connected) {
        if (hidState !is HidState.Connected) hid.stop()
        showBluetooth = false
    }

    // The Vibration setting switches off every haptic tick in the app.
    val haptics = LocalHapticFeedback.current
    val appHaptics = remember(hapticsOn, haptics) { if (hapticsOn) haptics else NoHaptics }

    CompositionLocalProvider(LocalHapticFeedback provides appHaptics) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val current = state
            val currentHid = hidState
            val openSettings = { showSettings = true }
            when {
                showSettings -> SettingsScreen(
                    onBack = { showSettings = false },
                    onShowWelcome = {
                        settings.setWelcomeDone(false)
                        showSettings = false
                        LazyTap.forceWelcome = true
                    },
                )
                (showWelcome || LazyTap.forceWelcome) && current !is ConnectionState.Connected ->
                    WelcomeScreen(onDone = {
                        LazyTap.forceWelcome = false
                        settings.setWelcomeDone(true)
                    })
                current is ConnectionState.Connected ->
                    RemoteScreen(client, current.pcName, current.via, onOpenSettings = openSettings)
                current is ConnectionState.Reconnecting ->
                    RemoteScreen(
                        client,
                        current.pcName,
                        current.via,
                        reconnectAttempt = current.attempt,
                        onOpenSettings = openSettings,
                    )
                currentHid is HidState.Connected ->
                    RemoteScreen(hid, currentHid.name, "Bluetooth keyboard & mouse mode", onOpenSettings = openSettings)
                showBluetooth -> BluetoothModeScreen(hid, onBack = { showBluetooth = false })
                else -> HomeScreen(
                    client,
                    store,
                    current,
                    onOpenBluetooth = { showBluetooth = true },
                    onOpenSettings = openSettings,
                )
            }
        }
    }
}

/** Used when the Vibration setting is off. */
private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}
