package com.floatlingo.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 轻量设置存储（SharedPreferences + JSON 历史分开存放）。
 * MVP 阶段不引入 Room，保持依赖精简。
 */
class SettingsStore(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("floatlingo_settings", Context.MODE_PRIVATE)

    var engineType: String
        get() = sp.getString(KEY_ENGINE, ENGINE_MLKIT) ?: ENGINE_MLKIT
        set(v) = sp.edit().putString(KEY_ENGINE, v).apply()

    var ballSizeDp: Int
        get() = sp.getInt(KEY_BALL_SIZE, 52)
        set(v) = sp.edit().putInt(KEY_BALL_SIZE, v).apply()

    var ballSide: String
        get() = sp.getString(KEY_BALL_SIDE, SIDE_LEFT) ?: SIDE_LEFT
        set(v) = sp.edit().putString(KEY_BALL_SIDE, v).apply()

    var sourceLang: String
        get() = sp.getString(KEY_SOURCE_LANG, LANG_AUTO) ?: LANG_AUTO
        set(v) = sp.edit().putString(KEY_SOURCE_LANG, v).apply()

    var targetLang: String
        get() = sp.getString(KEY_TARGET_LANG, "zh") ?: "zh"
        set(v) = sp.edit().putString(KEY_TARGET_LANG, v).apply()

    var deeplKey: String
        get() = sp.getString(KEY_DEEPL_KEY, "") ?: ""
        set(v) = sp.edit().putString(KEY_DEEPL_KEY, v).apply()

    var openaiBaseUrl: String
        get() = sp.getString(KEY_OPENAI_BASE, "https://api.openai.com/v1")
            ?: "https://api.openai.com/v1"
        set(v) = sp.edit().putString(KEY_OPENAI_BASE, v).apply()

    var openaiKey: String
        get() = sp.getString(KEY_OPENAI_KEY, "") ?: ""
        set(v) = sp.edit().putString(KEY_OPENAI_KEY, v).apply()

    var openaiModel: String
        get() = sp.getString(KEY_OPENAI_MODEL, "gpt-4o-mini") ?: "gpt-4o-mini"
        set(v) = sp.edit().putString(KEY_OPENAI_MODEL, v).apply()

    var glmKey: String
        get() = sp.getString(KEY_GLM_KEY, "") ?: ""
        set(v) = sp.edit().putString(KEY_GLM_KEY, v).apply()

    var glmModel: String
        get() = sp.getString(KEY_GLM_MODEL, "glm-4-flash") ?: "glm-4-flash"
        set(v) = sp.edit().putString(KEY_GLM_MODEL, v).apply()

    /** glm-标准 API / coding-Coding Plan 专用接入点 */
    var glmPlan: String
        get() = sp.getString(KEY_GLM_PLAN, "standard") ?: "standard"
        set(v) = sp.edit().putString(KEY_GLM_PLAN, v).apply()

    var deepseekKey: String
        get() = sp.getString(KEY_DEEPSEEK_KEY, "") ?: ""
        set(v) = sp.edit().putString(KEY_DEEPSEEK_KEY, v).apply()

    var deepseekModel: String
        get() = sp.getString(KEY_DEEPSEEK_MODEL, "deepseek-chat") ?: "deepseek-chat"
        set(v) = sp.edit().putString(KEY_DEEPSEEK_MODEL, v).apply()

    /** 翻译卡片尺寸（dp），拖拽右下角缩放后持久化 */
    var cardWidthDp: Int
        get() = sp.getInt(KEY_CARD_W, 480)
        set(v) = sp.edit().putInt(KEY_CARD_W, v).apply()

    var cardHeightDp: Int
        get() = sp.getInt(KEY_CARD_H, 320)
        set(v) = sp.edit().putInt(KEY_CARD_H, v).apply()

    companion object {
        const val ENGINE_MLKIT = "mlkit"
        const val ENGINE_DEEPL = "deepl"
        const val ENGINE_OPENAI = "openai"
        const val ENGINE_GLM = "glm"
        const val ENGINE_DEEPSEEK = "deepseek"

        const val SIDE_LEFT = "left"
        const val SIDE_RIGHT = "right"

        const val LANG_AUTO = "auto"

        /** 语言代码 -> 显示名（Compose 设置页与悬浮窗共用） */
        val LANG_MAP: LinkedHashMap<String, String> = linkedMapOf(
            LANG_AUTO to "自动检测",
            "zh" to "中文",
            "en" to "英语",
            "ja" to "日语",
            "ko" to "韩语",
            "fr" to "法语",
            "de" to "德语",
            "es" to "西班牙语",
            "ru" to "俄语",
        )

        /** GLM 内置模型预设 */
        val GLM_MODELS: List<String> = listOf(
            "glm-4-flash",
            "glm-4-flash-250414",
            "glm-4.5-flash",
            "glm-4.5-air",
            "glm-4.5",
            "glm-4.6",
        )

        /** DeepSeek 内置模型预设（官方 /models 也会自动识别） */
        val DEEPSEEK_MODELS: List<String> = listOf(
            "deepseek-chat",
            "deepseek-reasoner",
        )

        private const val KEY_ENGINE = "engine_type"
        private const val KEY_BALL_SIZE = "ball_size_dp"
        private const val KEY_BALL_SIDE = "ball_side"
        private const val KEY_SOURCE_LANG = "source_lang"
        private const val KEY_TARGET_LANG = "target_lang"
        private const val KEY_DEEPL_KEY = "deepl_key"
        private const val KEY_OPENAI_BASE = "openai_base_url"
        private const val KEY_OPENAI_KEY = "openai_key"
        private const val KEY_OPENAI_MODEL = "openai_model"
        private const val KEY_GLM_KEY = "glm_key"
        private const val KEY_GLM_MODEL = "glm_model"
        private const val KEY_GLM_PLAN = "glm_plan"
        private const val KEY_DEEPSEEK_KEY = "deepseek_key"
        private const val KEY_DEEPSEEK_MODEL = "deepseek_model"
        private const val KEY_CARD_W = "card_width_dp"
        private const val KEY_CARD_H = "card_height_dp"
    }
}
