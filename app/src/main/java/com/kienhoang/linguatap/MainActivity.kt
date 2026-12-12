package com.kienhoang.linguatap

import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.kienhoang.linguatap.ui.AppViewModel
import com.kienhoang.linguatap.ui.LinguaTapApp
import com.kienhoang.linguatap.util.isIncomingWebUrl

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        handleIntent(intent)
        setContent {
            LinguaTapApp(viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val url = intent.dataString
        if (isIncomingWebUrl(url) && url != null) {
            viewModel.requestOpenUrl(url)
        }
    }
}
