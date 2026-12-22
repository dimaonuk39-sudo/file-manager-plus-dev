package com.fmplus.dev

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.fmplus.dev.ui.AppRoot
import com.fmplus.dev.ui.theme.FmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FmTheme {
                AppRoot()
            }
        }
    }
}
