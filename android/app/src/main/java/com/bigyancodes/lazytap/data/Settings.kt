package com.bigyancodes.lazytap.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A button you make yourself in the Keys tab. */
data class CustomButton(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val kind: Kind,
    /** Shortcut ("CTRL+SHIFT+T"), text to type, or a web address. */
    val value: String,
) {
    enum class Kind(val title: String, val hint: String) {
        Shortcut("Shortcut", "e.g. CTRL+SHIFT+T, WIN+E, F5"),
        Text("Type text", "Text to type on the PC"),
        Link("Open website", "e.g. youtube.com"),
    }
}

/** App settings, saved on the phone. Each one is a StateFlow so screens update live. */
class Settings(context: Context) {

    enum class Theme { System, Light, Dark }

    private val prefs = context.getSharedPreferences("lazytap_settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        runCatching { Theme.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(Theme.System),
    )
    val theme: StateFlow<Theme> = _theme.asStateFlow()

    private val _haptics = MutableStateFlow(prefs.getBoolean(KEY_HAPTICS, true))
    val haptics: StateFlow<Boolean> = _haptics.asStateFlow()

    private val _trackpadSpeed = MutableStateFlow(prefs.getFloat(KEY_SPEED, 1.4f))
    val trackpadSpeed: StateFlow<Float> = _trackpadSpeed.asStateFlow()

    private val _invertScroll = MutableStateFlow(prefs.getBoolean(KEY_INVERT_SCROLL, false))
    /** False = natural scrolling (content follows your fingers, like a touchscreen). */
    val invertScroll: StateFlow<Boolean> = _invertScroll.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean(KEY_SCREEN_ON, true))
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _welcomeDone = MutableStateFlow(prefs.getBoolean(KEY_WELCOME, false))
    val welcomeDone: StateFlow<Boolean> = _welcomeDone.asStateFlow()

    private val _backgroundTipDismissed = MutableStateFlow(prefs.getBoolean(KEY_BG_TIP, false))
    /** The "stay connected with the screen off" tip on the home screen was closed. */
    val backgroundTipDismissed: StateFlow<Boolean> = _backgroundTipDismissed.asStateFlow()

    private val _customButtons = MutableStateFlow(loadButtons())
    val customButtons: StateFlow<List<CustomButton>> = _customButtons.asStateFlow()

    fun setTheme(value: Theme) {
        _theme.value = value
        prefs.edit().putString(KEY_THEME, value.name).apply()
    }

    fun setHaptics(value: Boolean) {
        _haptics.value = value
        prefs.edit().putBoolean(KEY_HAPTICS, value).apply()
    }

    fun setTrackpadSpeed(value: Float) {
        _trackpadSpeed.value = value
        prefs.edit().putFloat(KEY_SPEED, value).apply()
    }

    fun setInvertScroll(value: Boolean) {
        _invertScroll.value = value
        prefs.edit().putBoolean(KEY_INVERT_SCROLL, value).apply()
    }

    fun setKeepScreenOn(value: Boolean) {
        _keepScreenOn.value = value
        prefs.edit().putBoolean(KEY_SCREEN_ON, value).apply()
    }

    fun setWelcomeDone(value: Boolean) {
        _welcomeDone.value = value
        prefs.edit().putBoolean(KEY_WELCOME, value).apply()
    }

    fun setBackgroundTipDismissed(value: Boolean) {
        _backgroundTipDismissed.value = value
        prefs.edit().putBoolean(KEY_BG_TIP, value).apply()
    }

    /** Adds a button, or replaces the one with the same id. */
    @Synchronized
    fun saveButton(button: CustomButton) {
        val list = _customButtons.value
        val updated = if (list.any { it.id == button.id }) {
            list.map { if (it.id == button.id) button else it }
        } else {
            list + button
        }
        writeButtons(updated)
    }

    @Synchronized
    fun removeButton(id: String) {
        writeButtons(_customButtons.value.filterNot { it.id == id })
    }

    private fun writeButtons(list: List<CustomButton>) {
        _customButtons.value = list
        val array = JSONArray()
        list.forEach { b ->
            array.put(JSONObject().put("id", b.id).put("label", b.label).put("kind", b.kind.name).put("value", b.value))
        }
        prefs.edit().putString(KEY_BUTTONS, array.toString()).apply()
    }

    private fun loadButtons(): List<CustomButton> = runCatching {
        val array = JSONArray(prefs.getString(KEY_BUTTONS, null) ?: return emptyList())
        (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            runCatching {
                CustomButton(
                    id = o.getString("id"),
                    label = o.getString("label"),
                    kind = CustomButton.Kind.valueOf(o.getString("kind")),
                    value = o.getString("value"),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_HAPTICS = "haptics"
        const val KEY_SPEED = "trackpad_speed"
        const val KEY_INVERT_SCROLL = "invert_scroll"
        const val KEY_SCREEN_ON = "keep_screen_on"
        const val KEY_WELCOME = "welcome_done"
        const val KEY_BUTTONS = "custom_buttons"
        const val KEY_BG_TIP = "background_tip_dismissed"
    }
}
