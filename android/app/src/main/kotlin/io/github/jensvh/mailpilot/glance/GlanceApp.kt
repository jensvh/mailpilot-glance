package io.github.jensvh.mailpilot.glance

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import com.meta.wearable.dat.core.Wearables
import io.github.jensvh.mailpilot.glance.support.Log
import java.io.File

/** The app's one set of objects: made once per process, kept while the process lives (on duty, the service keeps
 *  it alive). */
class GlanceApp : Application() {
    lateinit var duty: OnDuty
        private set
    /** Keeps the screens' plain values in step with the link, the glasses and the microphone. */
    lateinit var live: Live
        private set

    private var toolkitReady = false

    override fun onCreate() {
        super.onCreate()
        Log.start(File(filesDir, "logs"))
        duty = OnDuty(this, BuildConfig.VERSION_NAME)
        live = Live(duty)
        startToolkit()
    }

    /**
     * The toolkit is set up once, before anything else uses it, and only once Android allows Bluetooth for the app
     * ("Nearby devices"): at launch when it was allowed before, otherwise when you tap Register.
     */
    fun startToolkit(): Boolean {
        if (toolkitReady) return true
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return false
        val result = runCatching { Wearables.initialize(this) }.getOrElse {
            Log.say("glasses toolkit: couldn't start (${it.message ?: it.javaClass.simpleName})")
            return false
        }
        if (result.isFailure) {
            Log.say("glasses toolkit: couldn't start (${result.errorOrNull()?.description ?: result.exceptionOrNull()?.message})")
            return false
        }
        toolkitReady = true
        Log.say("glasses toolkit ready${if (Wearables.isDevMode) " (developer mode)" else ""}")
        duty.glasses.start()
        return true
    }
}
