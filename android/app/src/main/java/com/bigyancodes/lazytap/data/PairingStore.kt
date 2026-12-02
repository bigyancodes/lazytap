package com.bigyancodes.lazytap.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Saves paired PCs. Device keys are encrypted with [KeyCipher] before they're written. */
class PairingStore(context: Context) {

    private val prefs = context.getSharedPreferences("lazytap_pcs", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<PairedPc> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).mapNotNull { fromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    /** Adds or replaces a PC (matched by fingerprint) and puts it first. */
    @Synchronized
    fun save(pc: PairedPc) {
        write(listOf(pc) + all().filterNot { it.fingerprint == pc.fingerprint })
    }

    @Synchronized
    fun remove(fingerprint: String) {
        write(all().filterNot { it.fingerprint == fingerprint })
    }

    /** Remembers the address that just worked, so it's tried first next time. */
    @Synchronized
    fun rememberHost(fingerprint: String, host: String) {
        write(all().map { pc ->
            if (pc.fingerprint == fingerprint) pc.copy(hosts = (listOf(host) + pc.hosts).distinct().take(5)) else pc
        })
    }

    /** Remembers which Bluetooth device is this PC, so it's tried first next time. */
    @Synchronized
    fun rememberBluetooth(fingerprint: String, address: String) {
        write(all().map { pc -> if (pc.fingerprint == fingerprint) pc.copy(bluetoothAddress = address) else pc })
    }

    private fun write(pcs: List<PairedPc>) {
        val array = JSONArray()
        pcs.forEach { array.put(toJson(it)) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private fun toJson(pc: PairedPc) = JSONObject().apply {
        put("fingerprint", pc.fingerprint)
        put("name", pc.name)
        put("hosts", JSONArray(pc.hosts))
        put("port", pc.port)
        put("deviceId", pc.deviceId)
        put("deviceKey", KeyCipher.encrypt(pc.deviceKey))
        pc.bluetoothAddress?.let { put("bluetooth", it) }
    }

    private fun fromJson(json: JSONObject): PairedPc? {
        val key = KeyCipher.decrypt(json.getString("deviceKey")) ?: return null
        val hosts = json.getJSONArray("hosts")
        return PairedPc(
            fingerprint = json.getString("fingerprint"),
            name = json.getString("name"),
            hosts = (0 until hosts.length()).map { hosts.getString(it) },
            port = json.getInt("port"),
            deviceId = json.getString("deviceId"),
            deviceKey = key,
            bluetoothAddress = json.optString("bluetooth").ifEmpty { null },
        )
    }

    private companion object {
        const val KEY = "pcs"
    }
}
