package com.foggerz.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.foggerz.feature.canvas.BuildInfo
import com.foggerz.feature.canvas.StudioScreen
import com.foggerz.studio.ui.FoggerzTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BuildInfo.current = BuildInfo(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            gitSha = BuildConfig.FOGGERZ_GIT_SHA,
            branch = BuildConfig.FOGGERZ_BRANCH,
            buildType = BuildConfig.BUILD_TYPE,
        )
        enableEdgeToEdge()
        setContent {
            FoggerzTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    StudioScreen()
                }
            }
        }
    }
}
