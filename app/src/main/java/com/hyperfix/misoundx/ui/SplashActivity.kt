package com.hyperfix.misoundx.ui

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.hyperfix.misoundx.R

/**
 * 启动遮罩：与首帧同色的纯色，按住到"进程创建满 400ms"再进主页。
 *
 * 目的是让系统图标展开动画播完，避免"图标一闪就换页"的跳变。
 * 计时从进程创建算起（不是 Activity 创建），这样冷/热启动都不会额外等待。
 */
class SplashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val start = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Process.getStartElapsedRealtime()
        } else {
            SystemClock.elapsedRealtime()
        }
        val waited = SystemClock.elapsedRealtime() - start
        val remain = (UiMetrics.LAUNCH_HOLD_MS - waited).coerceIn(0L, UiMetrics.LAUNCH_HOLD_MS)

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(0, 0)
            finish()
            overridePendingTransition(0, 0)
        }, remain)
    }

    override fun onBackPressed() {
        // 遮罩期间忽略返回，避免停在空白页
    }
}
