package com.kushan.browser

import android.os.Handler
import android.os.Looper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 整页翻译的后端。默认用 Google 的免密钥接口；也可以指向任意 OpenAI 兼容服务
 * （自建 one-api / DeepSeek / 本地模型都行）。
 */
object Translation {

    private val pool = Executors.newFixedThreadPool(2)
    private val netPool = Executors.newFixedThreadPool(4)
    private val cache = ConcurrentHashMap<String, String>()
    private val main = Handler(Looper.getMainLooper())

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    fun translate(items: List<String>, cb: (List<String>) -> Unit) {
        val provider = Prefs.provider
        val target = Prefs.targetLang
        pool.execute {
            val out = when (provider) {
                "openai" -> openAi(items, target)
                "off" -> items
                else -> googleFree(items, target)
            }
            main.post { cb(out) }
        }
    }

    private fun googleFree(items: List<String>, target: String): List<String> {
        val res = ArrayList<String>(items.size)
        val done = CountDownLatch(items.size)
        val slot = arrayOfNulls<String>(items.size)
        for ((idx, text) in items.withIndex()) {
            val hit = cache[target + "|" + text]
            if (hit != null) {
                slot[idx] = hit
                done.countDown()
                continue
            }
            netPool.execute {
                try {
                    slot[idx] = googleOne(text, target) ?: text
                } catch (e: Exception) {
                    slot[idx] = text
                }
                val v = slot[idx]
                if (v != null) cache[target + "|" + text] = v
                done.countDown()
            }
        }
        try {
            done.await(120, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
        }
        for (i in items.indices) res.add(slot[i] ?: items[i])
        return res
    }

    private fun googleOne(text: String, target: String): String? {
        val url = "https://translate.googleapis.com/translate_a/single" +
                "?client=gtx&sl=auto&tl=" + URLEncoder.encode(target, "UTF-8") + "&dt=t"
        val body = ("q=" + URLEncoder.encode(text, "UTF-8")).toRequestBody(
            "application/x-www-form-urlencoded; charset=UTF-8".toMediaType()
        )
        val req = Request.Builder()
            .url(url)
            .post(body)
            .header("User-Agent", Web.UA_DESKTOP)
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val s = r.body?.string() ?: return null
            val arr = JSONArray(s)
            val seg = arr.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until seg.length()) {
                val part = seg.optJSONArray(i) ?: continue
                val t = part.optString(0, "")
                if (t.isNotEmpty()) sb.append(t)
            }
            return if (sb.isEmpty()) null else sb.toString()
        }
    }

    private fun openAi(items: List<String>, target: String): List<String> {
        val base = Prefs.apiBase.trim().ifBlank { "https://api.openai.com/v1" }
        val key = Prefs.apiKey.trim()
        val model = Prefs.apiModel.trim().ifBlank { "gpt-4o-mini" }
        // Never send a configured bearer key over cleartext HTTP except to loopback.
        if (key.isNotEmpty() && base.startsWith("http://", ignoreCase = true)) {
            val host = try { java.net.URI(base).host?.lowercase() } catch (_: Exception) { null }
            if (host !in setOf("localhost", "127.0.0.1", "::1")) return items
        }
        val out = ArrayList<String>(items.size)
        val chunk = 24
        var i = 0
        while (i < items.size) {
            val part = items.subList(i, minOf(i + chunk, items.size))
            val translated = openAiChunk(base, key, model, part, target)
            if (translated == null || translated.size != part.size) out.addAll(part)
            else out.addAll(translated)
            i += chunk
        }
        return out
    }

    private fun openAiChunk(
        base: String, key: String, model: String, part: List<String>, target: String
    ): List<String>? {
        return try {
            val arr = JSONArray()
            part.forEach { arr.put(it) }
            val payload = JSONObject().apply {
                put("model", model)
                put("temperature", 0)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "You are a translation engine. Translate every string in the " +
                                "user's JSON array into $target. Keep order and length identical. " +
                                "Do not translate code, URLs or brand names unnecessarily. " +
                                "Reply with ONLY a JSON array of strings.")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", arr.toString())
                    })
                })
            }
            val req = Request.Builder()
                .url(base.trimEnd('/') + "/chat/completions")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("Authorization", "Bearer $key")
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return null
                val s = r.body?.string() ?: return null
                var content = JSONObject(s)
                    .getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content").trim()
                if (content.startsWith("```")) {
                    content = content.substringAfter('\n').substringBeforeLast("```")
                }
                val a = JSONArray(content.trim())
                val res = ArrayList<String>()
                for (i in 0 until a.length()) res.add(a.optString(i, part.getOrNull(i) ?: ""))
                res
            }
        } catch (e: Exception) {
            null
        }
    }

    fun test(cb: (String) -> Unit) {
        translate(listOf("Hello, this is a translation test.")) { cb(it.firstOrNull() ?: "") }
    }
}
