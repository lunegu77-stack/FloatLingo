package com.floatlingo.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryItem(
    val text: String,
    val translated: String,
    val engine: String,
    val time: Long,
)

/**
 * 历史记录：SharedPreferences 内存 JSON 数组，上限 100 条，最新在前。
 */
class HistoryStore(context: Context) {

    private val sp = context.getSharedPreferences("floatlingo_history", Context.MODE_PRIVATE)

    fun load(): MutableList<HistoryItem> {
        val raw = sp.getString(KEY_LIST, "[]") ?: "[]"
        val out = mutableListOf<HistoryItem>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    HistoryItem(
                        text = o.optString("text"),
                        translated = o.optString("translated"),
                        engine = o.optString("engine"),
                        time = o.optLong("time"),
                    )
                )
            }
        }
        return out
    }

    fun add(item: HistoryItem) {
        val list = load()
        list.add(0, item)
        save(list.take(MAX))
    }

    fun clear() = save(emptyList())

    private fun save(items: List<HistoryItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("text", it.text)
                    .put("translated", it.translated)
                    .put("engine", it.engine)
                    .put("time", it.time)
            )
        }
        sp.edit().putString(KEY_LIST, arr.toString()).apply()
    }

    companion object {
        private const val KEY_LIST = "items"
        private const val MAX = 100
    }
}
