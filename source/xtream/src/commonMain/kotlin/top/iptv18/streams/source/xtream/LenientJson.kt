package top.iptv18.streams.source.xtream

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Xtream panels are inconsistent: numbers arrive as strings or numbers, booleans as "1"/1/true,
 * empty objects as [] and missing values as "" or null. These helpers read any of those shapes.
 */
internal fun JsonObject.str(key: String): String? {
    val p = this[key] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.content.trim().ifEmpty { null }?.takeUnless { it.equals("null", ignoreCase = true) }
}

internal fun JsonObject.int(key: String): Int? = str(key)?.toDoubleOrNull()?.toInt()

internal fun JsonObject.long(key: String): Long? = str(key)?.toDoubleOrNull()?.toLong()

internal fun JsonObject.double(key: String): Double? = str(key)?.replace(',', '.')?.toDoubleOrNull()

internal fun JsonObject.bool(key: String): Boolean = when (str(key)?.lowercase()) {
    "1", "true", "yes" -> true
    else -> false
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

/** First string of an array value, or the value itself if it is a plain string. */
internal fun JsonObject.firstString(key: String): String? = when (val v = this[key]) {
    is JsonArray -> v.firstNotNullOfOrNull { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.content?.trim()?.ifEmpty { null } }
    is JsonPrimitive -> str(key)
    else -> null
}

internal fun JsonObject.stringList(key: String): List<String> = when (val v = this[key]) {
    is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.content?.trim()?.ifEmpty { null } }
    else -> emptyList()
}

internal fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject
