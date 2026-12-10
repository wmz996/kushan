package com.kushan.ai

import org.json.JSONObject
import org.json.JSONTokener

/**
 * evaluateJavascript 的回调常常是「JSON 字符串的字符串字面量」，
 * 例如 "{\"ok\":true}"，所以要剥一层。
 */
object ReplyParser {

    data class SendOutcome(
        val ok: Boolean,
        val filled: Boolean,
        val clicked: Int,
        val reason: String
    )

    data class CollectOutcome(
        val ok: Boolean,
        val text: String,
        val count: Int,
        val streaming: Boolean,
        val approximate: Boolean,
        val title: String,
        val url: String
    )

    private fun toJson(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val first = try {
            JSONTokener(raw).nextValue()
        } catch (e: Exception) {
            return null
        }
        return when (first) {
            is JSONObject -> first
            is String -> try {
                val second = JSONTokener(first).nextValue()
                second as? JSONObject
            } catch (e: Exception) {
                null
            }
            else -> null
        }
    }

    fun parseSend(raw: String?): SendOutcome {
        val json = toJson(raw) ?: return SendOutcome(false, false, 0, "unparsable")
        return SendOutcome(
            ok = json.optBoolean("ok", false),
            filled = json.optBoolean("filled", false),
            clicked = json.optInt("clicked", 0),
            reason = json.optString("reason", "")
        )
    }

    fun parseCollect(raw: String?): CollectOutcome {
        val json = toJson(raw) ?: return CollectOutcome(false, "", 0, false, false, "", "")
        return CollectOutcome(
            ok = json.optBoolean("ok", false),
            text = json.optString("text", ""),
            count = json.optInt("count", 0),
            streaming = json.optBoolean("streaming", false),
            approximate = json.optBoolean("approximate", false),
            title = json.optString("title", ""),
            url = json.optString("url", "")
        )
    }
}
