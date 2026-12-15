package com.tuapp.ssoma

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tuapp.ssoma.ui.InspectorScreen
import com.tuapp.ssoma.ui.theme.SsomaTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SsomaTheme {
                InspectorScreen()
            }
        }
    }
}