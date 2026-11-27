package com.floatlingo.app.translate

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * DeepL API 翻译。以 ":fx" 结尾的 key 自动走免费接口。
 * 需要用户在设置页填入自己的 DeepL API Key。
 */
class DeepLTranslator(private val apiKey: String) : TranslationEngine {

    override val displayName = "DeepL"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun translate(text: String, src: String, tgt: String, cb: (TranslateResult) -> Unit) {
        if (apiKey.isBlank()) {
            cb(TranslateResult.Failure("未配置 DeepL API Key，请在浮译设置页填写"))
            return
        }
        val host = if (apiKey.endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        val body = FormBody.Builder()
            .add("text", text)
            .add("target_lang", deepLCode(tgt))
            .build()
        val request = Request.Builder()
            .url("$host/v2/translate")
            .header("Authorization", "DeepL-Auth-Key $apiKey")
            .post(body)
            .build()

        Thread {
            runCatching {
                client.newCall(request).execute().use { resp ->
                    val json = JSONObject(resp.body?.string().orEmpty())
                    if (!resp.isSuccessful) {
                        return@runCatching postMain {
                            cb(TranslateResult.Failure("DeepL 错误 ${resp.code}：${json.optString("message")}"))
                        }
                    }
                    val t = json.getJSONArray("translations").getJSONObject(0)
                    val detected = t.optString("detected_source_language", null)
                    postMain { cb(TranslateResult.Success(t.getString("text"), detected)) }
                }
            }.onFailure {
                postMain { cb(TranslateResult.Failure("网络错误：${it.message}")) }
            }
        }.start()
    }

    private fun deepLCode(code: String) = when (code) {
        "zh" -> "ZH"
        "en" -> "EN"
        "ja" -> "JA"
        "ko" -> "KO"
        "fr" -> "FR"
        "de" -> "DE"
        "es" -> "ES"
        "ru" -> "RU"
        else -> "EN"
    }
}
