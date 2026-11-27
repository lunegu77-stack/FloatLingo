package com.floatlingo.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.floatlingo.app.CaptureConsentActivity
import com.floatlingo.app.MainActivity
import com.floatlingo.app.R
import com.floatlingo.app.data.HistoryItem
import com.floatlingo.app.data.HistoryStore
import com.floatlingo.app.data.SettingsStore
import com.floatlingo.app.data.WordBookStore
import com.floatlingo.app.translate.DeepLTranslator
import com.floatlingo.app.translate.DeepSeekTranslator
import com.floatlingo.app.translate.GlmTranslator
import com.floatlingo.app.translate.MlKitTranslator
import com.floatlingo.app.translate.OpenAICompatTranslator
import com.floatlingo.app.translate.TranslateResult
import com.floatlingo.app.translate.TranslationEngine
import com.floatlingo.app.ui.BallView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions

/**
 * 悬浮球前台服务：悬浮球 / 模式菜单 / 输入条 / 翻译卡片 / 圈屏捕获 全部托管。
 * 单击悬浮球 → 弹出模式菜单（框选翻译 / 输入翻译）；长按 → 打开设置页。
 * 翻译卡片：可拖动、右下角手柄可缩放（尺寸持久化）、一键切换引擎重译。
 */
class FloatingService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var settings: SettingsStore
    private lateinit var history: HistoryStore
    private lateinit var wordBook: WordBookStore
    private val mainHandler = Handler(Looper.getMainLooper())
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var ballView: BallView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var menuView: View? = null
    private var inputView: View? = null
    private var cardView: View? = null
    private var cardParams: WindowManager.LayoutParams? = null

    // 当前卡片对应的查询状态
    private var currentSource: String? = null
    private var currentTranslation: String? = null
    private var engineCycle: List<TranslationEngine> = emptyList()
    private var engineCycleIndex = 0

    // 圈屏捕获状态
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: android.hardware.display.VirtualDisplay? = null
    private var imageReaderReal: android.media.ImageReader? = null
    private var selectorView: View? = null
    private var selectorParams: WindowManager.LayoutParams? = null
    private var captureTimeout: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this)
        history = HistoryStore(this)
        wordBook = WordBookStore(this)
        captureThread = HandlerThread("floatlingo-capture").apply { start() }
        captureHandler = Handler(captureThread!!.looper)
        startForegroundTyped(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        addBall()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_CARD -> {
                val text = intent.getStringExtra(EXTRA_TEXT).orEmpty().trim()
                if (text.isNotEmpty()) {
                    mainHandler.post { translateAndShowCard(text) }
                }
            }
            ACTION_START_CAPTURE -> {
                if (mediaProjection != null) {
                    // 已有授权会话：直接复用，不再弹系统授权框
                    startForegroundTyped(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    setupCaptureSession()
                } else {
                    startConsentActivity()
                }
            }
            ACTION_CAPTURE_CONSENT -> {
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Int.MIN_VALUE)
                val data = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA) as? Intent
                }
                if (code != Int.MIN_VALUE && data != null) beginCapture(code, data)
            }
            ACTION_STOP -> stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        cleanupCapture(clearProjection = true)
        removeView(ballView)
        removeView(menuView)
        removeView(inputView)
        removeView(cardView)
        captureThread?.quitSafely()
        super.onDestroy()
    }

    // ==================== 悬浮球 ====================

    private fun addBall() {
        val size = dp(settings.ballSizeDp)
        val view = BallView(this)
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            val metrics = screenMetrics()
            x = if (settings.ballSide == SettingsStore.SIDE_RIGHT) {
                metrics.widthPixels - size - dp(8)
            } else {
                dp(8)
            }
            y = metrics.heightPixels / 4
        }
        attachDragHandler(view, params, onTap = { toggleModesMenu() }, onLongPress = { openSettings() })
        wm.addView(view, params)
        ballView = view
        ballParams = params
    }

    // ==================== 模式菜单 ====================

    private fun toggleModesMenu() {
        if (menuView != null) {
            removeView(menuView)
            menuView = null
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.menu_modes, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            val metrics = screenMetrics()
            x = ((ballParams?.x ?: 0) + dp(settings.ballSizeDp) + dp(8))
                .coerceIn(0, metrics.widthPixels - dp(180))
            y = ballParams?.y ?: 0
        }
        view.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                closeMenu()
                true
            } else {
                false
            }
        }
        view.findViewById<Button>(R.id.btn_capture).setOnClickListener {
            closeMenu()
            startConsentActivity()
        }
        view.findViewById<Button>(R.id.btn_input).setOnClickListener {
            closeMenu()
            toggleInput()
        }
        wm.addView(view, params)
        menuView = view
    }

    private fun closeMenu() {
        removeView(menuView)
        menuView = null
    }

    // ==================== 圈屏捕获 ====================

    private fun startConsentActivity() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(this, CaptureConsentActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun beginCapture(resultCode: Int, data: Intent) {
        // Android 14 要求：携带 mediaProjection 类型的前台服务必须先于 getMediaProjection 启动
        startForegroundTyped(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val mpManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        runCatching {
            mediaProjection = mpManager.getMediaProjection(resultCode, data)?.also { proj ->
                proj.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        mainHandler.post {
                            cleanupCapture(clearProjection = true)
                            Toast.makeText(
                                this@FloatingService,
                                "屏幕投屏已停止，下次框选将重新申请授权",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }, mainHandler)
            } ?: error("系统返回空投影")
            setupCaptureSession()
        }.onFailure {
            Toast.makeText(this, "启动屏幕捕获失败：${it.message}", Toast.LENGTH_LONG).show()
            cleanupCapture()
        }
    }

    /** 用现有投影（或刚授权的新投影）重建抓屏通道并进入框选 */
    private fun setupCaptureSession() {
        runCatching {
            val metrics = screenMetrics()
            imageReaderReal = android.media.ImageReader.newInstance(
                metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 3
            )
            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "floatlingo-capture",
                metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReaderReal!!.surface, null, captureHandler,
            )
            showSelector(metrics)
            scheduleCaptureTimeout()
        }.onFailure {
            Toast.makeText(this, "重建屏幕捕获失败：${it.message}", Toast.LENGTH_LONG).show()
            cleanupCapture()
        }
    }

    private fun showSelector(metrics: DisplayMetrics) {
        val view = SelectorView(this) { rect, ok ->
            if (ok && rect != null) confirmCapture(rect) else cancelCapture()
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        wm.addView(view, params)
        selectorView = view
        selectorParams = params
    }

    private fun confirmCapture(rect: android.graphics.Rect) {
        // 框选完成立即撤下遮罩，识别在后台进行，屏幕恢复正常
        removeView(selectorView)
        selectorView = null
        selectorParams = null
        val handler = captureHandler ?: return
        handler.post { grabAndProcess(rect) }
    }

    private fun grabAndProcess(rect: android.graphics.Rect) {
        val reader = imageReaderReal
        if (reader == null) {
            mainHandler.post { cancelCapture() }
            return
        }
        var tries = 0
        while (true) {
            val img = reader.acquireLatestImage()
            if (img == null) {
                tries++
                if (tries >= 12) {
                    mainHandler.post {
                        cleanupCapture()
                        showCardMessage("画面采集超时，请重试")
                    }
                    return
                }
                runCatching { Thread.sleep(150) }
                continue
            }
            val full = img.toBitmap()
            img.close()
            val left = rect.left.coerceIn(0, full.width - 2)
            val top = rect.top.coerceIn(0, full.height - 2)
            val w = rect.width().coerceAtMost(full.width - left)
            val h = rect.height().coerceAtMost(full.height - top)
            val cropped = if (w > 1 && h > 1) {
                Bitmap.createBitmap(full, left, top, w, h)
            } else {
                full
            }
            mainHandler.post {
                releaseCaptureSurfaces()
                runOcrTranslate(cropped)
            }
            return
        }
    }

    private fun runOcrTranslate(bitmap: Bitmap) {
        currentSource = null
        currentTranslation = null
        ensureCard("（框选区域）", "⏳ 正在识别文字…")
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { vision ->
                recognizer.close()
                val text = vision.text.trim()
                if (text.isEmpty()) {
                    setCardMessage("未识别到文字，请框得再准一点（仅支持印刷体，手写笔迹无法识别）")
                } else {
                    translateAndShowCard(text)
                }
            }
            .addOnFailureListener {
                recognizer.close()
                setCardMessage("OCR 失败：${it.message}（OCR 同样依赖 Google 服务，无 GMS 设备请用输入模式）")
            }
    }

    private fun scheduleCaptureTimeout() {
        captureTimeout?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            if (selectorView != null) {
                cancelCapture()
                Toast.makeText(this, "45 秒未框选，已自动取消", Toast.LENGTH_SHORT).show()
            }
        }
        mainHandler.postDelayed(r, 45_000L)
        captureTimeout = r
    }

    private fun cancelCapture() {
        cleanupCapture()
    }

    private fun releaseCaptureSurfaces() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReaderReal?.close() }
        imageReaderReal = null
    }

    /**
     * 结束一轮捕获。默认保留投影授权（用户下次框选免授权）；
     * clearProjection=true 时彻底释放（服务销毁 / 用户在通知栏停止投屏）。
     */
    private fun cleanupCapture(clearProjection: Boolean = false) {
        captureTimeout?.let { mainHandler.removeCallbacks(it) }
        captureTimeout = null
        removeView(selectorView)
        selectorView = null
        selectorParams = null
        releaseCaptureSurfaces()
        if (clearProjection) {
            runCatching { mediaProjection?.stop() }
            mediaProjection = null
        }
    }

    // ==================== 输入条 ====================

    private fun toggleInput() {
        if (inputView != null) {
            removeView(inputView)
            inputView = null
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.input_bar, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM }

        val et = view.findViewById<EditText>(R.id.et_input)
        view.findViewById<Button>(R.id.btn_translate).setOnClickListener {
            val text = et.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "请先输入文本", Toast.LENGTH_SHORT).show()
            } else {
                removeView(inputView)
                inputView = null
                translateAndShowCard(text)
            }
        }
        view.findViewById<Button>(R.id.btn_close_input).setOnClickListener {
            removeView(inputView)
            inputView = null
        }
        wm.addView(view, params)
        inputView = view
    }

    // ==================== 翻译卡片 ====================

    private fun availableEngines(): List<TranslationEngine> {
        val list = mutableListOf<TranslationEngine>()
        if (settings.glmKey.isNotBlank()) {
            val base = if (settings.glmPlan == "coding") {
                GlmTranslator.GLM_BASE_CODING
            } else {
                GlmTranslator.GLM_BASE_STANDARD
            }
            list += GlmTranslator(base, settings.glmKey, settings.glmModel)
        }
        if (settings.deepseekKey.isNotBlank()) {
            list += DeepSeekTranslator(settings.deepseekKey, settings.deepseekModel)
        }
        if (settings.deeplKey.isNotBlank()) list += DeepLTranslator(settings.deeplKey)
        if (settings.openaiKey.isNotBlank()) {
            list += OpenAICompatTranslator(
                settings.openaiBaseUrl.trimEnd('/'), settings.openaiKey, settings.openaiModel
            )
        }
        list += MlKitTranslator(applicationContext)
        // 设置页选中的引擎固定排第一，保证「无法更换引擎」不再发生
        val wanted = settings.engineType
        return list.sortedByDescending { eng ->
            when (wanted) {
                SettingsStore.ENGINE_GLM -> eng is GlmTranslator
                SettingsStore.ENGINE_DEEPSEEK -> eng is DeepSeekTranslator
                SettingsStore.ENGINE_DEEPL -> eng is DeepLTranslator
                SettingsStore.ENGINE_OPENAI -> eng is OpenAICompatTranslator && eng !is GlmTranslator
                else -> eng is MlKitTranslator
            }
        }
    }

    private fun translateAndShowCard(text: String) {
        engineCycle = availableEngines()
        // 若用户曾在卡片上用「⇄ 引擎」手动选中过引擎，则跨查询保持该选择
        val idx = currentEngineOverride?.let { o -> engineCycle.indexOfFirst { it === o } } ?: -1
        engineCycleIndex = if (idx >= 0) idx else 0
        runTranslate(text, engineCycle[engineCycleIndex])
    }

    private fun runTranslate(text: String, engine: TranslationEngine) {
        currentSource = null
        currentTranslation = null
        ensureCard(text, "…", engine.displayName)
        val tvSource = cardView!!.findViewById<TextView>(R.id.tv_source)
        val tvTranslated = cardView!!.findViewById<TextView>(R.id.tv_translated)
        val tvEngine = cardView!!.findViewById<TextView>(R.id.tv_engine)
        cardView?.findViewById<Button>(R.id.btn_star)?.let {
            it.isEnabled = false
            it.text = "★ 收藏"
        }
        tvSource.text = text
        tvTranslated.text = "…"
        tvEngine.text = "翻译中 · ${engine.displayName}"

        engine.translate(text, settings.sourceLang, settings.targetLang) { result ->
            when (result) {
                is TranslateResult.Success -> {
                    tvTranslated.text = result.translated
                    tvEngine.text = engine.displayName
                    history.add(HistoryItem(text, result.translated, engine.displayName, System.currentTimeMillis()))
                    currentSource = text
                    currentTranslation = result.translated
                    cardView?.findViewById<Button>(R.id.btn_star)?.let { star ->
                        star.isEnabled = true
                        star.text = if (wordBook.isCollected(text)) "★ 已收藏" else "★ 收藏"
                    }
                }
                is TranslateResult.Failure -> {
                    tvTranslated.text = "⚠ ${result.message}"
                    tvEngine.text = engine.displayName
                }
            }
        }
    }

    private var currentEngineOverride: TranslationEngine? = null

    private fun ensureCard(source: String, translated: String, engineLabel: String = "浮译") {
        if (cardView != null) return
        val metrics = screenMetrics()
        val widthPx = dp(settings.cardWidthDp).coerceIn(dp(240), metrics.widthPixels - dp(16))
        val heightPx = dp(settings.cardHeightDp).coerceIn(dp(200), metrics.heightPixels - dp(120))
        val view = LayoutInflater.from(this).inflate(R.layout.card_translation, null)
        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            x = (metrics.widthPixels - widthPx - dp(12)).coerceAtLeast(dp(8))
            y = (metrics.heightPixels - heightPx - dp(64)).coerceAtLeast(dp(8))
        }

        view.findViewById<TextView>(R.id.tv_source).text = source
        view.findViewById<TextView>(R.id.tv_translated).text = translated
        view.findViewById<TextView>(R.id.tv_engine).text = engineLabel

        val starBtn = view.findViewById<Button>(R.id.btn_star)
        starBtn.isEnabled = false
        starBtn.setOnClickListener {
            val src = currentSource
            val tr = currentTranslation
            if (src == null || tr == null) return@setOnClickListener
            if (wordBook.isCollected(src)) {
                wordBook.remove(wordBook.normalize(src))
                starBtn.text = "★ 收藏"
                Toast.makeText(this, "已从单词本移除", Toast.LENGTH_SHORT).show()
            } else {
                wordBook.addOrUpdate(src, tr, settings.sourceLang, settings.targetLang)
                starBtn.text = "★ 已收藏"
                Toast.makeText(this, "已加入单词本", Toast.LENGTH_SHORT).show()
            }
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        view.findViewById<Button>(R.id.btn_copy).setOnClickListener {
            val translated1 = view.findViewById<TextView>(R.id.tv_translated).text.toString()
            clipboard.setPrimaryClip(ClipData.newPlainText("floatlingo", translated1))
            Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<Button>(R.id.btn_close).setOnClickListener {
            removeView(cardView)
            cardView = null
        }
        view.findViewById<Button>(R.id.btn_re).setOnClickListener {
            val src = currentSource ?: return@setOnClickListener
            val eng = currentEngineOverride
                ?: engineCycle.getOrNull(engineCycleIndex)
                ?: return@setOnClickListener
            runTranslate(src, eng)
        }
        view.findViewById<Button>(R.id.btn_engine).setOnClickListener {
            if (engineCycle.size <= 1) {
                Toast.makeText(this, "其他引擎未配置 Key，请在设置页填写后重启悬浮球", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            engineCycleIndex = (engineCycleIndex + 1) % engineCycle.size
            val eng = engineCycle[engineCycleIndex]
            currentEngineOverride = eng
            Toast.makeText(this, "已切换：${eng.displayName}", Toast.LENGTH_SHORT).show()
            currentSource?.let { runTranslate(it, eng) }
        }
        view.findViewById<TextView>(R.id.resize_handle)?.let { handle ->
            var downX = 0f
            var downY = 0f
            var origW = 0
            var origH = 0
            handle.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX
                        downY = e.rawY
                        origW = params.width
                        origH = params.height
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val m = screenMetrics()
                        params.width = (origW + (e.rawX - downX).toInt())
                            .coerceIn(dp(240), m.widthPixels - dp(16))
                        params.height = (origH + (e.rawY - downY).toInt())
                            .coerceIn(dp(200), m.heightPixels - dp(120))
                        runCatching { wm.updateViewLayout(view, params) }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val density = resources.displayMetrics.density
                        settings.cardWidthDp = (params.width / density).toInt()
                        settings.cardHeightDp = (params.height / density).toInt()
                        true
                    }
                    else -> false
                }
            }
        }

        attachDragHandler(view, params, onTap = { }, onLongPress = { openSettings() })
        wm.addView(view, params)
        cardView = view
        cardParams = params
    }

    private fun showCardMessage(message: String) {
        ensureCard("", message)
        cardView?.findViewById<TextView>(R.id.tv_translated)?.text = "⚠ $message"
        cardView?.findViewById<TextView>(R.id.tv_engine)?.text = "浮译"
    }

    private fun setCardMessage(message: String) {
        if (cardView == null) {
            showCardMessage(message)
            return
        }
        cardView?.findViewById<TextView>(R.id.tv_translated)?.text = "⚠ $message"
    }

    // ==================== 拖拽/点击手势 ====================

    private fun attachDragHandler(
        view: View,
        params: WindowManager.LayoutParams,
        onTap: () -> Unit,
        onLongPress: () -> Unit,
    ) {
        val touchSlop = resources.displayMetrics.density * 6f
        var downRawX = 0f
        var downRawY = 0f
        var origX = 0
        var origY = 0
        var moved = false
        var downAt = 0L

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    origX = params.x
                    origY = params.y
                    moved = false
                    downAt = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) moved = true
                    if (moved) {
                        val metrics = screenMetrics()
                        params.x = (origX + dx.toInt()).coerceIn(0, metrics.widthPixels - view.width)
                        params.y = (origY + dy.toInt()).coerceIn(0, metrics.heightPixels - view.height)
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val duration = System.currentTimeMillis() - downAt
                    if (!moved) {
                        if (duration < 400) onTap() else onLongPress()
                    }
                    true
                }
                else -> false
            }
        }
    }

    // ==================== 工具 ====================

    private fun removeView(view: View?) {
        if (view != null && view.isAttachedToWindow) {
            runCatching { wm.removeView(view) }
        }
    }

    private fun screenMetrics(): DisplayMetrics = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(it)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun openSettings() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
    }

    private fun startForegroundTyped(type: Int) {
        ensureNotificationChannel()
        val notification = buildNotification()
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                startForeground(NOTIF_ID, notification, type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION ->
                startForeground(NOTIF_ID, notification, type)
            else ->
                startForeground(NOTIF_ID, notification)
        }
    }

    companion object {
        const val ACTION_SHOW_CARD = "com.floatlingo.app.SHOW_CARD"
        const val ACTION_START_CAPTURE = "com.floatlingo.app.START_CAPTURE"
        const val ACTION_CAPTURE_CONSENT = "com.floatlingo.app.CAPTURE_CONSENT"
        const val ACTION_STOP = "com.floatlingo.app.STOP"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"
        private const val CHANNEL_ID = "floating_service"
        private const val NOTIF_ID = 1001
    }
}

/** 将 MediaProjection 输出的 Image（RGBA_8888，带行填充）转为 Bitmap */
private fun Image.toBitmap(): Bitmap {
    val plane = planes[0]
    val buffer = plane.buffer
    val pixelStride = plane.pixelStride
    val rowStride = plane.rowStride
    val rowPadding = rowStride - pixelStride * width
    val bmp = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
    bmp.copyPixelsFromBuffer(buffer)
    return if (rowPadding == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, width, height)
}

/** 全屏半透明选区视图：拖动画框，轻点取消 */
private class SelectorView(
    context: android.content.Context,
    val onFinished: (android.graphics.Rect?, Boolean) -> Unit,
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val dimPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.argb(120, 0, 0, 0)
    }
    private val strokePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 3f * density
        color = 0xFF3D5AFE.toInt()
    }
    private val fillPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.argb(40, 61, 90, 254)
    }
    private val hintPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 15f * density
        textAlign = android.graphics.Paint.Align.CENTER
    }
    private var start: PointF? = null
    private var rectF: RectF? = null

    init {
        isClickable = true
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
        rectF?.let {
            canvas.drawRect(it, fillPaint)
            canvas.drawRect(it, strokePaint)
        } ?: run {
            val fm = hintPaint.fontMetrics
            val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText("拖动框选要翻译的区域 · 轻点任意处取消", width / 2f, baseline, hintPaint)
        }
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            start = PointF(event.x, event.y)
            rectF = null
            invalidate()
            true
        }
        MotionEvent.ACTION_MOVE -> {
            start?.let { s ->
                rectF = RectF(
                    minOf(s.x, event.x), minOf(s.y, event.y),
                    maxOf(s.x, event.x), maxOf(s.y, event.y),
                )
                invalidate()
            }
            true
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            val r = rectF
            val valid = r != null && r.width() > 20f * density && r.height() > 12f * density
            rectF = null
            start = null
            if (valid && r != null) {
                onFinished(
                    android.graphics.Rect(
                        r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()
                    ),
                    true,
                )
            } else {
                onFinished(null, false)
            }
            true
        }
        else -> false
    }
}
