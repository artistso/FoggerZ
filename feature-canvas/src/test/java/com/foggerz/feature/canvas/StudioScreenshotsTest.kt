package com.foggerz.feature.canvas

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * JVM screenshots of the whole studio (Glass Horizon) for visual review:
 * calm, every orb's fan, the FRAMES sheet and LAYERS, in ROSE and BLUE, on a
 * 1280x800 dp tablet and a Moto G Stylus (960x432 dp at 2.5x). Landscape
 * only: the activity is locked to userLandscape.
 * Images land in feature-canvas/build/screens; copies are committed to
 * feature-canvas/src/test/screenshots/README.md lists the reviewed set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioScreenshotsTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    // setContent may be called once per test: swap the content through state.
    private val themeState = androidx.compose.runtime.mutableStateOf(GlassThemeKind.ROSE)
    private val seedState = androidx.compose.runtime.mutableStateOf(StudioUiSeed())
    private val keyState = androidx.compose.runtime.mutableStateOf(0)
    private var contentSet = false

    private fun shoot(name: String, theme: GlassThemeKind, seed: StudioUiSeed) {
        themeState.value = theme
        seedState.value = seed
        keyState.value++
        if (!contentSet) {
            contentSet = true
            compose.activity.actionBar?.hide()
            compose.setContent {
                // key(): a fresh StudioScreen (and its remembered chrome state) per shot.
                androidx.compose.runtime.key(keyState.value) {
                    val state = androidx.compose.runtime.remember { StudioState() }
                    state.glassTheme = themeState.value
                    StudioScreen(state = state, initialUi = seedState.value)
                }
            }
        }
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        // Draw the window's decor view straight into a bitmap: captureToImage
        // waits for window redraws that never settle under Robolectric here.
        val view = compose.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(
            view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888,
        )
        view.draw(android.graphics.Canvas(bmp))
        val dir = File(System.getProperty("foggerz.screens.dir") ?: "build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private data class Device(val tag: String, val qualifiers: String)
    private val devices = listOf(
        Device("tablet", "w1280dp-h800dp-land-xhdpi"),
        Device("moto", "w960dp-h432dp-land-400dpi"),
    )

    private val states = listOf<Pair<String, StudioUiSeed>>(
        "calm" to StudioUiSeed(),
        "tools" to StudioUiSeed(fans = FanStack(open = listOf("TOOLS"))),
        "line" to StudioUiSeed(fans = FanStack(open = listOf("LINE"))),
        "color" to StudioUiSeed(fans = FanStack(open = listOf("COLOR"))),
        "fx" to StudioUiSeed(fans = FanStack(open = listOf("FX"))),
        "actions" to StudioUiSeed(fans = FanStack(open = listOf("ACTIONS"))),
        "themes" to StudioUiSeed(fans = FanStack(open = listOf("THEMES"))),
        "frames" to StudioUiSeed(showSheet = true),
        "layers" to StudioUiSeed(layersOpen = true),
    )

    private fun runAll(device: Device) {
        for (theme in listOf(GlassThemeKind.ROSE, GlassThemeKind.BLUE)) {
            for ((st, seed) in states) {
                shoot("${device.tag}-${theme.name.lowercase()}-$st", theme, seed)
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tablet() = runAll(devices[0])

    @Test
    @Config(qualifiers = "w960dp-h432dp-land-400dpi")
    fun moto() = runAll(devices[1])
}
