package com.nabil.ponslauncher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nabil.ponslauncher.ui.navigation.PonsFlashApp
import com.nabil.ponslauncher.ui.state.FlashViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: FlashViewModel = viewModel()
            PonsFlashApp(viewModel = vm)
        }
    }
}
