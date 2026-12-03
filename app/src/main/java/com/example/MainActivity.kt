package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.RevCallScreen
import com.example.ui.theme.RevCallAgentTheme
import com.example.viewmodel.RevCallViewModel

class MainActivity : ComponentActivity() {

    private val revCallViewModel: RevCallViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            RevCallAgentTheme {
                RevCallScreen(viewModel = revCallViewModel)
            }
        }
    }
}
