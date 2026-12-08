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
        // Each shot starts fresh (no "Session restored" toast from the last one).
        java.io.File(compose.activity.filesDir, "autosave.foggerz").delete()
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
        // Robolectric only draws Views when asked: a first pass lets the
        // CanvasView report its paper bounds (frame chip + capacity badge),
        // then the settled frame is captured.
        view.draw(android.graphics.Canvas(bmp))
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        bmp.eraseColor(0)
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

    private val calm = StudioUiSeed(overlay = "")
    private val states = listOf<Pair<String, StudioUiSeed>>(
        "calm" to calm,
        "tools" to calm.copy(fans = FanStack(open = listOf("TOOLS"))),
        "line" to calm.copy(fans = FanStack(open = listOf("LINE"))),
        "color" to calm.copy(fans = FanStack(open = listOf("COLOR"))),
        "fx" to calm.copy(fans = FanStack(open = listOf("FX"))),
        "actions" to calm.copy(fans = FanStack(open = listOf("ACTIONS"))),
        "themes" to calm.copy(fans = FanStack(open = listOf("THEMES"))),
        "framesfan" to calm.copy(fans = FanStack(open = listOf("FRAMES"))),
        "layersfan" to calm.copy(fans = FanStack(open = listOf("LAYERS"))),
        "selectfan" to calm.copy(fans = FanStack(open = listOf("SELECT"))),
        "sheet" to calm.copy(showSheet = true),
        "layers" to calm.copy(layersOpen = true),
    )
    private val overlays = listOf("start", "studio", "help", "gallery")

    private fun runAll(device: Device) {
        for (theme in listOf(GlassThemeKind.ROSE, GlassThemeKind.BLUE)) {
            for ((st, seed) in states) {
                shoot("${device.tag}-${theme.name.lowercase()}-$st", theme, seed)
            }
        }
        // Every InkFrame theme world, calm.
        for (theme in GlassThemeKind.entries) shoot("${device.tag}-theme-${theme.name.lowercase()}", theme, calm)
        for (o in overlays) shoot("${device.tag}-rose-overlay-$o", GlassThemeKind.ROSE, StudioUiSeed(overlay = o))
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tablet() = runAll(devices[0])

    @Test
    @Config(qualifiers = "w960dp-h432dp-land-400dpi")
    fun moto() = runAll(devices[1])
}
