package com.floatlingo.app.translate

import android.content.Context
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

/**
 * ML Kit 离线翻译：首次使用某语言对时需联网下载模型（约 30MB），
 * 之后完全离线。BOOX 等无 GMS 设备上可能不可用，报错会显示在结果卡片里。
 */
class MlKitTranslator(private val context: Context) : TranslationEngine {

    override val displayName = "ML Kit 离线翻译"

    /** 用一次真实的小翻译验证 GMS / 离线模型是否就绪 */
    override fun test(cb: (TestResult) -> Unit) {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.CHINESE)
            .build()
        val translator = Translation.getClient(options)
        translator.downloadModelIfNeeded()
            .addOnSuccessListener {
                translator.translate("hello")
                    .addOnSuccessListener {
                        translator.close()
                        cb(TestResult.Success(null, "ML Kit 可用（离线模型已就绪）"))
                    }
                    .addOnFailureListener {
                        translator.close()
                        cb(TestResult.Failure("翻译不可用：${it.message}（无 Google 服务的设备请改用 GLM / DeepL）"))
                    }
            }
            .addOnFailureListener {
                translator.close()
                cb(TestResult.Failure("模型下载失败：${it.message}"))
            }
    }

    override fun translate(text: String, src: String, tgt: String, cb: (TranslateResult) -> Unit) {
        if (src == "auto") {
            val identifier = LanguageIdentification.getClient(
                LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.5f).build()
            )
            identifier.identifyLanguage(text)
                .addOnSuccessListener { code ->
                    if (code == "und") {
                        cb(TranslateResult.Failure("无法识别源语言，请在设置中手动指定"))
                    } else {
                        runTranslate(text, code, tgt, cb)
                    }
                }
                .addOnFailureListener { cb(TranslateResult.Failure("语言识别失败：${it.message}")) }
        } else {
            runTranslate(text, src, tgt, cb)
        }
    }

    private fun runTranslate(text: String, src: String, tgt: String, cb: (TranslateResult) -> Unit) {
        val srcTag = TranslateLanguage.fromLanguageTag(src)
        val tgtTag = TranslateLanguage.fromLanguageTag(tgt)
        if (srcTag == null || tgtTag == null) {
            cb(TranslateResult.Failure("ML Kit 不支持该语言组合：$src → $tgt"))
            return
        }
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(srcTag)
            .setTargetLanguage(tgtTag)
            .build()
        val translator = Translation.getClient(options)
        translator.downloadModelIfNeeded()
            .addOnSuccessListener {
                translator.translate(text)
                    .addOnSuccessListener { result ->
                        translator.close()
                        cb(TranslateResult.Success(result, src))
                    }
                    .addOnFailureListener {
                        translator.close()
                        cb(TranslateResult.Failure("翻译失败：${it.message}"))
                    }
            }
            .addOnFailureListener {
                translator.close()
                cb(TranslateResult.Failure("模型下载失败（首次使用需联网）：${it.message}"))
            }
    }
}
