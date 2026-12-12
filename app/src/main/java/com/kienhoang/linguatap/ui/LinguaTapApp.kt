package com.kienhoang.linguatap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.linguatap.ui.theme.LinguaTapTheme

@Composable
internal fun LinguaTapApp(viewModel: AppViewModel) {
    LinguaTapTheme {
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        val context = LocalContext.current

        LaunchedEffect(Unit) {
            viewModel.events.collect { event ->
                when (event) {
                    is UiEvent.Message -> snackbarHostState.showSnackbar(context.getString(event.text))
                }
            }
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                // Kept in composition while the vocabulary book is open so the page, its scroll
                // position and a playing video survive the trip.
                BrowserScreen(viewModel = viewModel, active = screen == AppScreen.BROWSER)
                if (screen == AppScreen.VOCABULARY) {
                    VocabularyScreen(viewModel)
                }
            }
        }
    }
}
