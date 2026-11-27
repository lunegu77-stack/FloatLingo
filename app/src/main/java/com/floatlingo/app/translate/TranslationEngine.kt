package com.floatlingo.app.translate

import android.os.Handler
import android.os.Looper

sealed class TranslateResult {
    data class Success(val translated: String, val detectedSource: String?) : TranslateResult()
    data class Failure(val message: String) : TranslateResult()
}

sealed class TestResult {
    /** models 非空表示该网关支持模型列表自动识别 */
    data class Success(val models: List<String>?, val message: String) : TestResult()
    data class Failure(val message: String) : TestResult()
}

interface TranslationEngine {
    /** 引擎显示名，用于结果卡片与历史记录 */
    val displayName: String

    /** 测试接入（设置页「测试连接」按钮）：验证 Key / 网络 / 模型可用性，回调在主线程 */
    fun test(cb: (TestResult) -> Unit)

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
