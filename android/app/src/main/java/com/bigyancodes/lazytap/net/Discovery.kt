package com.bigyancodes.lazytap.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Finds a paired PC on the local network when its saved IP address stopped working
 * (e.g. the router gave the PC a new address). Sends a small UDP broadcast and waits
 * for the PC with the matching certificate fingerprint to answer.
 */
object Discovery {
    const val PORT = 47802
    private val REQUEST = "LTDISCOVER2".toByteArray(Charsets.US_ASCII)

    /** Blocking. Returns the PC's IP address, or null if it didn't answer within [timeoutMs]. */
    fun find(fingerprint: String, timeoutMs: Long = 2_000): String? {
        val broadcast = InetAddress.getByName("255.255.255.255")
        val buffer = ByteArray(512)
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = 250
            val deadline = System.currentTimeMillis() + timeoutMs
            var nextSend = 0L

            while (System.currentTimeMillis() < deadline) {
                if (System.currentTimeMillis() >= nextSend) {
                    runCatching { socket.send(DatagramPacket(REQUEST, REQUEST.size, broadcast, PORT)) }
                    nextSend = System.currentTimeMillis() + 500
                }
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                // "LTHERE2 <fingerprint> <tcpPort> <base64 name>"
                val parts = String(packet.data, 0, packet.length, Charsets.UTF_8).trim().split(' ')
                if (parts.size >= 2 && parts[0] == "LTHERE2" && parts[1].equals(fingerprint, ignoreCase = true)) {
                    return packet.address.hostAddress
                }
            }
        }
        return null
    }
}
