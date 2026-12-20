package com.vaultscope.client.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

// Tolerant readers for the API's JSON. A missing or oddly typed field yields null or a default
// instead of failing the whole response, so models are built by hand from these.

val JsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

val JsonElement?.isNull: Boolean get() = this == null || this is JsonNull

/** A string, or a number/boolean rendered as text. Empty strings count as missing. */
val JsonElement?.str: String?
    get() {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content.takeIf { it.isNotEmpty() }
    }

val JsonElement?.int: Int?
    get() {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.longOrNull?.toInt()
            ?: primitive.doubleOrNull?.toInt()
            ?: primitive.content.trim().toIntOrNull()
    }

val JsonElement?.bool: Boolean?
    get() {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.booleanOrNull ?: when (primitive.content.lowercase()) {
            "true", "1" -> true
            "false", "0" -> false
            else -> null
        }
    }

val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()

val JsonElement?.fields: Map<String, JsonElement> get() = (this as? JsonObject) ?: emptyMap()

val JsonElement?.pretty: String
    get() = if (this == null) "" else PrettyJson.encodeToString(JsonElement.serializer(), this)

private val PrettyJson = Json { prettyPrint = true }

// Builders for request bodies.

fun jsonOf(vararg pairs: Pair<String, Any?>): JsonObject =
    JsonObject(pairs.associate { (key, value) -> key to value.toJsonElement() })

fun Any?.toJsonElement(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (k, v) -> k.toString() to v.toJsonElement() })
    is Iterable<*> -> JsonArray(map { it.toJsonElement() })
    else -> JsonPrimitive(toString())
}
