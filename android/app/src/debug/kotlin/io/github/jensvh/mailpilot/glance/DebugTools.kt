package io.github.jensvh.mailpilot.glance

import android.app.Activity
import android.content.Intent
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.GlassesModel
import io.github.jensvh.mailpilot.glance.support.Log

/**
 * Debug builds only: a pretend pair of Ray-Ban Display glasses from Meta's toolkit, so a card and a pinch can be tried
 * without the real ones. Started with
 * `adb shell am start -n io.github.jensvh.mailpilot.glance/.MainActivity --ez mock true`.
 */
object DebugTools {
    private var paired = false

    fun onLaunch(activity: Activity, intent: Intent?) {
        if (intent?.getBooleanExtra("mock", false) != true || paired) return
        val app = activity.application as GlanceApp
        runCatching {
            val kit = MockDeviceKit.getInstance(activity.applicationContext)
            kit.enable()
            kit.setRegistrationResult(true)
            kit.pairGlasses(GlassesModel.META_RAYBAN_DISPLAY)
                .onSuccess { glasses ->
                    glasses.powerOn()
                    glasses.don()
                    paired = true
                    Log.say("debug: pretend Ray-Ban Display glasses paired")
                }
                .onFailure { error, _ -> Log.say("debug: the pretend glasses failed ($error)") }
            app.startToolkit()
        }.onFailure { Log.say("debug: the pretend glasses failed (${it.message})") }
    }
}
