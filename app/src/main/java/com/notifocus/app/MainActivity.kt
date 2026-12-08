package com.notifocus.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.notifocus.app.ui.MainViewModel
import com.notifocus.app.ui.NotifocusRoot
import com.notifocus.app.ui.theme.NotifocusTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NotifocusTheme {
                NotifocusRoot(viewModel = viewModel)
            }
        }
    }
}
