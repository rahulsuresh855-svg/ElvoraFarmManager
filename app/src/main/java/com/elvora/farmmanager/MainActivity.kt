package com.elvora.farmmanager

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.ui.graphics.toArgb
import com.elvora.farmmanager.ui.navigation.ElvoraApp
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.elvora.farmmanager.ui.theme.ElvoraTheme
import com.elvora.farmmanager.ui.viewmodel.FarmViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: FarmViewModel by viewModels {
        FarmViewModel.Factory((application as ElvoraApplication).repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(ElvoraColors.CharcoalBg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ElvoraColors.SurfaceCard.toArgb()),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContent {
            ElvoraTheme {
                ElvoraApp(viewModel = viewModel)
            }
        }
    }
}
