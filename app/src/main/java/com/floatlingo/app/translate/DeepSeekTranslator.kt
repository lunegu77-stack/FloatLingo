package com.floatlingo.app.translate

/**
 * DeepSeek 适配：api.deepseek.com 为标准 OpenAI 兼容协议，
 * 翻译与测试连接（含 /models 自动识别）全部复用 OpenAICompatTranslator。
 */
class DeepSeekTranslator(key: String, model: String) :
    OpenAICompatTranslator(DEEPSEEK_BASE, key.trim(), model.trim()) {

    override val displayName = "DeepSeek ($model)"

    companion object {
        const val DEEPSEEK_BASE = "https://api.deepseek.com"
    }
}
