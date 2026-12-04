package com.bigyancodes.lazytap.net

import android.graphics.Bitmap

/** One picture of the PC's screen (Screen tab). */
class ScreenFrame(
    val id: Long,
    /** Which monitor this is (0 = main) and how many the PC has. */
    val monitor: Int,
    val monitorCount: Int,
    val bitmap: Bitmap,
    /** Size of the compressed picture, for the data-use display. */
    val bytes: Int,
)

/** The PC's mouse pointer on the viewed monitor, from 0 (left/top) to 1 (right/bottom). */
data class ScreenCursor(val x: Float, val y: Float)
