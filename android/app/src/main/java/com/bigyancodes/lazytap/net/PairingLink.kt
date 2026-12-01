package com.bigyancodes.lazytap.net

import android.net.Uri

/**
 * What the PC's QR code contains:
 * lazytap://pair?v=2&h=192.168.1.11,100.79.1.2&p=47800&f=<sha256 hex>&c=<one-time code>&n=<base64url PC name>
 */
data class PairingLink(
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val code: String,
    val pcName: String,
) {
    companion object {
        private val HEX_64 = Regex("^[0-9A-Fa-f]{64}$")
        private val CODE = Regex("^[A-Za-z0-9_-]{8,64}$")

        /** Returns null if [text] isn't a valid LazyTap pairing link. */
        fun parse(text: String): PairingLink? {
            val uri = runCatching { Uri.parse(text.trim()) }.getOrNull() ?: return null
            if (uri.scheme != "lazytap" || uri.host != "pair") return null
            if (uri.getQueryParameter("v") != "2") return null

            val hosts = uri.getQueryParameter("h")
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val port = uri.getQueryParameter("p")?.toIntOrNull() ?: return null
            val fingerprint = uri.getQueryParameter("f")?.uppercase() ?: return null
            val code = uri.getQueryParameter("c") ?: return null
            val name = uri.getQueryParameter("n")?.let(::fromBase64Url) ?: "My PC"

            if (hosts.isEmpty() || port !in 1..65535) return null
            if (!HEX_64.matches(fingerprint) || !CODE.matches(code)) return null
            return PairingLink(hosts, port, fingerprint, code, name)
        }
    }
}
