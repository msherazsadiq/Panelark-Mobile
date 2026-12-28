package com.panelark.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panelark.PanelarkApp
import com.panelark.PanelarkClient

/** The link that is open now. The Android and iPhone apps set it when someone scans a preview code. */
var previewLink: String? by mutableStateOf(null)

/**
 * Shows your published screens, or a draft after a preview code is scanned.
 *
 * @param serverUrl differs on the iPhone simulator, which reaches your computer at localhost
 */
@Composable
fun App(serverUrl: String = PanelarkConfig.SERVER_URL) {
    val link = previewLink
    val client = remember(link) {
        try {
            if (link != null) preview(link)
            else if (PanelarkConfig.PROJECT_ID.isEmpty()) null
            else PanelarkClient(serverUrl, PanelarkConfig.PROJECT_ID, PanelarkConfig.PUBLIC_KEY) {
                demoData()
                onEvent { println("Panelark: $it") }
            }
        } catch (e: IllegalArgumentException) { println("Panelark: ${e.message}"); null }
    }
    if (client != null) PanelarkApp(client) else Connect(wrong = link != null)
}

/** Reads panelark://preview?server=…&token=…&key=… */
internal fun preview(link: String): PanelarkClient {
    val values = link.substringAfter('?', "").split('&').associate { it.substringBefore('=') to decode(it.substringAfter('=', "")) }
    fun need(name: String) = requireNotNull(values[name]?.takeIf { it.isNotEmpty() }) { "The preview link has no $name." }
    return PanelarkClient(need("server"), projectId = "preview", publicKey = need("key"), previewToken = need("token")) {
        onEvent { println("Panelark: $it") }
    }
}

internal fun decode(text: String): String {
    val out = mutableListOf<Byte>()
    var i = 0
    while (i < text.length) {
        val code = if (text[i] == '%' && i + 2 < text.length) text.substring(i + 1, i + 3).toIntOrNull(16) else null
        if (code != null) { out += code.toByte(); i += 3 } else { out += text[i].toString().encodeToByteArray().toList(); i++ }
    }
    return out.toByteArray().decodeToString()
}

@Composable
private fun Connect(wrong: Boolean) {
    val dark = isSystemInDarkTheme()
    val ink = if (dark) Color(0xFFF4F4F6) else Color(0xFF18181B)
    val paper = if (dark) Color(0xFF121214) else Color.White
    val quiet = if (dark) Color(0xFFA9A9B2) else Color(0xFF62626B)
    val shape = RoundedCornerShape(14.dp)
    var typed by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(paper).safeDrawingPadding().padding(28.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        BasicText("See your screens here", style = TextStyle(ink, 28.sp, FontWeight.Bold))
        BasicText("In the editor, press Preview and scan the code with this phone's camera. You can also paste the preview link.", style = TextStyle(quiet, 16.sp, lineHeight = 23.sp))
        BasicTextField(typed, { typed = it }, Modifier.fillMaxWidth(), textStyle = TextStyle(ink, 16.sp), singleLine = true, cursorBrush = SolidColor(ink), decorationBox = { inner ->
            Box(Modifier.border(1.dp, quiet, shape).padding(16.dp, 14.dp)) { if (typed.isEmpty()) BasicText("panelark://preview…", style = TextStyle(quiet, 16.sp)); inner() }
        })
        if (wrong) BasicText("That link does not work. Copy it again from the editor.", style = TextStyle(if (dark) Color(0xFFFF8A9A) else Color(0xFFC2293F), 14.sp))
        Box(Modifier.fillMaxWidth().clip(shape).background(ink).clickable(role = Role.Button) { if (typed.isNotBlank()) previewLink = typed.trim() }.padding(16.dp), Alignment.Center) { BasicText("Open preview", style = TextStyle(paper, 16.sp, FontWeight.SemiBold)) }
    }
}
