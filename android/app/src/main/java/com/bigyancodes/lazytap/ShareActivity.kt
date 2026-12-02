package com.bigyancodes.lazytap

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.bigyancodes.lazytap.net.ConnectionState
import com.bigyancodes.lazytap.net.Remote
import com.bigyancodes.lazytap.net.base64
import com.bigyancodes.lazytap.service.RemoteService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Send to PC" in Android's share menu. A link opens in the PC's browser; any other text goes to the
 * PC's clipboard, ready to paste. Has no screen of its own: it does the job, shows a toast and closes.
 */
class ShareActivity : ComponentActivity() {

    private companion object {
        val URL = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val MAX_CHARS = 100_000
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getCharSequenceExtra(Intent.EXTRA_TEXT)
            ?.toString()
            ?.trim()
        if (text.isNullOrEmpty()) {
            toast("There's nothing to send.")
            finish()
            return
        }

        lifecycleScope.launch {
            val client = LazyTap.client(this@ShareActivity)
            if (!client.isConnected) {
                if (LazyTap.store(this@ShareActivity).all().isEmpty()) {
                    toast("Pair your PC in LazyTap first.")
                    finish()
                    return@launch
                }
                toast("Connecting to your PC…")
                LazyTap.connectLast(this@ShareActivity)
                withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                    client.state.first { it is ConnectionState.Connected || it is ConnectionState.Failed }
                }
            }
            if (client.isConnected) {
                RemoteService.start(this@ShareActivity) // keep the connection (and its notification) going
                toast(send(client, text))
            } else {
                toast("Couldn't reach your PC. Is LazyTap running on it?")
            }
            finish()
        }
    }

    /** Returns what happened, for the toast. */
    private fun send(client: Remote, text: String): String {
        val link = URL.find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')
        // A shared link usually comes with a short title around it ("Look at this https://…").
        return if (link != null && text.length - link.length < 200) {
            client.command("OPEN ${base64(link)}")
            "Opened on your PC"
        } else {
            client.command("CLIP ${base64(text.take(MAX_CHARS))}")
            "Copied to your PC. Press Ctrl+V to paste."
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
