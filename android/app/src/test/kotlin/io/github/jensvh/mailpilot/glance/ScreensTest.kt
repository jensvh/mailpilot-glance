package io.github.jensvh.mailpilot.glance

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.demo.DemoData
import io.github.jensvh.mailpilot.glance.support.AppSettings
import io.github.jensvh.mailpilot.glance.ui.BoardView
import io.github.jensvh.mailpilot.glance.ui.Shell
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The 13 demo screens, drawn as the iPhone's demo draws them (DemoData), on a phone the iPhone's size: 402 × 874 at
 * three pixels a point. `android\build.ps1 screens` writes them to android/out/<slot>/screens/<screen>.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Robolectric 4.16 has no SDK 36 yet: the pictures are drawn on 35.
@Config(sdk = [35], qualifiers = "w402dp-h874dp-night-xxhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shoot(screen: String) {
        val shell = Shell()
        val store = BoardStore()
        DemoData.fill(shell, store, screen)
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.mainClock.autoAdvance = false
        compose.setContent { BoardView(shell, store, AppSettings(null), DemoData.start(screen)) }
        // Long enough for a sheet to come up and settle.
        repeat(30) { compose.mainClock.advanceTimeBy(100) }
        val folder = System.getProperty("roborazzi.output.dir") ?: "build/outputs/roborazzi"
        captureScreenRoboImage("$folder/$screen.png")
    }

    @Test fun board() = shoot("board")
    @Test fun recent() = shoot("recent")
    @Test fun run() = shoot("run")
    @Test fun accept() = shoot("accept")
    @Test fun card() = shoot("card")
    @Test fun release() = shoot("release")
    @Test fun compose() = shoot("compose")
    @Test fun followup() = shoot("followup")
    @Test fun duty() = shoot("duty")
    @Test fun pair() = shoot("pair")
    @Test fun empty() = shoot("empty")
    @Test fun settings() = shoot("settings")
    @Test fun legacy() = shoot("legacy")
}
