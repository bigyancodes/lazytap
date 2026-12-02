package com.bigyancodes.lazytap.net

import android.graphics.Bitmap
import org.json.JSONObject

data class MediaInfo(
    val app: String,
    val title: String,
    val artist: String,
    val album: String,
    /** "playing", "paused" or "stopped" */
    val status: String,
    val positionMs: Long,
    val durationMs: Long,
    val canSeek: Boolean,
    val canNext: Boolean,
    val canPrev: Boolean,
    val artId: String?,
) {
    val isPlaying: Boolean get() = status == "playing"
}

data class VolumeInfo(val level: Int, val muted: Boolean)

data class BrightnessInfo(val supported: Boolean, val level: Int)

/** A "sleep / shut down in N minutes" timer running on the PC. */
data class TimerInfo(
    /** "SLEEP", "SHUTDOWN" or "LOCK" */
    val action: String,
    /** When it fires, as Unix time in ms (System.currentTimeMillis()). */
    val endsAtMs: Long,
)

/** Live state pushed by the PC ("STATE" messages). */
data class PcState(
    val media: MediaInfo?,
    val volume: VolumeInfo?,
    val brightness: BrightnessInfo?,
    val timer: TimerInfo?,
    /** SystemClock.elapsedRealtime() when this arrived, to animate the playback position. */
    val receivedAt: Long,
) {
    companion object {
        fun parse(json: String, receivedAt: Long): PcState? = runCatching {
            val root = JSONObject(json)
            PcState(
                media = root.optJSONObject("media")?.let { m ->
                    MediaInfo(
                        app = m.str("app"),
                        title = m.str("title"),
                        artist = m.str("artist"),
                        album = m.str("album"),
                        status = m.str("status"),
                        positionMs = m.optLong("positionMs"),
                        durationMs = m.optLong("durationMs"),
                        canSeek = m.optBoolean("canSeek"),
                        canNext = m.optBoolean("canNext"),
                        canPrev = m.optBoolean("canPrev"),
                        artId = m.str("artId").ifEmpty { null },
                    )
                },
                volume = root.optJSONObject("volume")?.let { v ->
                    VolumeInfo(level = v.optInt("level"), muted = v.optBoolean("muted"))
                },
                brightness = root.optJSONObject("brightness")?.let { b ->
                    BrightnessInfo(supported = b.optBoolean("supported"), level = b.optInt("level"))
                },
                timer = root.optJSONObject("timer")?.let { t ->
                    TimerInfo(action = t.str("action"), endsAtMs = t.optLong("endsAtMs"))
                }?.takeIf { it.action.isNotEmpty() && it.endsAtMs > 0 },
                receivedAt = receivedAt,
            )
        }.getOrNull()

        /** org.json turns JSON null into the text "null"; treat it as empty. */
        private fun JSONObject.str(key: String): String =
            if (isNull(key)) "" else optString(key)
    }
}

/** Album art / video thumbnail sent by the PC ("ART" messages). */
class Artwork(val id: String, val bitmap: Bitmap)

/** One app in the PC's volume mixer ("MIXER" replies). [id] is what APPVOL / APPMUTE expect. */
data class AppVolume(
    val id: String,
    val name: String,
    val level: Int,
    val muted: Boolean,
    /** Playing sound right now. */
    val active: Boolean,
) {
    companion object {
        fun parseList(json: String): List<AppVolume>? = runCatching {
            val array = org.json.JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                AppVolume(
                    id = o.getString("id"),
                    name = o.optString("name", o.getString("id")),
                    level = o.optInt("level"),
                    muted = o.optBoolean("muted"),
                    active = o.optBoolean("active"),
                )
            }
        }.getOrNull()
    }
}
