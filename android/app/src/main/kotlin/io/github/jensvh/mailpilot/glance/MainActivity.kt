package io.github.jensvh.mailpilot.glance

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.ui.BoardView

/**
 * The one screen: the board, with its sheets. Opens the links the app is called with (a pairing code, a tapped
 * notification, the Meta AI app's answer) and asks Android's permissions the first time each is needed: Nearby
 * devices at Register, the microphone and notifications at the first On duty.
 */
class MainActivity : ComponentActivity() {
    private val app get() = application as GlanceApp
    private var afterPermissions: (() -> Unit)? = null

    private val permissions = registerForActivityResult(RequestMultiplePermissions()) { results ->
        val refused = results.filterValues { !it }.keys
        if (refused.isNotEmpty()) Log.say("permissions refused: ${refused.joinToString { it.substringAfterLast('.') }}")
        val next = afterPermissions
        afterPermissions = null
        next?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val duty = app.duty
        val shell = app.live.shell
        duty.glasses.activity = { this.takeIf { !isFinishing && !isDestroyed } }

        // The screens ask; the permissions come first where Android wants them.
        shell.registerGlasses = {
            withPermissions(listOf(Manifest.permission.BLUETOOTH_CONNECT)) {
                if (app.startToolkit()) duty.glasses.register()
                else duty.glasses.say("Glance needs Nearby devices to reach the glasses: allow it in Android's settings, Apps, Glance, Permissions.")
            }
        }
        shell.toggleDuty = {
            if (duty.stage == OnDuty.Stage.Off) {
                val wanted = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.BLUETOOTH_CONNECT)
                withPermissions(wanted) {
                    app.startToolkit()
                    duty.start()
                }
            } else {
                duty.stop()
            }
        }

        setContent { BoardView(shell, duty.board, duty.settings) }
        if (savedInstanceState == null) handle(intent)
        DebugTools.onLaunch(this, intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
        DebugTools.onLaunch(this, intent)
    }

    override fun onDestroy() {
        if (app.duty.glasses.activity() == null || isFinishing) app.duty.glasses.activity = { null }
        super.onDestroy()
    }

    /** A link the app was opened with: ours (pairing, the cards), else maybe the Meta AI app's answer. */
    private fun handle(intent: Intent?) {
        intent ?: return
        val url = intent.data?.toString()
        if (url != null && app.duty.open(url)) return
        if (url != null || intent.action != Intent.ACTION_MAIN) app.duty.glasses.handle(intent)
    }

    private fun withPermissions(wanted: List<String>, then: () -> Unit) {
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return then()
        afterPermissions = then
        permissions.launch(missing.toTypedArray())
    }
}
