package com.panelark.core

import com.panelark.PanelarkEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal sealed interface Data {
    data object Loading : Data
    data class Ready(val value: JsonElement) : Data
    data object Failed : Data
}

/** One open screen, with what people typed and what it loaded. */
internal data class Entry(val key: Int, val screen: String, val params: JsonObject, val state: JsonObject, val data: Map<String, Data> = emptyMap(), val sending: Boolean = false) {
    val scope: Scope by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Scope(mapOf("params" to params, "state" to state, "data" to JsonObject(data.mapValues { (it.value as? Data.Ready)?.value ?: JsonNull })))
    }
}

internal data class Shown(val release: Release? = null, val stack: List<Entry> = emptyList(), val sheet: String? = null, val toast: String? = null, val problem: String? = null) {
    val top get() = stack.lastOrNull()
    val screen get() = top?.let { release?.screens?.get(it.screen) }
}

internal typealias Call = suspend (JsonObject) -> JsonElement

/** Runs the app: navigation, state, data and actions. It has no drawing code, so it can be tested alone. */
internal class Session(
    private val scope: CoroutineScope,
    private val platform: Platform,
    private val updates: Updates,
    private val sources: Map<String, Call>,
    private val endpoints: Map<String, Call>,
    private val natives: Map<String, suspend (JsonObject) -> Unit>,
    private val only: String? = null,
    private val onlyParams: JsonObject = NOTHING,
    private val live: Boolean = false,
    private val tell: (PanelarkEvent) -> Unit = {},
) {
    private val _shown = MutableStateFlow(Shown())
    val shown: StateFlow<Shown> = _shown.asStateFlow()
    private var keys = 0
    private var touched = false
    private var toasts = 0

    /** Shows the saved version at once, then looks for a newer one. */
    suspend fun start() {
        updates.saved()?.let(::show)
        do {
            when (val r = updates.fetch()) {
                // Someone who has already started using the app is not interrupted. They get the new version next time.
                is Fetched.New -> if (live) follow(r.release) else if (!touched || _shown.value.release == null) show(r.release)
                is Fetched.Failed -> if (_shown.value.release == null || live) _shown.update { it.copy(problem = r.reason) }
                Fetched.Same -> if (live) _shown.update { it.copy(problem = null) }
            }
            if (live) delay(1000)
        } while (live)
    }

    fun retry() { scope.launch { _shown.update { it.copy(problem = null) }; start() } }

    private fun show(release: Release) {
        val first = only ?: release.start
        if (first !in release.screens) { _shown.update { it.copy(problem = "There is no screen called \"$first\" in this project.") }; return }
        _shown.value = Shown(release)
        open(first, onlyParams, replace = true)
    }

    /** While previewing, stay on the same screen and keep what was typed. */
    private fun follow(release: Release) {
        val now = _shown.value
        if (now.release == null) { show(release); return }
        val stack = now.stack.filter { it.screen in release.screens }.map { it.copy(state = JsonObject((release.screens[it.screen]!!.state) + it.state.filterKeys { k -> k in release.screens[it.screen]!!.state })) }
        if (stack.isEmpty()) { show(release); return }
        _shown.value = now.copy(release = release, stack = stack, problem = null)
        stack.last().let { top -> load(top.key, release.screens[top.screen]!!.data.keys.filter { it !in top.data }.toSet()) }
    }

    private fun open(id: String, params: JsonObject, replace: Boolean = false) {
        val screen = _shown.value.release?.screens?.get(id) ?: return
        val entry = Entry(++keys, id, params, screen.state, screen.data.mapValues { Data.Loading })
        _shown.update { it.copy(stack = if (replace) listOf(entry) else it.stack + entry, sheet = null) }
        load(entry.key, screen.data.keys)
        if (screen.onOpen.isNotEmpty()) scope.launch { perform(screen.onOpen, entry.key, null) }
    }

    /** True when there was a screen to go back to. */
    fun back(): Boolean {
        val now = _shown.value
        if (now.sheet != null) { closeSheet(); return true }
        if (now.stack.size < 2) return false
        _shown.update { it.copy(stack = it.stack.dropLast(1)) }
        return true
    }

    fun closeSheet() = _shown.update { it.copy(sheet = null) }
    private fun change(key: Int, run: (Entry) -> Entry) = _shown.update { s -> s.copy(stack = s.stack.map { if (it.key == key) run(it) else it }) }

    fun load(key: Int, names: Set<String>) {
        if (names.isEmpty()) return
        val entry = _shown.value.stack.find { it.key == key } ?: return
        val screen = _shown.value.release?.screens?.get(entry.screen) ?: return
        change(key) { e -> e.copy(data = e.data + names.filter { e.data[it] !is Data.Ready }.associateWith { Data.Loading }) }
        scope.launch {
            names.map { name ->
                async {
                    val ref = screen.data[name] ?: return@async
                    val release = _shown.value.release
                    // A preview brings its own example data, for sources the app does not have.
                    val call = sources[ref.source] ?: release?.samples?.get(ref.source)?.takeIf { release.isDraft }?.let { sample -> { _: JsonObject -> sample } }
                    val result = try {
                        if (call == null) { tell(PanelarkEvent.DataFailed(ref.source, "This app has no source called \"${ref.source}\". Register it in PanelarkClient.")); Data.Failed }
                        else Data.Ready(call(entry.scope.resolve(ref.params) as JsonObject))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        tell(PanelarkEvent.DataFailed(ref.source, e.message ?: "Unknown error")); Data.Failed
                    }
                    // A reload that fails keeps showing what is already there.
                    change(key) { e -> if (result == Data.Failed && e.data[name] is Data.Ready) e else e.copy(data = e.data + (name to result)) }
                }
            }.awaitAll()
        }
    }

    fun setState(key: Int, name: String, value: JsonElement) { touched = true; change(key) { it.copy(state = JsonObject(it.state + (name to value))) } }

    /** Runs actions from a tap or a change. `item` is the scope inside a list. */
    fun run(actions: List<JsonObject>, key: Int, item: Scope? = null) { touched = true; if (actions.isNotEmpty()) scope.launch { perform(actions, key, item) } }

    fun openTab(id: String) { touched = true; if (_shown.value.top?.screen != id && _shown.value.release?.screens?.containsKey(id) == true) open(id, NOTHING, replace = true) }

    private suspend fun perform(actions: List<JsonObject>, key: Int, item: Scope?) {
        for (a in actions) {
            val entry = _shown.value.stack.find { it.key == key } ?: return
            // Inside a list the item stays the same, but state may have changed since the tap.
            val look = item ?: entry.scope
            fun value(name: String) = look.resolve(a[name])
            fun values(name: String) = value(name) as? JsonObject ?: NOTHING
            when (val what = a.text("do")) {
                "navigate" -> a.text("to")?.let { if (_shown.value.release?.screens?.containsKey(it) == true) open(it, values("params")) }
                "back" -> back()
                "setState" -> a.text("name")?.let { setState(key, it, value("value")) }
                "submit" -> submit(a, key, entry, look, item)
                "refresh" -> load(key, a.text("data")?.let { setOf(it) } ?: entry.data.keys)
                "openSheet" -> _shown.update { it.copy(sheet = a.text("sheet")) }
                "closeSheet" -> closeSheet()
                "openUrl" -> value("url").asText().let { if (Regex("^(https?://|mailto:|tel:)", RegexOption.IGNORE_CASE).containsMatchIn(it)) try { platform.openUrl(it) } catch (e: Exception) { tell(PanelarkEvent.ActionFailed("openUrl", e.message ?: "No app can open it")) } }
                "toast" -> toast(value("text").asText())
                "native" -> {
                    val name = a.text("name").orEmpty()
                    val f = natives[name]
                    if (f == null) tell(PanelarkEvent.ActionFailed("native", "This app has no function called \"$name\"."))
                    else try { f(values("args")) } catch (e: CancellationException) { throw e } catch (e: Exception) { tell(PanelarkEvent.ActionFailed(name, e.message ?: "Unknown error")) }
                }
                // Made for a newer app. Skipping it keeps the rest of the button working.
                else -> tell(PanelarkEvent.UnknownAction(what ?: "", entry.screen))
            }
        }
    }

    private suspend fun submit(a: JsonObject, key: Int, entry: Entry, look: Scope, item: Scope?) {
        // A second tap while the first is on its way would send the order twice.
        var mine = false
        change(key) { mine = !it.sending; it.copy(sending = true) }
        if (!mine) return
        val name = a.text("endpoint").orEmpty()
        val call = endpoints[name]
        val body = if ("values" in a) look.resolve(a["values"]) as? JsonObject ?: NOTHING else entry.state
        val ok = try {
            if (call == null && _shown.value.release?.isDraft == true) true
            else if (call == null) { tell(PanelarkEvent.DataFailed(name, "This app has no endpoint called \"$name\". Register it in PanelarkClient.")); false }
            else { call(body); true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            tell(PanelarkEvent.DataFailed(name, e.message ?: "Unknown error")); false
        } finally {
            change(key) { it.copy(sending = false) }
        }
        perform(a.list(if (ok) "onSuccess" else "onError")?.filterIsInstance<JsonObject>().orEmpty(), key, item)
    }

    private fun toast(text: String) {
        if (text.isEmpty()) return
        val mine = ++toasts
        _shown.update { it.copy(toast = text) }
        scope.launch { delay(3000); if (toasts == mine) _shown.update { it.copy(toast = null) } }
    }
}

internal fun jsonOf(value: Boolean): JsonElement = JsonPrimitive(value)
internal fun jsonOf(value: String): JsonElement = JsonPrimitive(value)
