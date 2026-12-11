package com.hba.crt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.hba.crt.ui.CrtHbaRoute
import com.hba.crt.ui.MainViewModel
import com.hba.crt.ui.theme.CrtHbaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CrtHbaTheme {
                CrtHbaRoute(viewModel = viewModel)
            }
        }
    }
}
