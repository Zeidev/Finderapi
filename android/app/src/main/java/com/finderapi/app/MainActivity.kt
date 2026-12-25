package com.finderapi.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.finderapi.app.ui.FinderApp
import com.finderapi.app.ui.theme.FinderApiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FinderApiTheme {
                FinderApp()
            }
        }
    }
}
