package com.cookiegames.smartcookie

import org.json.JSONArray
import org.json.JSONObject

/**
 * Normalizes the JSON envelopes returned by MTop before product-card parsing.
 *
 * MTop responses can wrap the business payload in data/result/resultData and
 * some gateways serialize those values as JSON strings. This class only
 * unwraps known JSON containers; it does not fabricate or infer products.
 */
internal object AliExpressMtopResponseParser {

    fun unwrap(responseBody: String): JSONObject {
        var current: Any = parseJson(responseBody)
            ?: throw IllegalArgumentException("AliExpress returned a non-JSON response")

        repeat(MAX_UNWRAP_DEPTH) {
            val root = when (current) {
                is JSONObject -> current
                is JSONArray -> current.optJSONObject(0) ?: return JSONObject().put("data", current)
                else -> return JSONObject().put("data", current)
            }

            if (containsProductContainer(root)) return root

            val ret = root.optJSONArray("ret")
            if (ret != null) {
                val messages = (0 until ret.length()).map { ret.optString(it) }
                if (messages.any { it.contains("FAIL", true) || it.contains("ERROR", true) }) {
                    throw AliExpressMtopBusinessException(messages.joinToString("; "))
                }
            }

            val next = ENVELOPE_KEYS.asSequence()
                .mapNotNull { key -> root.opt(key) }
                .mapNotNull { value ->
                    when (value) {
                        is JSONObject, is JSONArray -> value
                        is String -> parseJson(value)
                        else -> null
                    }
                }
                .firstOrNull() ?: return root

            current = next
        }

        return when (current) {
            is JSONObject -> current
            is JSONArray -> current.optJSONObject(0) ?: JSONObject().put("data", current)
            else -> JSONObject()
        }
    }

    private fun containsProductContainer(root: JSONObject): Boolean {
        val mods = root.optJSONObject("mods") ?: return false
        val itemList = mods.optJSONObject("itemList") ?: return false
        return itemList.optJSONArray("content") != null
    }

    private fun parseJson(value: String): Any? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        return try {
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed)
                trimmed.startsWith("[") -> JSONArray(trimmed)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private const val MAX_UNWRAP_DEPTH = 8
    private val ENVELOPE_KEYS = listOf("data", "result", "resultData", "model")
}

internal class AliExpressMtopBusinessException(message: String) :
    java.io.IOException("AliExpress MTop business error: $message")
