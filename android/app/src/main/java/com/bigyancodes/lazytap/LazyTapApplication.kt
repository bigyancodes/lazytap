package com.bigyancodes.lazytap

import android.app.Application
import com.bigyancodes.lazytap.widget.RemoteWidget
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Keeps the home-screen widget in sync with the connection and what's playing. */
class LazyTapApplication : Application() {

    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        val client = LazyTap.client(this)
        scope.launch {
            combine(client.state, client.pcState) { state, pc -> RemoteWidget.key(state, pc) }
                .distinctUntilChanged()
                .collect { RemoteWidget.refreshAll(this@LazyTapApplication) }
        }
    }
}
