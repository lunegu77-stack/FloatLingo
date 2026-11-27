package com.floatlingo.app.translate

import android.os.Handler
import android.os.Looper

sealed class TranslateResult {
    data class Success(val translated: String, val detectedSource: String?) : TranslateResult()
    data class Failure(val message: String) : TranslateResult()
}

interface TranslationEngine {
    /** 引擎显示名，用于结果卡片与历史记录 */
    val displayName: String

    /**
     * 异步翻译。约定：回调始终在主线程执行。
     * @param src 语言代码，"auto" 表示自动检测（引擎不支持时内部处理）
     * @param tgt 目标语言代码（SettingsStore.LANG_MAP 中的 key）
     */
    fun translate(text: String, src: String, tgt: String, cb: (TranslateResult) -> Unit)
}

/** 引擎实现共用的主线程投递工具 */
internal val mainHandler = Handler(Looper.getMainLooper())

internal inline fun postMain(crossinline block: () -> Unit) {
    mainHandler.post { block() }
}
