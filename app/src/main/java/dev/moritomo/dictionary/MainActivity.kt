package dev.moritomo.dictionary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import dev.moritomo.dictionary.ui.MainViewModel
import dev.moritomo.dictionary.ui.MoriTomoApp
import dev.moritomo.dictionary.ui.theme.MoriTomoTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(application as MoriTomoApplication)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MoriTomoTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MoriTomoApp(viewModel)
                }
            }
        }
    }
}

