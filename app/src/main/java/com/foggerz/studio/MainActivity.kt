package com.foggerz.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.foggerz.feature.canvas.StudioScreen
import com.foggerz.studio.ui.FoggerzTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
