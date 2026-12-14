package com.perez.jornadas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: MainVM = viewModel()
            val paletteId by vm.paletteId.collectAsState()
            val mode by vm.themeMode.collectAsState()
            AppTheme(paletteId, mode) {
                AppRoot(vm)
            }
        }
    }
}
