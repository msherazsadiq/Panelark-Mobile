package com.panelark.demo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openPreviewFrom(intent)
        setContent { App() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPreviewFrom(intent)
    }

    private fun openPreviewFrom(intent: Intent) {
        intent.dataString?.takeIf { it.startsWith("panelark://preview") }?.let { previewLink = it }
    }
}
