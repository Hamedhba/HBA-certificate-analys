package ir.hba.crt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ir.hba.crt.ui.CrtHbaRoute
import ir.hba.crt.ui.MainViewModel
import ir.hba.crt.ui.theme.CrtHbaTheme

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
