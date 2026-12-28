package com.panelark

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panelark.core.Node
import com.panelark.core.Platform
import com.panelark.core.Release
import com.panelark.core.Session
import com.panelark.core.Shown
import com.panelark.core.Theme
import com.panelark.core.Updates
import com.panelark.core.jsonOf
import com.panelark.core.text
import com.panelark.ui.Around
import com.panelark.ui.Draw
import com.panelark.ui.ItemRow
import com.panelark.ui.Kids
import com.panelark.ui.ListMessage
import com.panelark.ui.Look
import com.panelark.ui.Pen
import com.panelark.ui.Pictures
import com.panelark.ui.columns
import com.panelark.ui.down
import com.panelark.ui.dp
import com.panelark.ui.horizontal
import com.panelark.ui.inner
import com.panelark.ui.keys
import com.panelark.ui.rows
import kotlinx.serialization.json.JsonObject

@Composable
internal expect fun rememberPlatform(): Platform

/** Runs when the system asks to go back. */
@Composable
internal expect fun OnBack(enabled: Boolean, run: () -> Unit)

/**
 * The whole app, beginning at its start screen.
 *
 * @param modifier by default the screens keep clear of the status bar, the camera and the keyboard
 */
@Composable
public fun PanelarkApp(panelark: PanelarkClient, modifier: Modifier = Modifier.fillMaxSize(), dark: Boolean = isSystemInDarkTheme()) {
    Host(panelark, null, emptyMap(), modifier, dark)
}

/**
 * One screen from Panelark inside your own app.
 *
 * @param screen the screen id, shown in the editor
 * @param params values the screen needs, such as a product id
 */
@Composable
public fun PanelarkScreen(panelark: PanelarkClient, screen: String, params: Map<String, String> = emptyMap(), modifier: Modifier = Modifier.fillMaxSize(), dark: Boolean = isSystemInDarkTheme()) {
    key(screen, params) { Host(panelark, screen, params, modifier, dark) }
}

@Composable
private fun Host(client: PanelarkClient, only: String?, params: Map<String, String>, modifier: Modifier, dark: Boolean) {
    val platform = rememberPlatform()
    val scope = rememberCoroutineScope()
    val pictures = remember(client) { Pictures(platform, client.serverUrl) }
    val session = remember(client) {
        val setup = client.setup
        Session(
            scope, platform,
            Updates(platform, client.serverUrl, client.projectId, client.publicKey, client.previewToken, setup.components.keys, setup.listener),
            client.calls(setup.sources, platform), client.calls(setup.endpoints, platform), setup.natives,
            only, JsonObject(params.mapValues { jsonOf(it.value) }), live = client.previewToken != null, tell = setup.listener,
        )
    }
    LaunchedEffect(session) { session.start() }
    val shown by session.shown.collectAsState()
    OnBack(shown.stack.size > 1 || shown.sheet != null) { session.back() }

    val release = shown.release
    val look = remember(release?.theme, dark) { Look(release?.theme ?: Theme(emptyMap(), emptyMap(), 14.0), dark) }
    Box(modifier.background(look.background)) {
        if (release == null) Starting(shown.problem, look) { session.retry() } else Current(release, shown, session, look, pictures, client)
        shown.toast?.let {
            BasicText(it, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp, 24.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF18181B)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)).padding(16.dp, 13.dp).semantics { liveRegion = LiveRegionMode.Polite }, TextStyle(Color.White, 14.sp))
        }
        if (release != null && shown.problem != null) BasicText(shown.problem.orEmpty(), Modifier.align(Alignment.TopCenter).safeDrawingPadding().fillMaxWidth().background(look.danger).padding(12.dp), TextStyle(look.background, 13.sp))
    }
}

/** Seen only the first time an app opens, before any version is saved. */
@Composable
private fun Starting(problem: String?, look: Look, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        BasicText(problem ?: "Loading…", style = TextStyle(look.text, 16.sp, textAlign = TextAlign.Center))
        if (problem != null) BasicText("Try again", Modifier.clip(RoundedCornerShape(look.radius)).background(look.primary).clickable(role = Role.Button, onClick = retry).padding(24.dp, 15.dp), TextStyle(look.onPrimary, 16.sp, FontWeight.SemiBold))
    }
}

private val PINNED = setOf("topBar", "bottomTabs", "sheet")

@Composable
private fun Current(release: Release, shown: Shown, session: Session, look: Look, pictures: Pictures, client: PanelarkClient) {
    val entry = shown.top ?: return
    val screen = release.screens[entry.screen] ?: return
    val pen = Pen(session, entry, screen, look, pictures, client.setup.components, client.setup.listener)
    val root = screen.layout
    val saved = rememberSaveableStateHolder()
    fun of(type: String) = root.children.filter { it.type == type }

    Box(Modifier.fillMaxSize().background(look.color(root.style.text("background")) ?: look.background)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            of("topBar").forEach { Draw(it, entry.scope, pen, Around.Column) }
            Box(Modifier.weight(1f).fillMaxWidth()) { saved.SaveableStateProvider(entry.key) { key(entry.key) { Body(root, pen) } } }
            of("bottomTabs").forEach { Draw(it, entry.scope, pen, Around.Column) }
        }
        val sheet = shown.sheet?.let { id -> of("sheet").find { it.id == id } }
        if (sheet != null) BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable(remember { MutableInteractionSource() }, null) { session.closeSheet() }.semantics { contentDescription = "Close" })
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * .85f).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(look.background)
                    // Taps on the sheet itself must not reach the shade behind it.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .safeDrawingPadding().verticalScroll(rememberScrollState()),
            ) { Draw(sheet, entry.scope, pen, Around.Column) }
        }
    }
}

/** Long lists draw only the rows on the screen. That needs the list to be directly inside the page. */
@Composable
private fun Body(root: Node, pen: Pen) {
    val scope = pen.entry.scope
    val kids = root.children.filter { it.type !in PINNED }
    val s = root.style
    if (kids.none { it.type == "list" && it.repeat != null }) {
        val fills = kids.any { it.style.text("height") == "fill" || "weight" in it.style }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // A child that fills the height needs a page that does not scroll.
            val m = if (fills) Modifier.fillMaxSize() else Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            Column(m.inner(s), down(s), horizontal(s.text("align"))) { Kids(kids, scope, pen, s.text("align")) }
        }
        return
    }
    val gap = s.dp("gap") ?: 0.dp
    LazyColumn(Modifier.fillMaxSize().inner(s), rememberLazyListState(), horizontalAlignment = horizontal(s.text("align"))) {
        kids.forEachIndexed { index, n ->
            if (index > 0 && gap > 0.dp) item(key = "gap-${n.id}") { Box(Modifier.padding(top = gap)) }
            val rows = if (n.type == "list" && n.repeat != null && scope.passes(n.showIf)) rows(n, scope) else null
            if (rows.isNullOrEmpty()) {
                item(key = n.id) {
                    if (n.type == "list" && n.repeat != null) { if (scope.passes(n.showIf)) ListMessage(n, pen) } else Column(Modifier.fillMaxWidth(), horizontalAlignment = horizontal(s.text("align"))) { Draw(n, scope, pen, Around.Column) }
                }
            } else {
                val props = scope.resolve(n.props) as JsonObject
                val names = keys(rows, n.repeat?.key)
                val lines = rows.indices.chunked(columns(props))
                val space = n.style.dp("gap") ?: 0.dp
                val x = n.style.dp("paddingX") ?: n.style.dp("padding") ?: 0.dp
                val y = n.style.dp("paddingY") ?: n.style.dp("padding") ?: 0.dp
                items(lines.size, key = { "${n.id}/${names[lines[it].first()]}" }) { i ->
                    Box(Modifier.background(look(n, pen)).padding(start = x, end = x, top = if (i == 0) y else space, bottom = if (i == lines.lastIndex) y else 0.dp)) { ItemRow(lines[i].map { rows[it] }, n, props, scope, pen) }
                }
            }
        }
    }
}

private fun look(n: Node, pen: Pen): Color = pen.look.color(n.style.text("background")) ?: Color.Transparent
