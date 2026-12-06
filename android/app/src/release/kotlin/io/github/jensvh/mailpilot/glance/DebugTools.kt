package io.github.jensvh.mailpilot.glance

import android.app.Activity
import android.content.Intent

/** Release builds have no pretend glasses. */
object DebugTools {
    @Suppress("UNUSED_PARAMETER")
    fun onLaunch(activity: Activity, intent: Intent?) {}
}
