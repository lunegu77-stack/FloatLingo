package com.floatlingo.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.floatlingo.app.data.HistoryItem
import com.floatlingo.app.data.HistoryStore
import com.floatlingo.app.data.SettingsStore
import com.floatlingo.app.data.WordBookItem
import com.floatlingo.app.data.WordBookStore
import com.floatlingo.app.service.FloatingService
import com.floatlingo.app.translate.EngineRegistry
import com.floatlingo.app.translate.TestResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                MainScreen()
            }
        }
    }
}

@Composable
private fun MainScreen() {
    var tab by remember { mutableStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("翻译设置") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("单词本") })
        }
        if (tab == 0) SettingsScreen() else WordBookScreen()
    }
}

// ============================================================
// Tab 1：翻译设置（Phase 1 功能，保持不变）
// ============================================================

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var engineType by remember { mutableStateOf(store.engineType) }
    var ballSize by remember { mutableStateOf(store.ballSizeDp.toFloat()) }
    var sideLeft by remember { mutableStateOf(store.ballSide == SettingsStore.SIDE_LEFT) }
    var sourceLang by remember { mutableStateOf(store.sourceLang) }
    var targetLang by remember { mutableStateOf(store.targetLang) }
    var deeplKey by remember { mutableStateOf(store.deeplKey) }
    var openaiBase by remember { mutableStateOf(store.openaiBaseUrl) }
    var openaiKey by remember { mutableStateOf(store.openaiKey) }
    var openaiModel by remember { mutableStateOf(store.openaiModel) }
    var glmKey by remember { mutableStateOf(store.glmKey) }
    var glmModel by remember { mutableStateOf(store.glmModel) }
    var glmPlan by remember { mutableStateOf(store.glmPlan) }
    var deepseekKey by remember { mutableStateOf(store.deepseekKey) }
    var deepseekModel by remember { mutableStateOf(store.deepseekModel) }

    var testStatus by remember { mutableStateOf<String?>(null) }
    var testLoading by remember { mutableStateOf(false) }
    val availableModels = remember { mutableStateListOf<String>() }
    LaunchedEffect(engineType) {
        availableModels.clear()
        testStatus = null
    }

    val history = remember { mutableStateListOf<HistoryItem>() }
    LaunchedEffect(Unit) {
        history.clear()
        history.addAll(HistoryStore(context).load())
    }

    fun saveEngine() {
        store.engineType = engineType
        store.ballSizeDp = ballSize.toInt()
        store.ballSide = if (sideLeft) SettingsStore.SIDE_LEFT else SettingsStore.SIDE_RIGHT
        store.sourceLang = sourceLang
        store.targetLang = targetLang
        store.deeplKey = deeplKey
        store.openaiBaseUrl = openaiBase
        store.openaiKey = openaiKey
        store.openaiModel = openaiModel
        store.glmKey = glmKey
        store.glmModel = glmModel
        store.glmPlan = glmPlan
        store.deepseekKey = deepseekKey
        store.deepseekModel = deepseekModel
    }

    fun startService() {
        if (!Settings.canDrawOverlays(context)) {
            Toast.makeText(context, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show()
            return
        }
        saveEngine()
        ContextCompat.startForegroundService(context, Intent(context, FloatingService::class.java))
        Toast.makeText(context, "悬浮球已启动", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("浮译 FloatLingo", style = MaterialTheme.typography.headlineMedium)
        Text(
            "悬浮球翻译 · 分享取词 + 手动输入 + 单词本",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))

        // ---- 权限与服务 ----
        SectionTitle("① 权限与悬浮球")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = hasOverlay, onCheckedChange = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
            })
            Spacer(Modifier.width(8.dp))
            Text(if (hasOverlay) "悬浮窗权限已授予" else "悬浮窗权限未授予（点击开关去授权）")
        }
        Spacer(Modifier.height(8.dp))
        Row {
            Button(onClick = { startService() }) { Text("启动悬浮球") }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = {
                context.stopService(Intent(context, FloatingService::class.java))
                Toast.makeText(context, "悬浮球已关闭", Toast.LENGTH_SHORT).show()
            }) { Text("关闭悬浮球") }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { hasOverlay = Settings.canDrawOverlays(context) }) {
                Text("刷新状态")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "用法：在 StarNote 里选中文字 → 分享 → 浮译；或单击悬浮球粘贴文本翻译；长按悬浮球打开本页。卡片上点「★ 收藏」把生词加入单词本。",
            style = MaterialTheme.typography.bodySmall,
        )

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ---- 翻译引擎 ----
        SectionTitle("② 翻译引擎")
        EngineRadio("ML Kit 离线翻译（免费·无网可用·首次需下模型）", SettingsStore.ENGINE_MLKIT, engineType) {
            engineType = it
        }
        EngineRadio("DeepL（质量好·需自备 API Key）", SettingsStore.ENGINE_DEEPL, engineType) {
            engineType = it
        }
        EngineRadio("LLM / OpenAI 兼容接口（可润色·需 Key）", SettingsStore.ENGINE_OPENAI, engineType) {
            engineType = it
        }
        EngineRadio("智谱 GLM（国内直连·有免费 flash 模型）", SettingsStore.ENGINE_GLM, engineType) {
            engineType = it
        }
        EngineRadio("DeepSeek（国内直连·chat / reasoner）", SettingsStore.ENGINE_DEEPSEEK, engineType) {
            engineType = it
        }

        if (engineType == SettingsStore.ENGINE_DEEPL) {
            LabeledField("DeepL API Key（免费 Key 以 :fx 结尾）", deeplKey) { deeplKey = it }
        }
        if (engineType == SettingsStore.ENGINE_OPENAI) {
            LabeledField("Base URL", openaiBase) { openaiBase = it }
            LabeledField("API Key", openaiKey) { openaiKey = it }
            LabeledField("模型名（如 gpt-4o-mini）", openaiModel) { openaiModel = it }
            if (availableModels.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("已自动识别的模型", style = MaterialTheme.typography.labelMedium)
                ModelChips(
                    models = availableModels,
                    selected = openaiModel,
                    onSelect = { openaiModel = it; store.openaiModel = it },
                )
            }
        }
        if (engineType == SettingsStore.ENGINE_GLM) {
            LabeledField("智谱 GLM API Key", glmKey) { glmKey = it }
            Spacer(Modifier.height(4.dp))
            Text(
                "接入方式（订阅了 Coding Plan 请选 Coding Plan，否则会被官方判定 Key 无效/过期）",
                style = MaterialTheme.typography.labelMedium,
            )
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf("standard" to "标准 API", "coding" to "Coding Plan").forEach { (code, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = glmPlan == code,
                            onClick = {
                                glmPlan = code
                                store.glmPlan = code
                                testStatus = null
                            },
                        )
                        Text(label, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text("选择模型", style = MaterialTheme.typography.labelMedium)
            ModelChips(
                models = SettingsStore.GLM_MODELS + availableModels.filter { it !in SettingsStore.GLM_MODELS },
                selected = glmModel,
                onSelect = { glmModel = it; store.glmModel = it },
            )
        }
        if (engineType == SettingsStore.ENGINE_DEEPSEEK) {
            LabeledField("DeepSeek API Key", deepseekKey) { deepseekKey = it }
            Spacer(Modifier.height(4.dp))
            Text("选择模型", style = MaterialTheme.typography.labelMedium)
            ModelChips(
                models = SettingsStore.DEEPSEEK_MODELS + availableModels.filter { it !in SettingsStore.DEEPSEEK_MODELS },
                selected = deepseekModel,
                onSelect = { deepseekModel = it; store.deepseekModel = it },
            )
        }

        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            saveEngine()
            testLoading = true
            testStatus = null
            EngineRegistry.create(context, store).test { r ->
                testLoading = false
                when (r) {
                    is TestResult.Success -> {
                        testStatus = "✓ ${r.message}"
                        r.models?.let { models ->
                            if (models.isNotEmpty()) {
                                availableModels.clear()
                                availableModels.addAll(models)
                            }
                        }
                    }
                    is TestResult.Failure -> testStatus = "✗ ${r.message}"
                }
            }
        }) { Text(if (testLoading) "测试中…" else "🔌 测试连接（确认接入）") }
        testStatus?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ---- 语言方向 ----
        SectionTitle("③ 语言方向")
        Text("源语言", style = MaterialTheme.typography.labelMedium)
        LangChips(
            options = SettingsStore.LANG_MAP,
            selected = sourceLang,
        ) { sourceLang = it }
        Spacer(Modifier.height(8.dp))
        Text("目标语言", style = MaterialTheme.typography.labelMedium)
        LangChips(
            options = SettingsStore.LANG_MAP.filterKeys { it != SettingsStore.LANG_AUTO },
            selected = targetLang,
        ) { targetLang = it }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ---- 悬浮球外观 ----
        SectionTitle("④ 悬浮球外观")
        Text("大小：${ballSize.toInt()}dp")
        Slider(
            value = ballSize,
            onValueChange = { ballSize = it },
            valueRange = 40f..80f,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = sideLeft, onCheckedChange = { sideLeft = it })
            Spacer(Modifier.width(8.dp))
            Text(if (sideLeft) "默认停靠左侧" else "默认停靠右侧")
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            saveEngine()
            Toast.makeText(context, "已保存（引擎 / 语言设置即时生效）", Toast.LENGTH_SHORT).show()
        }) { Text("保存设置") }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ---- 历史记录 ----
        SectionTitle("⑤ 翻译历史（${history.size}）")
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        history.forEach { item ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(item.text, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                Text(
                    "→ ${item.translated}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${item.engine} · ${SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(item.time))}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = {
                        clipboard.setPrimaryClip(ClipData.newPlainText("floatlingo", item.translated))
                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                    }) { Text("复制") }
                }
            }
            HorizontalDivider()
        }
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                HistoryStore(context).clear()
                history.clear()
            }) { Text("清空历史") }
        }
        Spacer(Modifier.height(32.dp))
    }
}

// ============================================================
// Tab 2：单词本（收藏 / 搜索 / 详情 / 闪卡复习 / 导出）
// ============================================================

@Composable
private fun WordBookScreen() {
    val context = LocalContext.current
    val store = remember { WordBookStore(context) }

    val items = remember { mutableStateListOf<WordBookItem>() }
    var search by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<WordBookItem?>(null) }

    var reviewing by remember { mutableStateOf(false) }
    val reviewQueue = remember { mutableStateListOf<WordBookItem>() }
    var reviewIndex by remember { mutableStateOf(0) }
    var revealed by remember { mutableStateOf(false) }

    fun reload() {
        items.clear()
        items.addAll(store.load())
    }

    LaunchedEffect(Unit) { reload() }

    fun startReview() {
        val queue = store.reviewQueue(limit = 20)
        if (queue.isEmpty()) {
            Toast.makeText(context, "单词本还是空的，先去卡片上收藏几个词吧", Toast.LENGTH_SHORT).show()
            return
        }
        reviewQueue.clear()
        reviewQueue.addAll(queue)
        reviewIndex = 0
        revealed = false
        reviewing = true
    }

    fun exportTsv() {
        val list = store.load()
        if (list.isEmpty()) {
            Toast.makeText(context, "单词本是空的，没有可导出的内容", Toast.LENGTH_SHORT).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "FloatLingo 单词本")
            .putExtra(Intent.EXTRA_TEXT, store.exportTsv(list))
        context.startActivity(Intent.createChooser(send, "导出单词本 TSV"))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("单词本", style = MaterialTheme.typography.headlineMedium)
        Text(
            "共 ${items.size} 个词 · 点击条目查看详情",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))

        Row {
            Button(onClick = { startReview() }) { Text("开始复习") }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { exportTsv() }) { Text("导出 TSV") }
        }
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("搜索单词 / 释义 / 备注") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))

        val filtered = items.filter {
            search.isBlank() ||
                it.word.contains(search, ignoreCase = true) ||
                it.display.contains(search, ignoreCase = true) ||
                it.translation.contains(search, ignoreCase = true) ||
                it.note.contains(search, ignoreCase = true)
        }

        if (filtered.isEmpty()) {
            Text(
                if (items.isEmpty()) "还没有收藏。翻译卡片上点「★ 收藏」即可加入。"
                else "没有匹配“$search”的词条",
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        filtered.forEach { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { detail = item }
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    item.display,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    item.translation,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                )
                Text(
                    "★命中${item.hitCount}次 · ${WordBookStore.masteryLabel(item.mastery)}" +
                        " · ${SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(item.addedTime))}" +
                        if (item.note.isNotBlank()) " · 📝" else "",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            HorizontalDivider()
        }
        Spacer(Modifier.height(32.dp))
    }

    // ---- 词条详情弹窗 ----
    detail?.let { item ->
        WordDetailDialog(
            item = item,
            onSave = { updated ->
                store.update(updated)
                reload()
            },
            onDelete = { target ->
                store.remove(target.word)
                reload()
                Toast.makeText(context, "已删除「${target.display}」", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { detail = null },
        )
    }

    // ---- 闪卡复习弹窗 ----
    if (reviewing && reviewQueue.isNotEmpty()) {
        val card = reviewQueue[reviewIndex]
        FlashcardDialog(
            item = card,
            index = reviewIndex,
            total = reviewQueue.size,
            revealed = revealed,
            onReveal = { revealed = true },
            onGrade = { known ->
                store.recordReview(card.word, known)
                if (reviewIndex + 1 >= reviewQueue.size) {
                    reviewing = false
                    revealed = false
                    Toast.makeText(context, "本轮复习完成，共 ${reviewQueue.size} 张", Toast.LENGTH_SHORT).show()
                    reload()
                } else {
                    reviewIndex += 1
                    revealed = false
                }
            },
            onDismiss = {
                reviewing = false
                revealed = false
                reload()
            },
        )
    }
}

@Composable
private fun WordDetailDialog(
    item: WordBookItem,
    onSave: (WordBookItem) -> Unit,
    onDelete: (WordBookItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by remember(item.word) { mutableStateOf(item.note) }
    var mastery by remember(item.word) { mutableStateOf(item.mastery) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.display) },
        text = {
            Column {
                Text(item.translation, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "命中 ${item.hitCount} 次 · 收藏于 ${SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(item.addedTime))}",
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(12.dp))
                Text("掌握程度", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    (0..3).forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = mastery == m, onClick = { mastery = m })
                            Text(WordBookStore.masteryLabel(m), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（词根 / 例句 / 助记）") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(item.copy(note = note, mastery = mastery))
                onDismiss()
            }) { Text("保存") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onDelete(item)
                    onDismiss()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}

@Composable
private fun FlashcardDialog(
    item: WordBookItem,
    index: Int,
    total: Int,
    revealed: Boolean,
    onReveal: () -> Unit,
    onGrade: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("复习 ${index + 1}/$total · ${WordBookStore.masteryLabel(item.mastery)}") },
        text = {
            Column {
                Text(item.display, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                if (revealed) {
                    Text(item.translation, style = MaterialTheme.typography.bodyLarge)
                    if (item.note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("备注：${item.note}", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        "先在心里回忆释义，再点「显示释义」对照。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            if (!revealed) {
                Button(onClick = onReveal) { Text("显示释义") }
            } else {
                Button(onClick = { onGrade(true) }) { Text("认识 ✓") }
            }
        },
        dismissButton = {
            if (revealed) {
                OutlinedButton(onClick = { onGrade(false) }) { Text("再看看 ✗") }
            }
        },
    )
}

// ============================================================
// 通用小组件
// ============================================================

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun EngineRadio(label: String, value: String, current: String, onSelect: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = current == value, onClick = { onSelect(value) })
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LangChips(
    options: Map<String, String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (code, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected == code, onClick = { onSelect(code) })
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun LabeledField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        singleLine = true,
    )
}

@Composable
private fun ModelChips(models: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        models.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected == m, onClick = { onSelect(m) })
                Text(m, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
