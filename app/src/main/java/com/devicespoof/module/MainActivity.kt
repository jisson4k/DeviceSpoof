package com.devicespoof.module

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.devicespoof.module.ui.MirageApp
import com.devicespoof.module.ui.theme.MirageTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MirageViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L10n.init(this)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsState()
            MirageTheme(darkTheme = state.darkTheme) {
                MirageApp(
                    viewModel = viewModel,
                    onRecreateActivity = { recreate() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onPause()
    }
}