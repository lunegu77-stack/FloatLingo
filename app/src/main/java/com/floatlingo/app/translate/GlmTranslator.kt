package com.floatlingo.app.translate

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 智谱 GLM 适配：open.bigmodel.cn 的 chat/completions 与 OpenAI 协议兼容，
 * 复用 OpenAICompatTranslator 的翻译逻辑；测试连接在 /models 不可用时
 * 自动退回最小对话调用验证 Key 与模型。
 */
class GlmTranslator(key: String, model: String) :
    OpenAICompatTranslator(GLM_BASE, key.trim(), model.trim()) {

    override val displayName = "GLM ($model)"

    override fun test(cb: (TestResult) -> Unit) {
        super.test { result ->
            if (result is TestResult.Success) {
                cb(result)
                return@test
            }
            if (apiKey.isBlank()) {
                cb(TestResult.Failure("未配置 GLM API Key，请在设置页填写"))
                return@test
            }
            // 官方网关可能没有 /models：退回最小对话调用验证
            val body = JSONObject()
                .put("model", model)
                .put("max_tokens", 8)
                .put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", "你好"))
                )
            val request = Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            Thread {
                runCatching {
                    client.newCall(request).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            postMain {
                                cb(TestResult.Success(null, "GLM Key 与模型「$model」验证通过（已通过真实调用验证）"))
                            }
                        } else {
                            val msg = runCatching {
                                JSONObject(raw).optJSONObject("error")?.optString("message")
                            }.getOrNull()
                            postMain { cb(TestResult.Failure("GLM 错误 ${resp.code}：${msg ?: raw.take(160)}")) }
                        }
                    }
                }.onFailure {
                    postMain { cb(TestResult.Failure("网络错误：${it.message}")) }
                }
            }.start()
        }
    }

    companion object {
        const val GLM_BASE = "https://open.bigmodel.cn/api/paas/v4"
    }
}
