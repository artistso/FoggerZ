package com.foggerz.studio

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test

/**
 * Launch smoke test (see AGENTS.md §3): boots the real MAIN/LAUNCHER
 * activity and asserts the Glass Horizon shell — InkFrame's UI — is what
 * mounted. If the launcher is ever reverted to the ProCraft app, a
 * boilerplate shell, or the InkFrame composables are disconnected, this
 * test fails.
 *
 * Instrumented (androidTest) rather than Robolectric: the studio hosts a
 * GLSurfaceView, which JVM shadows do not faithfully reproduce. Run with
 * `./gradlew :app:connectedDebugAndroidTest` on a device or emulator.
 */
class InkFrameLaunchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun glassHorizonRootMountsOnLaunch() {
        composeTestRule
            .onNodeWithTag("glass_horizon_root")
            .assertIsDisplayed()
    }

    @Test
    fun glassHorizonWorkspaceMountsOnLaunch() {
        composeTestRule
            .onNodeWithTag("glass_horizon_workspace")
            .assertIsDisplayed()
    }
}
