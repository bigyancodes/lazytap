package com.bigyancodes.lazytap.data

/** A PC this phone has paired with. */
data class PairedPc(
    /** SHA-256 of the PC's TLS certificate (uppercase hex). Also the PC's unique id. */
    val fingerprint: String,
    val name: String,
    /** Known Wi-Fi addresses, most recently working first. */
    val hosts: List<String>,
    val port: Int,
    /** Issued by the PC at pairing. */
    val deviceId: String,
    /** Secret issued by the PC at pairing; stored encrypted with the Android Keystore. */
    val deviceKey: String,
    /** The PC's Bluetooth address, learned the first time we reach it over Bluetooth. */
    val bluetoothAddress: String? = null,
)
