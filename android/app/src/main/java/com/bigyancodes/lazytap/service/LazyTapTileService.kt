package com.bigyancodes.lazytap.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.bigyancodes.lazytap.LazyTap
import com.bigyancodes.lazytap.MainActivity
import com.bigyancodes.lazytap.net.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The LazyTap button in Quick Settings (swipe down twice → edit → drag LazyTap in).
 * Not connected: tap to open LazyTap and connect to your PC. Connected: tap to disconnect.
 */
class LazyTapTileService : TileService() {

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        val client = LazyTap.client(this)
        scope?.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s ->
            s.launch { client.state.collect { render(it) } }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        when (LazyTap.client(this).state.value) {
            is ConnectionState.Connected, is ConnectionState.Reconnecting -> LazyTap.client(this).disconnect()
            else -> openApp()
        }
    }

    private fun render(state: ConnectionState) {
        val tile = qsTile ?: return
        val lastPc = LazyTap.store(this).all().firstOrNull()?.name
        val (active, subtitle) = when (state) {
            is ConnectionState.Connected -> true to state.pcName
            is ConnectionState.Reconnecting -> true to "Reconnecting…"
            is ConnectionState.Connecting -> true to "Connecting…"
            else -> false to (lastPc ?: "Not paired yet")
        }
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = subtitle
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_CONNECT, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    1,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
