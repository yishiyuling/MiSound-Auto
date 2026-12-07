package com.hyperfix.misoundx.ui

import android.app.Activity
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 触感反馈的**单一入口**。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/Haptics.kt`：
 * 全模块按钮走同一个入口，并把"什么时候不该振"写进代码注释，
 * 避免后来者在别的分支又补一次、导致一次点击振两下。
 *
 * 【用哪一档】[HapticFeedbackConstants.CONTEXT_CLICK]。
 * 它语义就是"点击了一个控件"，比 LONG_PRESS 轻、比 KEYBOARD_TAP 更像按钮，
 * 和系统按钮点一下的手感是同一档。
 *
 * 【为什么走 performHapticFeedback 而不是 Vibrator】
 *  1. 无需 `VIBRATE` 权限；
 *  2. 尊重系统的「触感反馈」总开关 —— 用户关掉全局触感就不振，这才是该有的行为。
 *
 * 【什么时候不要调】
 *  Android 的 `Switch` / `CheckBox` 内部**已经各自振过一次**（toggle 时）。
 *  在它们的 `onCheckedChange` 里再补一次 = 一次点击连振两下，**不要这么做**。
 *  但"点整行"是另一条路（被子组件消费时不触发），那条路上补触感是正确的。
 *
 * 约定：[click] 写在 onClick 的**第一行** —— 振动代表"这个按钮被按了"，
 * 与后面的业务是否成立（比如忙碌时被拦下）无关。
 */
object Haptics {

    /** 在 Activity 上触发一次点击触感 */
    fun click(activity: Activity) {
        runCatching {
            activity.window?.decorView
                ?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** 在任意 View 上触发（供 Binder 使用，不必持有 Activity） */
    fun click(view: View) {
        runCatching {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }
}
