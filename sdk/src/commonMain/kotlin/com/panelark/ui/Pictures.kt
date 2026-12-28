package com.panelark.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.panelark.core.Platform
import com.panelark.core.encode
import kotlinx.coroutines.CancellationException

/** Turns a JPEG, PNG or WebP into something Compose can draw. Large pictures are made smaller first. */
internal expect fun decodePicture(bytes: ByteArray): ImageBitmap?

/** Keeps the pictures used most recently, up to about 48 MB. */
internal class Pictures(private val platform: Platform, private val serverUrl: String) {
    private val kept = LinkedHashMap<String, ImageBitmap>()
    private var size = 0L

    fun address(src: String): String? = when {
        src.startsWith("asset:") -> "$serverUrl/v1/assets/${encode(src.removePrefix("asset:"))}"
        src.startsWith("https://") -> src
        // Only for a server on the same network, such as the one on your computer.
        src.startsWith("http://") && src.startsWith("$serverUrl/") -> src
        else -> null
    }

    fun ready(src: String): ImageBitmap? = kept.remove(src)?.also { kept[src] = it }

    suspend fun load(src: String): ImageBitmap? {
        ready(src)?.let { return it }
        val reply = platform.http("GET", address(src) ?: return null, emptyMap(), null)
        if (reply.status != 200) return null
        val picture = decodePicture(reply.body) ?: return null
        if (kept.put(src, picture) == null) size += picture.bytes()
        while (size > 48_000_000 && kept.size > 1) {
            val oldest = kept.keys.first()
            size -= kept.remove(oldest)!!.bytes()
        }
        return picture
    }

    private fun ImageBitmap.bytes() = width * height * 4L
}

@Composable
internal fun Picture(src: String, description: String?, cover: Boolean, pictures: Pictures, modifier: Modifier) {
    var picture by remember(src) { mutableStateOf(pictures.ready(src)) }
    LaunchedEffect(src) {
        if (picture == null && src.isNotEmpty()) picture = try { pictures.load(src) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }
    Box(modifier) {
        picture?.let { Image(it, description, Modifier.fillMaxSize(), contentScale = if (cover) ContentScale.Crop else ContentScale.Fit) }
    }
}

@Composable
internal fun LineIcon(name: String, size: Dp, color: Color, modifier: Modifier = Modifier, width: Float = 2f) {
    val data = iconPaths[name] ?: return
    val path = remember(data) { PathParser().parsePathString(data).toPath() }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

internal val iconSize = 24.dp
