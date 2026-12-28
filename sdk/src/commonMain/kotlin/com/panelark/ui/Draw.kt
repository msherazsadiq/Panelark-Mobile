package com.panelark.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.panelark.PanelarkEvent
import com.panelark.PanelarkNode
import com.panelark.core.BUILT_IN
import com.panelark.core.Data
import com.panelark.core.Entry
import com.panelark.core.Node
import com.panelark.core.Scope
import com.panelark.core.Screen
import com.panelark.core.Session
import com.panelark.core.asText
import com.panelark.core.flag
import com.panelark.core.jsonOf
import com.panelark.core.list
import com.panelark.core.number
import com.panelark.core.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Everything a component needs while it is drawn. */
internal class Pen(
    val session: Session,
    val entry: Entry,
    val screen: Screen,
    val look: Look,
    val pictures: Pictures,
    val own: Map<String, @Composable (PanelarkNode) -> Unit>,
    val tell: (PanelarkEvent) -> Unit,
)

internal enum class Around { Column, Row, Stack }

@Composable
internal fun ColumnScope.Kids(nodes: List<Node>, scope: Scope, pen: Pen, align: String?) {
    for (n in nodes) key(n.id) {
        val weight = n.style.number("weight")?.toFloat()?.takeIf { it > 0f }
        var m: Modifier = Modifier
        if (weight != null) m = m.weight(weight) else if (n.style.text("height") == "fill") m = m.weight(1f, fill = true)
        Draw(n, scope, pen, Around.Column, m.align(horizontal(align)))
    }
}

@Composable
internal fun RowScope.Kids(nodes: List<Node>, scope: Scope, pen: Pen, sideways: Boolean = false) {
    for (n in nodes) key(n.id) {
        val weight = n.style.number("weight")?.toFloat()?.takeIf { it > 0f } ?: if (n.style.text("width") == "fill") 1f else null
        Draw(n, scope, pen, Around.Row, if (weight != null && !sideways) Modifier.weight(weight) else Modifier)
    }
}

@Composable
internal fun BoxScope.Kids(nodes: List<Node>, scope: Scope, pen: Pen) {
    for (n in nodes) key(n.id) { Draw(n, scope, pen, Around.Stack, Modifier.align(position(n.style.text("position"))).offset(n.style.dp("x") ?: 0.dp, n.style.dp("y") ?: 0.dp)) }
}

@Composable
internal fun Draw(n: Node, scope: Scope, pen: Pen, around: Around, place: Modifier = Modifier) {
    if (!scope.passes(n.showIf)) return
    val own = pen.own[n.type]
    if (own == null && n.type !in BUILT_IN) {
        LaunchedEffect(n.type) { pen.tell(PanelarkEvent.UnknownComponent(n.type, pen.screen.id)) }
        n.fallback?.let { Draw(it, scope, pen, around, place) }
        return
    }
    val look = pen.look
    val s = n.style
    val props = scope.resolve(n.props) as JsonObject
    val item = if (scope === pen.entry.scope) null else scope
    val tap: (() -> Unit)? = if (n.onTap.isEmpty()) null else ({ pen.session.run(n.onTap, pen.entry.key, item) })
    val base = place.size(s, fillWidth = around == Around.Column && n.fills, inColumn = around == Around.Column)
    fun Modifier.tappable(role: Role? = Role.Button) = if (tap != null) clickable(role = role, onClick = tap) else this

    if (own != null) {
        Box(base.surface(s, look).inner(s)) { own(PanelarkNode(n.id, n.type, props) { tap?.invoke() }) }
        return
    }
    when (n.type) {
        "column", "card" -> Column(base.surface(s, look).tappable().inner(s), down(s), horizontal(s.text("align"))) { Kids(n.children, scope, pen, s.text("align")) }
        "row" -> Row(base.surface(s, look).tappable().inner(s), across(s), vertical(s.text("align"))) { Kids(n.children, scope, pen) }
        "stack" -> Box(base.defaultMinSize(minHeight = 40.dp).surface(s, look).tappable().inner(s)) { Kids(n.children, scope, pen) }
        "scroll" ->
            if (props.text("direction") == "horizontal") Row(base.surface(s, look).horizontalScroll(rememberScrollState()).inner(s), across(s), vertical(s.text("align"))) { Kids(n.children, scope, pen, sideways = true) }
            // Without a height it would scroll inside a page that already scrolls, which Compose does not allow.
            else Column((if ("height" in s) base.surface(s, look).verticalScroll(rememberScrollState()) else base.surface(s, look)).inner(s), down(s), horizontal(s.text("align"))) { Kids(n.children, scope, pen, s.text("align")) }
        "list" -> Items(n, props, scope, pen, base.surface(s, look).inner(s))
        "spacer" -> (props.number("size")?.toFloat() ?: 16f).dp.let { Spacer(if (around == Around.Row) place.width(it) else place.height(it)) }
        "text" -> {
            val lines = props.number("maxLines")?.toInt()?.takeIf { it > 0 } ?: Int.MAX_VALUE
            val variant = props.text("variant")
            BasicText(props["text"].asText(), base.surface(s, look).tappable().inner(s).then(if (variant == "display" || variant == "heading") Modifier.semantics { heading() } else Modifier), textStyle(variant, s, look), overflow = TextOverflow.Ellipsis, maxLines = lines)
        }
        "image" -> {
            val m = if ("height" in s) base else base.heightIn(min = 80.dp)
            Picture(props["src"].asText(), props["alt"].asText().ifEmpty { null }, props.text("fit") != "contain", pen.pictures, m.surface(s, look).tappable().inner(s))
        }
        "icon" -> Box(base.surface(s, look).tappable().inner(s)) { LineIcon(props["name"].asText(), (props.number("size")?.toFloat() ?: 24f).dp, look.color(s.text("color")) ?: look.text) }
        "divider" -> Box(base.height(1.dp).background(look.color(s.text("color")) ?: look.line))
        "badge" -> {
            val (back, front) = when (props.text("tone")) { "neutral" -> look.surface to look.text; "success" -> look.success to look.background; "danger" -> look.danger to look.background; else -> look.primary to look.onPrimary }
            BasicText(props["text"].asText(), base.surface(s, look, 99.dp, back).inner(s, 10.dp, 3.dp), TextStyle(look.color(s.text("color")) ?: front, 12.sp, FontWeight.SemiBold), maxLines = 1)
        }
        "button" -> {
            val filled = props.text("variant").let { it == null || it == "filled" }
            val plain = props.text("variant") == "text"
            val front = look.color(s.text("color")) ?: if (filled) look.onPrimary else look.text
            val sending = pen.entry.sending
            Row(
                base.defaultMinSize(minHeight = if (plain) 48.dp else 50.dp).alpha(if (sending) .55f else 1f)
                    .surface(s, look, look.radius, if (filled) look.primary else null, if (props.text("variant") == "outlined") BorderStroke(1.5.dp, look.line) else null)
                    .clickable(enabled = !sending, role = Role.Button) { tap?.invoke() }.inner(s, 20.dp, 0.dp),
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                props.text("icon")?.takeIf { it.isNotEmpty() }?.let { LineIcon(it, 20.dp, front) }
                BasicText(props["text"].asText(), style = TextStyle(front, (s.number("fontSize")?.toFloat() ?: 16f).sp, FontWeight.SemiBold))
            }
        }
        "textField" -> Field(n, props, scope, pen, base.surface(s, look).inner(s))
        "switch", "checkbox" -> Toggle(n, props, scope, pen, base.surface(s, look), s)
        "select" -> Select(n, props, scope, pen, base.surface(s, look).inner(s))
        "topBar" -> Row(base.surface(s, look, background = look.background).inner(s, 20.dp, 0.dp).heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val front = look.color(s.text("color")) ?: look.text
            if (props.flag("showBack") == true) Box(Modifier.offset((-12).dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button) { pen.session.back() }.semantics { contentDescription = "Back" }, Alignment.Center) { LineIcon("back", iconSize, front) }
            BasicText(props["title"].asText(), (if (props.flag("showBack") == true) Modifier.offset((-20).dp) else Modifier).semantics { heading() }, TextStyle(front, 20.sp, FontWeight.Bold), overflow = TextOverflow.Ellipsis, maxLines = 1)
        }
        "bottomTabs" -> Column(base.surface(s, look, background = look.background)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(look.line))
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                props.list("items")?.filterIsInstance<JsonObject>()?.forEach { t ->
                    val to = t.text("to").orEmpty()
                    val on = to == pen.screen.id
                    val front = if (on) look.text else look.quiet
                    Column(Modifier.weight(1f).selectable(on, role = Role.Tab) { pen.session.openTab(to) }.padding(4.dp, 9.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                        LineIcon(t.text("icon") ?: "star", iconSize, front)
                        BasicText(t["label"].asText(), style = TextStyle(front, 12.sp, if (on) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
                    }
                }
            }
        }
        "sheet" -> Column(base.surface(s, look, background = look.background).inner(s), down(s), horizontal(s.text("align"))) {
            props["title"].asText().takeIf { it.isNotEmpty() }?.let { BasicText(it, Modifier.semantics { heading() }, TextStyle(look.text, 18.sp, FontWeight.Bold)) }
            Kids(n.children, scope, pen, s.text("align"))
        }
    }
}

/** What a list shows: its rows, or null while loading or after an error. */
internal fun rows(n: Node, scope: Scope): List<JsonElement?>? {
    val repeat = n.repeat ?: return listOf(null)
    return (scope.read(repeat.items) as? JsonArray)?.toList()
}

internal fun dataOf(n: Node): String? = n.repeat?.items?.split('.')?.takeIf { it.first() == "data" }?.getOrNull(1)
internal fun columns(props: JsonObject) = (props.number("columns")?.toInt() ?: 1).coerceIn(1, 3)

/** Keys have to differ, or Compose stops. A repeated id gets its place in the list instead. */
internal fun keys(rows: List<JsonElement?>, name: String?): List<String> {
    val seen = mutableSetOf<String>()
    return rows.mapIndexed { i, row -> ((row as? JsonObject)?.get(name ?: "id").asText()).takeIf { it.isNotEmpty() && seen.add(it) } ?: "#$i" }
}

@Composable
private fun Items(n: Node, props: JsonObject, scope: Scope, pen: Pen, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(n.style.dp("gap") ?: 0.dp)) {
        val rows = rows(n, scope)
        if (rows.isNullOrEmpty()) { ListMessage(n, pen); return@Column }
        val names = keys(rows, n.repeat?.key)
        rows.indices.chunked(columns(props)).forEach { line -> key(names[line.first()]) { ItemRow(line.map { rows[it] }, n, props, scope, pen) } }
    }
}

@Composable
internal fun ItemRow(items: List<JsonElement?>, n: Node, props: JsonObject, scope: Scope, pen: Pen) {
    val count = columns(props)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(n.style.dp("gap") ?: 0.dp)) {
        items.forEach { row -> Column(Modifier.weight(1f)) { Kids(n.children, if (row == null) scope else scope.with(n.repeat?.name ?: "item", row), pen, null) } }
        repeat(count - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
internal fun ListMessage(n: Node, pen: Pen) {
    val name = dataOf(n)
    val ref = pen.screen.data[name]
    when (pen.entry.data[name]) {
        Data.Loading -> Message(ref?.loading ?: "Loading…", pen)
        Data.Failed -> Message(ref?.error ?: "This could not be loaded.", pen, retry = { pen.session.load(pen.entry.key, setOfNotNull(name)) })
        else -> Message(ref?.empty ?: "Nothing here yet.", pen)
    }
}

@Composable
internal fun Message(text: String, pen: Pen, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        BasicText(text, style = TextStyle(pen.look.quiet, 15.sp))
        if (retry != null) BasicText("Try again", Modifier.clip(RoundedCornerShape(pen.look.radius)).border(1.dp, pen.look.line, RoundedCornerShape(pen.look.radius)).clickable(role = Role.Button, onClick = retry).padding(20.dp, 13.dp), TextStyle(pen.look.text, 15.sp, FontWeight.SemiBold))
    }
}

/** Saves a new value, then runs the "change" actions with it. */
private fun change(n: Node, scope: Scope, pen: Pen, value: JsonElement) {
    n.bind?.let { pen.session.setState(pen.entry.key, it, value) }
    if (n.onChange.isNotEmpty()) pen.session.run(n.onChange, pen.entry.key, if (scope === pen.entry.scope) null else scope)
}

@Composable
private fun Field(n: Node, props: JsonObject, scope: Scope, pen: Pen, modifier: Modifier) {
    val look = pen.look
    val saved = n.bind?.let { scope.read("state.$it") }.asText()
    // The field keeps its own copy, so fast typing never waits for the screen to redraw.
    var typed by remember { mutableStateOf(saved) }
    LaunchedEffect(saved) { if (saved != typed) typed = saved }
    val kind = props.text("kind")
    val label = props["label"].asText()
    val hint = props["placeholder"].asText()
    val shape = RoundedCornerShape(minOf(look.radius, 14.dp))
    val words = TextStyle(look.text, 16.sp)
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) BasicText(label, style = TextStyle(look.quiet, 13.sp, FontWeight.Medium))
        BasicTextField(
            value = typed,
            onValueChange = { typed = it; change(n, scope, pen, jsonOf(it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label.ifEmpty { hint } },
            textStyle = words,
            singleLine = kind != "multiline",
            minLines = if (kind == "multiline") 3 else 1,
            keyboardOptions = KeyboardOptions(keyboardType = when (kind) { "email" -> KeyboardType.Email; "password" -> KeyboardType.Password; "number" -> KeyboardType.Decimal; else -> KeyboardType.Text }),
            visualTransformation = if (kind == "password") PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = SolidColor(look.text),
            decorationBox = { inner ->
                Box(Modifier.clip(shape).background(look.surface).border(1.dp, look.line, shape).padding(14.dp, 13.dp)) {
                    if (typed.isEmpty() && hint.isNotEmpty()) BasicText(hint, style = words.copy(color = look.quiet))
                    inner()
                }
            },
        )
    }
}

@Composable
private fun Toggle(n: Node, props: JsonObject, scope: Scope, pen: Pen, modifier: Modifier, s: JsonObject) {
    val look = pen.look
    val on = (n.bind?.let { scope.read("state.$it") } as? JsonPrimitive)?.booleanOrNull == true
    val isSwitch = n.type == "switch"
    val mark: @Composable () -> Unit = {
        if (isSwitch) Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(if (on) look.primary else look.line).padding(3.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) look.onPrimary else look.background)) }
        else Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(if (on) look.primary else Color.Transparent).border(2.dp, if (on) look.primary else look.quiet, RoundedCornerShape(7.dp)), Alignment.Center) { if (on) LineIcon("check", 16.dp, look.onPrimary, width = 3f) }
    }
    Row(modifier.toggleable(on, role = if (isSwitch) Role.Switch else Role.Checkbox) { change(n, scope, pen, jsonOf(it)) }.inner(s).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (!isSwitch) mark()
        BasicText(props["label"].asText(), if (isSwitch) Modifier.weight(1f) else Modifier, TextStyle(look.text, 15.sp))
        if (isSwitch) mark()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Select(n: Node, props: JsonObject, scope: Scope, pen: Pen, modifier: Modifier) {
    val look = pen.look
    val chosen = n.bind?.let { scope.read("state.$it") }.asText()
    val label = props["label"].asText()
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        if (label.isNotEmpty()) BasicText(label, style = TextStyle(look.quiet, 13.sp, FontWeight.Medium))
        FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            props.list("options")?.forEach { o ->
                val text = o.asText()
                val on = text == chosen
                BasicText(text, Modifier.clip(CircleShape).background(if (on) look.primary else look.surface).selectable(on, role = Role.RadioButton) { change(n, scope, pen, jsonOf(text)) }.padding(16.dp, 13.dp), TextStyle(if (on) look.onPrimary else look.text, 14.sp, FontWeight.Medium))
            }
        }
    }
}
