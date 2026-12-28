package com.panelark

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.panelark.core.HttpReply
import com.panelark.core.Platform
import com.panelark.core.verifyEcdsa
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberPlatform(): Platform {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidPlatform(context) }
}

@Composable
internal actual fun OnBack(enabled: Boolean, run: () -> Unit) = BackHandler(enabled, run)

private class AndroidPlatform(private val context: Context) : Platform {
    override val name = "android"
    override val appVersion: String = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (e: Exception) { null } ?: "0"

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply = withContext(Dispatchers.IO) { request(method, url, headers, body) }

    override fun isGenuine(bytes: ByteArray, signature: ByteArray, publicKey: ByteArray) = verifyEcdsa(bytes, signature, publicKey)

    private val folder get() = File(context.filesDir, "panelark").apply { mkdirs() }
    override suspend fun load(name: String): String? = withContext(Dispatchers.IO) { try { File(folder, name).takeIf { it.exists() }?.readText() } catch (e: IOException) { null } }

    // Written to a second file first, so a phone that turns off half way keeps the old version.
    override suspend fun save(name: String, text: String) = withContext(Dispatchers.IO) {
        try { val next = File(folder, "$name.new"); next.writeText(text); next.renameTo(File(folder, name)); Unit } catch (e: IOException) { }
    }

    override fun localNetworkHelp(): String? {
        val allowed = Build.VERSION.SDK_INT < 37 || context.applicationInfo.targetSdkVersion < 37 || context.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") == PackageManager.PERMISSION_GRANTED
        return if (allowed) null else "Android blocks apps from reaching computers nearby until you allow it. Turn on Nearby devices in this app's permissions."
    }

    override fun openUrl(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: ActivityNotFoundException) { throw IllegalStateException("No app on this phone can open it.") }
    }
}

internal fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.requestMethod = method
        c.useCaches = false
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        val status = c.responseCode
        val bytes = (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
        return HttpReply(status, bytes, c.getHeaderField("ETag"))
    } finally {
        c.disconnect()
    }
}
