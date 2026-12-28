package com.panelark.demo

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    // The first request waits for the answer, so it is not blocked.
    private var asking by mutableStateOf(false)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { asking = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openPreviewFrom(intent)
        if (needsLocalNetwork()) { asking = true; if (savedInstanceState == null) ask.launch(LOCAL_NETWORK) }
        setContent { if (!asking) App() }
    }

    /** Only debug builds declare the permission, because only they talk to a computer nearby. */
    private fun needsLocalNetwork(): Boolean {
        if (Build.VERSION.SDK_INT < 37 || checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) return false
        val declared = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
        return declared != null && LOCAL_NETWORK in declared
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPreviewFrom(intent)
    }

    private fun openPreviewFrom(intent: Intent) {
        intent.dataString?.takeIf { it.startsWith("panelark://preview") }?.let { previewLink = it }
    }
}

private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
