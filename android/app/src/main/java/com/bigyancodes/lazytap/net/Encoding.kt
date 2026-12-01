package com.bigyancodes.lazytap.net

import android.util.Base64

internal fun hexToBytes(hex: String): ByteArray? {
    if (hex.isEmpty() || hex.length % 2 != 0) return null
    return runCatching {
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }.getOrNull()
}

internal fun base64(text: String): String =
    Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

internal fun fromBase64(value: String): String? = runCatching {
    String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8)
}.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

internal fun fromBase64Url(value: String): String? = runCatching {
    String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), Charsets.UTF_8)
}.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
