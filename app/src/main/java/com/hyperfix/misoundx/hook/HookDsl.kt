package com.hyperfix.misoundx.hook

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import com.hyperfix.misoundx.core.HookLog

/**
 * Hook DSL —— 替代 HyperCeiler 的 `x4` 基类。
 *
 * 设计原则：
 *  1. **方法名与 x4 对齐**（chain / chainAllMethods / callMethod / getObjectField …），
 *     这样从 HyperCeiler 迁移规则时只需换 import，业务代码基本不动，便于逐行对照"功能等价"；
 *  2. 每个入口失败只记日志不抛异常：单个 hook 点漂移不应拖垮整个模块；
 *  3. 类查找支持**多候选**（类名在 OS 版本间会变），全失败才返回 null。
 */
object HookDsl {

    /** 按候选顺序找类，返回第一个存在的；全部失败返回 null 并记一条 W */
    fun findClass(classLoader: ClassLoader?, vararg candidates: String): Class<*>? {
        if (classLoader == null) return null
        for (name in candidates) {
            val c = runCatching { XposedHelpers.findClass(name, classLoader) }.getOrNull()
            if (c != null) return c
        }
        HookLog.w("DSL", "类未找到，候选=${candidates.joinToString()}")
        return null
    }

    /** 按方法名挂全部重载 */
    fun chainAllMethods(clazz: Class<*>, methodName: String, callback: XC_MethodHook): Int =
        runCatching { XposedBridge.hookAllMethods(clazz, methodName, callback).size }
            .getOrElse {
                HookLog.w("DSL", "chainAllMethods(${clazz.simpleName}#$methodName) 失败：${it.javaClass.simpleName}")
                0
            }

    /** 按参数类型精确挂载（参数用 Class 对象给出） */
    fun findAndChain(clazz: Class<*>, methodName: String, vararg typesAndCallback: Any): Boolean =
        runCatching {
            XposedHelpers.findAndHookMethod(clazz, methodName, *typesAndCallback)
            true
        }.getOrElse {
            HookLog.w("DSL", "findAndChain(${clazz.simpleName}#$methodName) 失败：${it.javaClass.simpleName}")
            false
        }

    fun callMethod(obj: Any?, methodName: String, vararg args: Any?): Any? =
        runCatching { XposedHelpers.callMethod(obj, methodName, *args) }
            .getOrElse {
                HookLog.w("DSL", "callMethod($methodName) 失败：${it.javaClass.simpleName}")
                null
            }

    fun callStaticMethod(clazz: Class<*>?, methodName: String, vararg args: Any?): Any? =
        runCatching { XposedHelpers.callStaticMethod(clazz, methodName, *args) }
            .getOrElse {
                HookLog.w("DSL", "callStaticMethod($methodName) 失败：${it.javaClass.simpleName}")
                null
            }

    fun getObjectField(obj: Any?, fieldName: String): Any? =
        runCatching { XposedHelpers.getObjectField(obj, fieldName) }.getOrNull()

    fun setObjectField(obj: Any?, fieldName: String, value: Any?) {
        runCatching { XposedHelpers.setObjectField(obj, fieldName, value) }
            .onFailure { HookLog.w("DSL", "setObjectField($fieldName) 失败：${it.javaClass.simpleName}") }
    }

    /**
     * 包裹一次 hook 安装：任何异常只记日志。
     * 对应 x4 的 debugProtect 语义 —— 单点失败绝不影响其余 hook。
     */
    fun debugProtect(tag: String, block: () -> Unit) {
        runCatching(block).onFailure {
            HookLog.w("DSL", "$tag 异常：${it.javaClass.simpleName}: ${it.message}")
        }
    }
}
