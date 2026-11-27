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

    /** 用 usage 接口验证 Key 有效性 */
    override fun test(cb: (TestResult) -> Unit) {
        if (apiKey.isBlank()) {
            cb(TestResult.Failure("未配置 DeepL API Key，请在设置页填写"))
            return
        }
        val host = if (apiKey.endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        val request = Request.Builder()
            .url("$host/v2/usage")
            .header("Authorization", "DeepL-Auth-Key $apiKey")
            .get()
            .build()
        Thread {
            runCatching {
                client.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@runCatching postMain {
                            cb(TestResult.Failure("DeepL 返回 ${resp.code}：${raw.take(160)}（403 通常是 Key 错误）"))
                        }
                    }
                    val json = JSONObject(raw)
                    val used = json.optLong("character_count", -1)
                    val limit = json.optLong("character_limit", -1)
                    postMain { cb(TestResult.Success(null, "DeepL Key 有效（已用 $used / $limit 字符）")) }
                }
            }.onFailure {
                postMain { cb(TestResult.Failure("网络错误：${it.message}")) }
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
