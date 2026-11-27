# 浮译 FloatLingo

安卓平板悬浮球翻译工具。专为配合 StarNote 等笔记应用使用设计：
悬浮在任意 App 上方，支持三种取词方式：

1. **分享取词**：在 StarNote / 任意 App 选中文字 → 分享 → 「浮译」
2. **框选取词**：单击悬浮球 → 「框选翻译」→ 授权屏幕录制 → 拖动框选区域 → OCR 识别并翻译
3. **手动取词**：单击悬浮球 → 「输入翻译」→ 长按粘贴文本 → 翻译

长按悬浮球可随时打开设置页。翻译卡片可拖动、右下角手柄可缩放（尺寸自动记忆），
卡片上可一键切换已配置的翻译引擎并重译。

## 单词本

- 翻译卡片点「★ 收藏」收藏生词，重复查询自动累计命中次数（按词去重）
- 主界面「单词本」Tab：搜索、备注、掌握度管理（新词 → 模糊 → 认识 → 熟练）
- 闪卡复习：掌握度低 + 最久未复习的优先出牌，每轮 20 张，「认识 / 再看看」自评
- 一键导出 TSV（`单词\t释义\t备注`），可直接导入 Anki

## 翻译引擎（可切换）

| 引擎 | 费用 | 特点 |
|---|---|---|
| ML Kit 离线翻译 | 免费 | 完全离线，首次使用某语言对需联网下载模型；无 GMS 设备（部分 BOOX）可能不可用 |
| DeepL | 自备 Key | 质量好，免费 Key 以 `:fx` 结尾自动走免费接口 |
| LLM（OpenAI 兼容） | 自备 Key | 支持任意 OpenAI 兼容端点（含 Ollama 本地模型），可润色、术语一致 |
| 智谱 GLM | 自备 Key | 国内直连（open.bigmodel.cn），有免费 glm-4-flash 模型 |

每个引擎都支持设置页「🔌 测试连接」一键验证接入；OpenAI 兼容端点会自动拉取可用模型列表供选择。

## 构建运行

1. 用 Android Studio（Ladybug 或更新版本）打开本目录，等待 Gradle Sync 完成
2. 连接安卓平板（开启 USB 调试），点击 Run
3. 首次启动：授予「显示在其他应用上层」权限 → 启动悬浮球
4. 在 StarNote 里选中文本 → 分享 → 浮译，即可看到翻译卡片

## 目录结构

```
app/src/main/java/com/floatlingo/app/
├── MainActivity.kt          # 主界面：翻译设置 Tab + 单词本 Tab（Compose）
├── TranslateActivity.kt     # 透明中转页：接收分享/选中文本
├── service/FloatingService.kt  # 悬浮球前台服务：悬浮球+输入条+翻译卡片
├── ui/BallView.kt           # 自绘悬浮球
├── translate/               # 翻译引擎抽象 + ML Kit / DeepL / LLM 实现
└── data/                    # 设置 / 历史 / 单词本存储（SharedPreferences）
```

## Phase 2 规划

- MediaProjection 圈屏 OCR（ML Kit Text Recognition）+ 圈选区域修正
- 译文卡片钉住模式
- BOOX 电纸屏低刷新模式
