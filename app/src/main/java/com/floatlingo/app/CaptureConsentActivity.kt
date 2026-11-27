package com.floatlingo.app

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import com.floatlingo.app.service.FloatingService

/**
 * 透明中转页：发起系统屏幕录制授权弹窗，
 * 用户同意后把授权结果转交悬浮球服务开始圈屏，然后立即退出。
 * Android 10+ 要求每次框选都重新授权，属系统限制。
 */
class CaptureConsentActivity : ComponentActivity() {

    private val requestKey = 4001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), requestKey)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestKey && resultCode == RESULT_OK && data != null) {
            ContextCompat.startForegroundService(
                this,
                Intent(this, FloatingService::class.java)
                    .setAction(FloatingService.ACTION_CAPTURE_CONSENT)
                    .putExtra(FloatingService.EXTRA_RESULT_CODE, resultCode)
                    .putExtra(FloatingService.EXTRA_DATA, data),
            )
        } else {
            Toast.makeText(this, "未授权屏幕录制，已取消框选", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
