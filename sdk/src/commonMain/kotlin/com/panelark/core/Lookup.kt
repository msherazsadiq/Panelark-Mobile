package com.panelark.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** The values a lookup can see: data, state, params and the current list item. */
internal class Scope(private val roots: Map<String, JsonElement>) {
    fun with(name: String, value: JsonElement) = Scope(roots + (name to value))

    /** Follows a path such as `item.name`. Only looks values up and never calculates. */
    fun read(path: String): JsonElement? {
        val parts = path.trim().split('.')
        var value: JsonElement = roots[parts.first()] ?: return null
        for (part in parts.drop(1)) value = (value as? JsonObject)?.get(part) ?: return null
        return value
    }

    /** Fills `{{ }}` in a value. A string that is only one lookup keeps the type it finds. */
    fun resolve(value: JsonElement?): JsonElement = when (value) {
        null -> JsonNull
        is JsonObject -> JsonObject(value.mapValues { resolve(it.value) })
        is JsonArray -> JsonArray(value.map(::resolve))
        is JsonPrimitive -> if (value.isString && "{{" in value.content) fill(value.content) else value
    }

    private fun fill(text: String): JsonElement {
        WHOLE.matchEntire(text)?.let { return read(it.groupValues[1]) ?: JsonNull }
        return JsonPrimitive(ANY.replace(text) { read(it.groupValues[1]).asText() })
    }

    fun passes(test: JsonObject?): Boolean {
        if (test == null) return true
        val value = read(test.text("value") ?: return true)
        return when {
            "equals" in test -> value.asText() == resolve(test["equals"]).asText()
            "notEquals" in test -> value.asText() != resolve(test["notEquals"]).asText()
            "greater" in test -> compare(value, test["greater"]) { a, b -> a > b }
            "less" in test -> compare(value, test["less"]) { a, b -> a < b }
            "empty" in test -> value.isBlank() == test.flag("empty")
            else -> true
        }
    }

    private fun compare(a: JsonElement?, b: JsonElement?, test: (Double, Double) -> Boolean): Boolean {
        val x = a.asText().toDoubleOrNull() ?: return false
        val y = b.asText().toDoubleOrNull() ?: return false
        return test(x, y)
    }

    private companion object {
        val WHOLE = Regex("""^\{\{\s*([^{}]+?)\s*\}\}$""")
        val ANY = Regex("""\{\{\s*([^{}]+?)\s*\}\}""")
    }
}

internal fun JsonElement?.asText(): String = when (this) {
    null, JsonNull -> ""
    is JsonPrimitive -> if (isString) content else number()
    else -> toString()
}

/** Shows 35.0 as 35 and 1.50 as 1.5, the same as the editor. */
private fun JsonPrimitive.number(): String {
    if ('.' !in content || 'e' in content || 'E' in content) return content
    return content.trimEnd('0').trimEnd('.')
}

internal fun JsonElement?.isBlank(): Boolean = when (this) {
    null, JsonNull -> true
    is JsonArray -> isEmpty()
    is JsonPrimitive -> isString && content.isEmpty()
    else -> false
}

// Reading is forgiving: a missing or wrong value gives null, never an error.
internal fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
internal fun JsonObject.number(name: String): Double? = (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
internal fun JsonObject.flag(name: String): Boolean? = (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
internal fun JsonObject.list(name: String): JsonArray? = this[name] as? JsonArray
