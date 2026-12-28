package com.panelark

import androidx.compose.runtime.Composable
import com.panelark.core.Call
import com.panelark.core.HttpReply
import com.panelark.core.Platform
import com.panelark.core.asText
import com.panelark.core.checkAddress
import com.panelark.core.encode
import com.panelark.core.json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/**
 * Connects an app to a Panelark project. Make one and keep it for as long as the app runs.
 *
 * @param serverUrl the address of your Panelark server
 * @param projectId from the project page
 * @param publicKey from the project page. Every published version is checked with it.
 * @param dataBaseUrl the address of your own backend, used by `get`, `post` and the others
 * @param authHeader called before each request to your backend, for example `{ "Bearer $token" }`. It is never sent to Panelark.
 * @param previewToken shows the draft and follows edits. For testing only.
 */
public class PanelarkClient(
    serverUrl: String,
    public val projectId: String,
    internal val publicKey: String,
    dataBaseUrl: String? = null,
    private val authHeader: suspend () -> String? = { null },
    internal val previewToken: String? = null,
    setup: PanelarkSetup.() -> Unit = {},
) {
    internal val serverUrl: String = checkAddress("serverUrl", serverUrl)
    private val dataBaseUrl: String? = dataBaseUrl?.let { checkAddress("dataBaseUrl", it) }
    internal val setup: PanelarkSetup = PanelarkSetup().apply(setup)

    internal fun calls(from: Map<String, DataSource>, platform: Platform): Map<String, Call> = from.mapValues { (name, s) -> { values -> run(name, s, values, platform) } }

    private suspend fun run(name: String, source: DataSource, values: JsonObject, platform: Platform): JsonElement = when (source) {
        is DataSource.Custom -> source.load(values)
        is DataSource.Request -> {
            val base = requireNotNull(dataBaseUrl) { "\"$name\" needs dataBaseUrl in PanelarkClient." }
            val left = values.toMutableMap()
            val path = Regex("""\{(\w+)\}""").replace(source.path) { m -> encode(left.remove(m.groupValues[1]).asText()) }
            val sendsBody = source.method != "GET" && source.method != "DELETE"
            val query = if (sendsBody || left.isEmpty()) "" else left.entries.joinToString("&", if ('?' in path) "&" else "?") { "${encode(it.key)}=${encode(it.value.asText())}" }
            val headers = buildMap {
                put("Accept", "application/json")
                if (sendsBody) put("Content-Type", "application/json")
                authHeader()?.let { put("Authorization", it) }
            }
            val reply: HttpReply = platform.http(source.method, base + "/" + path.trimStart('/') + query, headers, if (sendsBody) JsonObject(left).toString().encodeToByteArray() else null)
            if (reply.status !in 200..299) throw PanelarkDataException("${source.method} $path answered with status ${reply.status}.")
            val text = reply.body.decodeToString()
            if (text.isBlank()) JsonNull else try { json.parseToJsonElement(text) } catch (e: Exception) { throw PanelarkDataException("${source.method} $path did not answer with JSON.") }
        }
    }
}

public class PanelarkDataException(message: String) : Exception(message)

/** Where a named source or endpoint goes. */
public sealed class DataSource {
    internal class Request(val method: String, val path: String) : DataSource()
    internal class Custom(val load: suspend (JsonObject) -> JsonElement) : DataSource()
}

/** Names what screens are allowed to use. A screen can only use names listed here, never an address of its own. */
public class PanelarkSetup internal constructor() {
    internal val sources = mutableMapOf<String, DataSource>()
    internal val endpoints = mutableMapOf<String, DataSource>()
    internal val natives = mutableMapOf<String, suspend (JsonObject) -> Unit>()
    internal val components = mutableMapOf<String, @Composable (PanelarkNode) -> Unit>()
    internal var listener: (PanelarkEvent) -> Unit = {}

    /** Data that screens can show. */
    public fun source(name: String, from: DataSource) { sources[name] = from }

    /** Somewhere that forms can send to. */
    public fun endpoint(name: String, to: DataSource) { endpoints[name] = to }

    /** A function of your app that a button can call. */
    public fun native(name: String, run: suspend (args: JsonObject) -> Unit) { natives[name] = run }

    /** A component of your own, such as a map. */
    public fun component(name: String, draw: @Composable (PanelarkNode) -> Unit) { components[name] = draw }

    /** Hears about updates and problems, for your logs. */
    public fun onEvent(listener: (PanelarkEvent) -> Unit) { this.listener = listener }

    /** `{name}` in a path is filled from the values the screen sends. For GET and DELETE the rest go in the address. */
    public fun get(path: String): DataSource = DataSource.Request("GET", path)
    public fun post(path: String): DataSource = DataSource.Request("POST", path)
    public fun put(path: String): DataSource = DataSource.Request("PUT", path)
    public fun patch(path: String): DataSource = DataSource.Request("PATCH", path)
    public fun delete(path: String): DataSource = DataSource.Request("DELETE", path)

    /** Always answers with the same JSON. Useful before your API is ready, and in tests. */
    public fun sample(jsonText: String): DataSource { val value = json.parseToJsonElement(jsonText); return DataSource.Custom { value } }

    /** Your own code, for example a database or an existing repository class. */
    public fun load(run: suspend (values: JsonObject) -> JsonElement): DataSource = DataSource.Custom(run)
}

/** Something worth knowing about, for your logs. None of these stop the app. */
public sealed interface PanelarkEvent {
    /** A new version was checked and saved. */
    public data class Updated(val version: Int) : PanelarkEvent
    /** A version was refused. The last good one stays. */
    public data class UpdateRefused(val reason: String) : PanelarkEvent
    /** A source or endpoint did not answer. */
    public data class DataFailed(val name: String, val reason: String) : PanelarkEvent
    /** A screen uses a component this app does not have. Its fallback was drawn, or it was left out. */
    public data class UnknownComponent(val type: String, val screen: String) : PanelarkEvent
    /** A button has an action this app does not know. It was skipped. */
    public data class UnknownAction(val action: String, val screen: String) : PanelarkEvent
    /** A link or one of your own functions failed. */
    public data class ActionFailed(val action: String, val reason: String) : PanelarkEvent
}

/** What one of your own components receives. */
public class PanelarkNode internal constructor(
    public val id: String,
    public val type: String,
    /** Settings, with every `{{ }}` already filled. */
    public val props: JsonObject,
    private val tap: () -> Unit,
) {
    public fun text(name: String): String? = props[name]?.asText()
    public fun number(name: String): Double? = props[name].asText().toDoubleOrNull()
    /** Runs the actions the designer gave this component. */
    public fun onTap() { tap() }
}
