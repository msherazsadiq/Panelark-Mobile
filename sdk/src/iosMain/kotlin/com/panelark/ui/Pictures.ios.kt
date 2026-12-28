package com.panelark.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

internal actual fun decodePicture(bytes: ByteArray): ImageBitmap? = try { Image.makeFromEncoded(bytes).toComposeImageBitmap() } catch (e: Exception) { null }
