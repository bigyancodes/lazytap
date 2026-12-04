package com.bigyancodes.lazytap.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Many phone brands (Xiaomi, Samsung, Oppo…) stop apps in the background to save battery, which
 * cuts LazyTap's connection when the screen is off. This explains how to allow it, per brand.
 */
object BackgroundHelp {

    private val brand: String = Build.MANUFACTURER.lowercase()

    /** Brands known to stop background apps unless the user allows them. */
    val isStrictBrand: Boolean = brand in setOf(
        "xiaomi", "redmi", "poco", "samsung", "oppo", "realme", "oneplus", "vivo", "iqoo",
        "huawei", "honor", "meizu", "asus", "infinix", "tecno", "itel", "motorola", "nothing",
    )

    val isXiaomi: Boolean = brand in setOf("xiaomi", "redmi", "poco")

    /** Android's own battery optimisation is off for LazyTap. (Brand-specific savers can still apply.) */
    fun isUnrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** What to tap on this phone, in plain words. */
    val steps: String = when (brand) {
        "xiaomi", "redmi", "poco" ->
            "1. App info → Battery saver → No restrictions\n" +
                "2. Turn on Autostart\n" +
                "3. In Recent apps, long-press LazyTap and tap the lock 🔒"
        "samsung" ->
            "1. App info → Battery → Unrestricted\n" +
                "2. Settings → Battery → Background usage limits: make sure LazyTap isn't in Sleeping or Deep sleeping apps"
        "oppo", "realme", "oneplus" ->
            "1. App info → Battery usage → Allow background activity\n" +
                "2. Also turn on Allow auto launch, if you see it"
        "vivo", "iqoo" ->
            "1. App info → Battery → Allow high background power consumption\n" +
                "2. Turn on Autostart in i Manager, if you see it"
        "huawei", "honor" ->
            "1. Settings → Battery → App launch → LazyTap\n" +
                "2. Switch to Manage manually and turn on all three options"
        else ->
            "1. App info → Battery → Unrestricted (or No restrictions)"
    }

    /** LazyTap's App info page, where the battery options are. */
    fun openAppInfo(context: Context) {
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }

    /** Xiaomi's Autostart list. Returns false if this phone doesn't have it. */
    fun openXiaomiAutostart(context: Context): Boolean = start(
        context,
        Intent().setComponent(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ),
    )

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

/**
 * "Stay connected with the screen off" card. [onDismiss] adds a "Got it" button (used on the home
 * screen); without it the card is always shown (Settings).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundHelpCard(onDismiss: (() -> Unit)? = null) {
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(BackgroundHelp.isUnrestricted(context)) }
    // Re-check when coming back from the phone's settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { unrestricted = BackgroundHelp.isUnrestricted(context) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Stay connected with the screen off",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "Your ${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} phone may stop LazyTap in the " +
                    "background to save battery. Lock-screen controls and auto-reconnect need it to keep running:",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(BackgroundHelp.steps, style = MaterialTheme.typography.bodyMedium)
            if (unrestricted) {
                Text(
                    "✓ Android's battery optimisation is already off for LazyTap.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(onClick = { BackgroundHelp.openAppInfo(context) }) { Text("Open App info") }
                if (BackgroundHelp.isXiaomi) {
                    OutlinedButton(onClick = {
                        if (!BackgroundHelp.openXiaomiAutostart(context)) BackgroundHelp.openAppInfo(context)
                    }) { Text("Autostart") }
                }
                if (onDismiss != null) {
                    TextButton(onClick = onDismiss) { Text("Got it") }
                }
            }
        }
    }
}
