package com.nabil.ponslauncher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import com.nabil.ponslauncher.ui.navigation.PonsFlashApp
import com.nabil.ponslauncher.ui.state.FlashViewModel

class MainActivity : ComponentActivity(), NavigationEventDispatcherOwner {
    private val eventDispatcher = NavigationEventDispatcher()
    override val navigationEventDispatcher: NavigationEventDispatcher get() = eventDispatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: FlashViewModel = viewModel()
            PonsFlashApp(viewModel = vm)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        eventDispatcher.dispose()
    }
}
