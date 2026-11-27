package com.floatlingo.app.translate

import android.content.Context
import com.floatlingo.app.data.SettingsStore
import com.floatlingo.app.translate.DeepSeekTranslator

/** 根据当前设置实例化翻译引擎 */
object EngineRegistry {

    fun create(context: Context, settings: SettingsStore): TranslationEngine =
        when (settings.engineType) {
            SettingsStore.ENGINE_DEEPL -> DeepLTranslator(settings.deeplKey)
            SettingsStore.ENGINE_OPENAI -> OpenAICompatTranslator(
                settings.openaiBaseUrl.trimEnd('/'),
                settings.openaiKey,
                settings.openaiModel,
            )
            SettingsStore.ENGINE_GLM -> GlmTranslator(
                if (settings.glmPlan == "coding") {
                    GlmTranslator.GLM_BASE_CODING
                } else {
                    GlmTranslator.GLM_BASE_STANDARD
                },
                settings.glmKey,
                settings.glmModel,
            )
            SettingsStore.ENGINE_DEEPSEEK -> DeepSeekTranslator(settings.deepseekKey, settings.deepseekModel)
            else -> MlKitTranslator(context.applicationContext)
        }
}
