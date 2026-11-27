package com.floatlingo.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import com.floatlingo.app.service.FloatingService

/**
 * 透明中转页：接收系统分享（ACTION_SEND）或选中文字（ACTION_PROCESS_TEXT），
 * 把文本转交悬浮球服务显示翻译卡片，然后立即 finish，不闪黑屏。
 */
class TranslateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: ""

        if (text.isBlank()) {
            finish()
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先授予浮译“显示在其他应用上层”权限", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        val serviceIntent = Intent(this, FloatingService::class.java)
            .setAction(FloatingService.ACTION_SHOW_CARD)
            .putExtra(FloatingService.EXTRA_TEXT, text)
        ContextCompat.startForegroundService(this, serviceIntent)
        finish()
    }
}
