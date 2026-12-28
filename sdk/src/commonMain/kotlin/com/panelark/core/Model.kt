package com.panelark.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The format version this library was made for. */
internal const val FORMAT = 1
private const val MAX_DEPTH = 48
internal val NOTHING = JsonObject(emptyMap())

internal val BUILT_IN = setOf(
    "column", "row", "stack", "scroll", "list", "card", "spacer", "text", "image", "icon", "divider", "badge",
    "button", "textField", "switch", "checkbox", "select", "topBar", "bottomTabs", "sheet",
)
private val FILLS = setOf("column", "row", "stack", "scroll", "list", "card", "image", "divider", "textField", "switch", "checkbox", "select", "topBar", "bottomTabs", "sheet")

internal class Node(
    val id: String,
    val type: String,
    val props: JsonObject,
    val style: JsonObject,
    val children: List<Node>,
    val repeat: Repeat?,
    val showIf: JsonObject?,
    val bind: String?,
    val onTap: List<JsonObject>,
    val onChange: List<JsonObject>,
    val fallback: Node?,
) {
    /** In a column these stretch across by default. */
    val fills get() = type in FILLS
}

internal class Repeat(val items: String, val name: String, val key: String?)
internal class DataRef(val source: String, val params: JsonObject, val loading: String?, val empty: String?, val error: String?)
internal class Screen(val id: String, val data: Map<String, DataRef>, val state: JsonObject, val layout: Node, val onOpen: List<JsonObject>)
internal class Theme(val light: Map<String, String>, val dark: Map<String, String>, val radius: Double)

internal class Release(val project: String, val version: Int, val isDraft: Boolean, val start: String, val theme: Theme, val screens: Map<String, Screen>, val samples: JsonObject = NOTHING)

private fun actions(on: JsonObject?, event: String) = on?.list(event)?.filterIsInstance<JsonObject>().orEmpty()

private fun strings(o: JsonObject?): Map<String, String> = o?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.let { k to it.content } }?.toMap().orEmpty()

internal fun parseNode(json: JsonElement?, depth: Int = 0): Node? {
    val o = json as? JsonObject ?: return null
    val type = o.text("type") ?: return null
    if (depth > MAX_DEPTH) return null
    return Node(
        id = o.text("id") ?: "$type-$depth",
        type = type,
        props = o.obj("props") ?: NOTHING,
        style = o.obj("style") ?: NOTHING,
        children = o.list("children")?.mapNotNull { parseNode(it, depth + 1) }.orEmpty(),
        repeat = o.obj("repeat")?.let { r -> r.text("items")?.let { Repeat(it, r.text("as") ?: "item", r.text("key")) } },
        showIf = o.obj("showIf"),
        bind = o.text("bind"),
        onTap = actions(o.obj("on"), "tap"),
        onChange = actions(o.obj("on"), "change"),
        fallback = parseNode(o["fallback"], depth + 1),
    )
}

private fun parseScreen(id: String, json: JsonElement): Screen? {
    val o = json as? JsonObject ?: return null
    val data = o.obj("data")?.mapNotNull { (name, v) ->
        val d = v as? JsonObject ?: return@mapNotNull null
        d.text("source")?.let { name to DataRef(it, d.obj("params") ?: NOTHING, d.text("loading"), d.text("empty"), d.text("error")) }
    }?.toMap().orEmpty()
    return Screen(id, data, o.obj("state") ?: NOTHING, parseNode(o["layout"]) ?: return null, actions(o.obj("on"), "screenOpen"))
}

/** Reads what the server signed. Parts it does not understand are left out, so the rest still shows. */
internal fun parseRelease(o: JsonObject): Release? {
    val app = o.obj("app") ?: return null
    val screens = o.obj("screens")?.mapNotNull { (id, s) -> parseScreen(id, s)?.let { id to it } }?.toMap().orEmpty()
    val start = app.text("start")?.takeIf { it in screens } ?: screens.keys.firstOrNull() ?: return null
    val theme = app.obj("theme")
    return Release(
        project = o.text("project") ?: return null,
        version = o.number("version")?.toInt() ?: return null,
        isDraft = o.flag("draft") == true,
        start = start,
        theme = Theme(strings(theme?.obj("colors")), strings(theme?.obj("dark")), theme?.number("radius") ?: 14.0),
        screens = screens,
        samples = o.obj("samples") ?: NOTHING,
    )
}
