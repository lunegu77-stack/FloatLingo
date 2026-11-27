package com.floatlingo.app.translate

import com.floatlingo.app.data.SettingsStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * OpenAI 兼容接口翻译（OpenAI / 各类中转 / 本地 Ollama 均可用）。
 * 用 LLM 做翻译的好处：可自定义术语、润色，长难句质量通常更好。
 */
class OpenAICompatTranslator(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
) : TranslationEngine {

    override val displayName = "LLM ($model)"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    override fun translate(text: String, src: String, tgt: String, cb: (TranslateResult) -> Unit) {
        if (apiKey.isBlank()) {
            cb(TranslateResult.Failure("未配置 API Key，请在浮译设置页填写"))
            return
        }
        val targetName = SettingsStore.LANG_MAP[tgt] ?: tgt
        val sourceHint = if (src == "auto") "自动判断源语言" else "源语言是${SettingsStore.LANG_MAP[src] ?: src}"
        val system = "你是专业翻译引擎。$sourceHint，把用户文本翻译成$targetName。" +
            "只输出译文，不要解释、不要加引号。保留原文格式与换行。"

        val bodyJson = JSONObject()
            .put("model", model)
            .put("temperature", 0)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", text))
            )

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        Thread {
            runCatching {
                client.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@runCatching postMain { cb(TranslateResult.Failure("LLM 接口错误 ${resp.code}：${raw.take(200)}")) }
                    }
                    val content = JSONObject(raw)
                        .getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content")
                    postMain { cb(TranslateResult.Success(content.trim(), src)) }
                }
            }.onFailure {
                postMain { cb(TranslateResult.Failure("网络错误：${it.message}")) }
            }
        }.start()
    }
}
