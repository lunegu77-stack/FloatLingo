package com.floatlingo.app.translate

import android.content.Context
import com.floatlingo.app.data.SettingsStore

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
            SettingsStore.ENGINE_GLM -> GlmTranslator(settings.glmKey, settings.glmModel)
            else -> MlKitTranslator(context.applicationContext)
        }
}
