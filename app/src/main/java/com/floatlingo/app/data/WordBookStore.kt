package com.floatlingo.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 单词本条目。word 为规范化键（trim + lowercase），用于去重；
 * display 保留用户查询时的原始形式用于展示。
 */
data class WordBookItem(
    val word: String,
    val display: String,
    val translation: String,
    val srcLang: String,
    val tgtLang: String,
    val note: String = "",
    val mastery: Int = 0,        // 0新词 / 1模糊 / 2认识 / 3熟练
    val hitCount: Int = 1,       // 查询命中次数，重复收藏累加
    val addedTime: Long,
    val lastReviewTime: Long = 0,
)

/**
 * 单词本存储：SharedPreferences + JSON，与 HistoryStore 同一套轻量模式。
 * 收藏永久保留（无上限），与翻译历史完全解耦。
 */
class WordBookStore(context: Context) {

    private val sp = context.getSharedPreferences("floatlingo_wordbook", Context.MODE_PRIVATE)

    fun load(): MutableList<WordBookItem> {
        val raw = sp.getString(KEY_LIST, "[]") ?: "[]"
        val out = mutableListOf<WordBookItem>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    WordBookItem(
                        word = o.optString("word"),
                        display = o.optString("display", o.optString("word")),
                        translation = o.optString("translation"),
                        srcLang = o.optString("srcLang", "auto"),
                        tgtLang = o.optString("tgtLang", "zh"),
                        note = o.optString("note"),
                        mastery = o.optInt("mastery", 0),
                        hitCount = o.optInt("hitCount", 1),
                        addedTime = o.optLong("addedTime"),
                        lastReviewTime = o.optLong("lastReviewTime"),
                    )
                )
            }
        }
        return out
    }

    fun isCollected(rawWord: String): Boolean =
        load().any { it.word == normalize(rawWord) }

    /** 收藏 / 再次查询：已存在则更新译文并累加命中，不存在则插到最前 */
    fun addOrUpdate(display: String, translation: String, srcLang: String, tgtLang: String) {
        val list = load()
        val key = normalize(display)
        val idx = list.indexOfFirst { it.word == key }
        if (idx >= 0) {
            list[idx] = list[idx].copy(translation = translation, hitCount = list[idx].hitCount + 1)
        } else {
            list.add(
                0,
                WordBookItem(
                    word = key,
                    display = display.trim(),
                    translation = translation,
                    srcLang = srcLang,
                    tgtLang = tgtLang,
                    addedTime = System.currentTimeMillis(),
                )
            )
        }
        save(list)
    }

    fun remove(wordKey: String) {
        save(load().filterNot { it.word == wordKey })
    }

    fun update(item: WordBookItem) {
        val list = load()
        val idx = list.indexOfFirst { it.word == item.word }
        if (idx >= 0) {
            list[idx] = item
            save(list)
        }
    }

    /** 复习自评：认识 +1（封顶熟练），再看看归零重学 */
    fun recordReview(wordKey: String, known: Boolean) {
        val list = load()
        val idx = list.indexOfFirst { it.word == wordKey }
        if (idx >= 0) {
            val old = list[idx]
            list[idx] = old.copy(
                mastery = if (known) (old.mastery + 1).coerceAtMost(3) else 0,
                lastReviewTime = System.currentTimeMillis(),
            )
            save(list)
        }
    }

    /** 出牌顺序：掌握度低优先；同级中最久未复习（含从未复习）优先 */
    fun reviewQueue(limit: Int): List<WordBookItem> =
        load()
            .sortedWith(
                compareBy(
                    { it.mastery },
                    { if (it.lastReviewTime == 0L) 0L else it.lastReviewTime },
                )
            )
            .take(limit)

    /** TSV 导出（表头 word/translation/note），兼容 Anki 导入 */
    fun exportTsv(items: List<WordBookItem> = load()): String {
        val sb = StringBuilder("word\ttranslation\tnote\n")
        items.forEach {
            sb.append(sanitize(it.display))
                .append('\t')
                .append(sanitize(it.translation))
                .append('\t')
                .append(sanitize(it.note))
                .append('\n')
        }
        return sb.toString()
    }

    fun normalize(raw: String): String = raw.trim().lowercase()

    private fun sanitize(s: String): String =
        s.replace("\t", " ").replace("\n", " ")

    private fun save(items: List<WordBookItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("word", it.word)
                    .put("display", it.display)
                    .put("translation", it.translation)
                    .put("srcLang", it.srcLang)
                    .put("tgtLang", it.tgtLang)
                    .put("note", it.note)
                    .put("mastery", it.mastery)
                    .put("hitCount", it.hitCount)
                    .put("addedTime", it.addedTime)
                    .put("lastReviewTime", it.lastReviewTime)
            )
        }
        sp.edit().putString(KEY_LIST, arr.toString()).apply()
    }

    companion object {
        private const val KEY_LIST = "items"

        fun masteryLabel(m: Int): String = when (m.coerceIn(0, 3)) {
            0 -> "新词"
            1 -> "模糊"
            2 -> "认识"
            else -> "熟练"
        }
    }
}
