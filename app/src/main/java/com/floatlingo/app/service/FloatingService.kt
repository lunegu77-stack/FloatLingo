package com.floatlingo.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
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
import com.floatlingo.app.MainActivity
import com.floatlingo.app.R
import com.floatlingo.app.data.HistoryItem
import com.floatlingo.app.data.HistoryStore
import com.floatlingo.app.data.SettingsStore
import com.floatlingo.app.data.WordBookStore
import com.floatlingo.app.translate.EngineRegistry
import com.floatlingo.app.translate.TranslateResult
import com.floatlingo.app.ui.BallView

/**
 * 悬浮球前台服务：托管悬浮球、输入条、翻译卡片三个系统级窗口。
 * Phase 1 交互：
 *  - 单击悬浮球 → 弹出输入条（长按粘贴文本后翻译）
 *  - 长按悬浮球 → 打开设置页
 *  - 分享/选中文字 → 直接弹出翻译卡片
 */
class FloatingService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var settings: SettingsStore
    private lateinit var history: HistoryStore
    private lateinit var wordBook: WordBookStore
    private val mainHandler = Handler(Looper.getMainLooper())

    private var ballView: BallView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var inputView: View? = null
    private var inputParams: WindowManager.LayoutParams? = null
    private var cardView: View? = null
    private var cardParams: WindowManager.LayoutParams? = null

    // 当前卡片对应的查询结果，收藏按钮使用；翻译失败时保持 null（按钮置灰）
    private var currentSource: String? = null
    private var currentTranslation: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = SettingsStore(this)
        history = HistoryStore(this)
        wordBook = WordBookStore(this)
        startForegroundWithType()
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
            ACTION_STOP -> stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        removeView(ballView)
        removeView(inputView)
        removeView(cardView)
        super.onDestroy()
    }

    // ---------- 悬浮球 ----------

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
        attachDragHandler(view, params, onTap = { toggleInput() }, onLongPress = { openSettings() })
        wm.addView(view, params)
        ballView = view
        ballParams = params
    }

    // ---------- 输入条 ----------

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
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, // 焦点给输入框，外部触摸穿透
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
        inputParams = params
    }

    // ---------- 翻译卡片 ----------

    private fun translateAndShowCard(text: String) {
        currentSource = null
        currentTranslation = null
        if (cardView == null) showCardView(text, "正在翻译…", settings.engineType)
        val tvSource = cardView!!.findViewById<TextView>(R.id.tv_source)
        val tvTranslated = cardView!!.findViewById<TextView>(R.id.tv_translated)
        val tvEngine = cardView!!.findViewById<TextView>(R.id.tv_engine)
        cardView?.findViewById<Button>(R.id.btn_star)?.let {
            it.isEnabled = false
            it.text = "★ 收藏"
        }
        tvSource.text = text
        tvTranslated.text = "…"
        tvEngine.text = "翻译中 · ${engineDisplayName()}"

        EngineRegistry.create(this, settings).translate(text, settings.sourceLang, settings.targetLang) { result ->
            when (result) {
                is TranslateResult.Success -> {
                    tvTranslated.text = result.translated
                    tvEngine.text = engineDisplayName()
                    history.add(HistoryItem(text, result.translated, engineDisplayName(), System.currentTimeMillis()))
                    currentSource = text
                    currentTranslation = result.translated
                    cardView?.findViewById<Button>(R.id.btn_star)?.let { star ->
                        star.isEnabled = true
                        star.text = if (wordBook.isCollected(text)) "★ 已收藏" else "★ 收藏"
                    }
                }
                is TranslateResult.Failure -> {
                    tvTranslated.text = "⚠ ${result.message}"
                    tvEngine.text = engineDisplayName()
                }
            }
        }
    }

    private fun showCardView(source: String, translated: String, engineLabel: String) {
        removeView(cardView)
        val view = LayoutInflater.from(this).inflate(R.layout.card_translation, null)
        val metrics = screenMetrics()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.TOP
            x = (metrics.widthPixels - dp(320) - dp(12)).coerceAtLeast(dp(8))
            y = metrics.heightPixels - dp(320)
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
            Toast.makeText(this, "已复制译文", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<Button>(R.id.btn_close).setOnClickListener {
            removeView(cardView)
            cardView = null
        }

        attachDragHandler(view, params, onTap = { }, onLongPress = { openSettings() })
        wm.addView(view, params)
        cardView = view
        cardParams = params
    }

    private fun engineDisplayName(): String =
        EngineRegistry.create(this, settings).displayName

    // ---------- 拖拽/点击手势 ----------

    /**
     * 统一手势：拖动更新窗口坐标；未移动时短按触发 onTap，长按触发 onLongPress。
     */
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

    // ---------- 工具 ----------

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
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun startForegroundWithType() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            manager.createNotificationChannel(channel)
        }
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    companion object {
        const val ACTION_SHOW_CARD = "com.floatlingo.app.SHOW_CARD"
        const val ACTION_STOP = "com.floatlingo.app.STOP"
        const val EXTRA_TEXT = "extra_text"
        private const val CHANNEL_ID = "floating_service"
        private const val NOTIF_ID = 1001
    }
}
