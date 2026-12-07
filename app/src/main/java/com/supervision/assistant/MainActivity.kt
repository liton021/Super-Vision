package com.supervision.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.supervision.assistant.ui.SuperVisionApp
import com.supervision.assistant.ui.theme.SuperVisionTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            SuperVisionTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SuperVisionApp()
                }
            }
        }
    }
}
