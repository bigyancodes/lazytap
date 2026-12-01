package com.bigyancodes.lazytap

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.LazyTapClient
import com.bigyancodes.lazytap.ui.ConnectScreen
import com.bigyancodes.lazytap.ui.RemoteScreen
import com.bigyancodes.lazytap.ui.theme.LazyTapTheme

/** One client for the whole app, so the connection survives screen rotation. */
object LazyTap {
    val client: LazyTapClient by lazy { LazyTapClient() }
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LazyTapTheme {
                LazyTapApp(LazyTap.client)
            }
        }
    }

    /** While connected, the phone's volume buttons change the PC's volume. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val client = LazyTap.client
        val isVolumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (client.isConnected && isVolumeKey) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                client.command(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) "VOL UP" else "VOL DOWN")
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Leaving the app (not just rotating) ends the session.
        if (isFinishing) LazyTap.client.disconnect()
    }
}

@Composable
fun LazyTapApp(client: LazyTapClient) {
    val state by client.state.collectAsStateWithLifecycle()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (val current = state) {
            is ConnectionState.Connected -> RemoteScreen(client, current)
            else -> ConnectScreen(client, current)
        }
    }
}
