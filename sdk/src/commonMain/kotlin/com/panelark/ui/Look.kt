package com.panelark.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panelark.core.Theme
import com.panelark.core.flag
import com.panelark.core.number
import com.panelark.core.text
import kotlinx.serialization.json.JsonObject

/** The project's colors for light or dark. */
internal class Look(theme: Theme, dark: Boolean) {
    private val colors = if (dark) theme.light + theme.dark else theme.light
    val radius: Dp = theme.radius.dp

    fun color(value: String?): Color? = when {
        value == null -> null
        value.startsWith("$") -> parse(colors[value.drop(1)] ?: BASE[value.drop(1)])
        else -> parse(value)
    }

    val text get() = named("text")
    val quiet get() = named("quiet")
    val line get() = named("line")
    val surface get() = named("surface")
    val background get() = named("background")
    val primary get() = named("primary")
    val onPrimary get() = named("onPrimary")
    val success get() = named("success")
    val danger get() = named("danger")
    private fun named(name: String) = color("$$name") ?: Color.Gray

    companion object {
        // Used only when a theme leaves a color out.
        private val BASE = mapOf(
            "primary" to "#18181B", "onPrimary" to "#FFFFFF", "background" to "#FFFFFF", "surface" to "#F4F4F6",
            "text" to "#18181B", "quiet" to "#62626B", "line" to "#E2E2E6", "danger" to "#C2293F", "success" to "#1E6446",
        )

        /** Reads #RRGGBB and #RRGGBBAA. */
        fun parse(hex: String?): Color? {
            val h = hex?.removePrefix("#") ?: return null
            val n = h.toLongOrNull(16) ?: return null
            return when (h.length) {
                6 -> Color(0xFF000000L or n)
                8 -> Color((n shr 8) or ((n and 0xFF) shl 24))
                else -> null
            }
        }
    }
}

internal fun JsonObject.dp(name: String): Dp? = number(name)?.toFloat()?.dp

internal fun textStyle(variant: String?, style: JsonObject, look: Look): TextStyle {
    val (size, weight, line) = when (variant) {
        "display" -> Triple(34f, 700, 1.12f)
        "heading" -> Triple(24f, 700, 1.2f)
        "title" -> Triple(16f, 600, 1.35f)
        "caption" -> Triple(13f, 400, 1.4f)
        else -> Triple(15f, 400, 1.45f)
    }
    val real = style.number("fontSize")?.toFloat() ?: size
    return TextStyle(
        color = look.color(style.text("color")) ?: look.text,
        fontSize = real.sp,
        fontWeight = when (style.text("fontWeight")) { "regular" -> FontWeight.Normal; "medium" -> FontWeight.Medium; "bold" -> FontWeight.Bold; else -> FontWeight(weight) },
        lineHeight = (real * line).sp,
        letterSpacing = if (size > 20f) (-0.02f * real).sp else 0.sp,
        textAlign = when (style.text("textAlign")) { "center" -> TextAlign.Center; "end" -> TextAlign.End; else -> TextAlign.Start },
    )
}

internal fun horizontal(align: String?): Alignment.Horizontal = when (align) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }
internal fun vertical(align: String?): Alignment.Vertical = when (align) { "start" -> Alignment.Top; "end" -> Alignment.Bottom; else -> Alignment.CenterVertically }

internal fun down(style: JsonObject): Arrangement.Vertical {
    val gap = style.dp("gap") ?: 0.dp
    return when (style.text("justify")) {
        "between" -> Arrangement.SpaceBetween
        "center" -> Arrangement.spacedBy(gap, Alignment.CenterVertically)
        "end" -> Arrangement.spacedBy(gap, Alignment.Bottom)
        else -> Arrangement.spacedBy(gap)
    }
}

internal fun across(style: JsonObject): Arrangement.Horizontal {
    val gap = style.dp("gap") ?: 0.dp
    return when (style.text("justify")) {
        "between" -> Arrangement.SpaceBetween
        "center" -> Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
        "end" -> Arrangement.spacedBy(gap, Alignment.End)
        else -> Arrangement.spacedBy(gap)
    }
}

internal fun Modifier.size(style: JsonObject, fillWidth: Boolean, inColumn: Boolean): Modifier {
    var m = this
    val width = style.dp("width")
    m = when {
        width != null -> m.width(width)
        style.text("width") == "fill" || (style.text("width") == null && fillWidth) -> m.fillMaxWidth()
        else -> m
    }
    val height = style.dp("height")
    if (height != null) m = m.height(height) else if (style.text("height") == "fill" && !inColumn) m = m.fillMaxHeight()
    return m
}

/** Shadow, corners, background and border. Padding comes after these and after the tap area. */
internal fun Modifier.surface(style: JsonObject, look: Look, radius: Dp = 0.dp, background: Color? = null, border: BorderStroke? = null): Modifier {
    val shape = RoundedCornerShape(style.dp("radius") ?: radius)
    var m = this
    if (style.flag("shadow") == true) m = m.shadow(4.dp, shape)
    m = m.clip(shape)
    (look.color(style.text("background")) ?: background)?.let { m = m.background(it) }
    val line = if ("borderColor" in style || "borderWidth" in style) BorderStroke(style.dp("borderWidth") ?: 1.dp, look.color(style.text("borderColor")) ?: look.line) else border
    if (line != null && line.width > 0.dp) m = m.border(line, shape)
    return m
}

internal fun Modifier.inner(style: JsonObject, x: Dp = 0.dp, y: Dp = 0.dp): Modifier =
    padding(horizontal = (style.dp("paddingX") ?: style.dp("padding") ?: x).coerceAtLeast(0.dp), vertical = (style.dp("paddingY") ?: style.dp("padding") ?: y).coerceAtLeast(0.dp))

internal fun position(name: String?): Alignment = when (name) {
    "topCenter" -> Alignment.TopCenter
    "topEnd" -> Alignment.TopEnd
    "centerStart" -> Alignment.CenterStart
    "center" -> Alignment.Center
    "centerEnd" -> Alignment.CenterEnd
    "bottomStart" -> Alignment.BottomStart
    "bottomCenter" -> Alignment.BottomCenter
    "bottomEnd" -> Alignment.BottomEnd
    else -> Alignment.TopStart
}
