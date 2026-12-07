#!/system/bin/sh
# 只读排查脚本：不会注入任何进程、不修改系统框架、不改任何文件。
# 用法：
#   adb push tools/verify_injection.sh /data/local/tmp/ && adb shell sh /data/local/tmp/verify_injection.sh
#   或 root 终端：sh /sdcard/verify_injection.sh
#
# 适用的正是"只有临时 root、没有系统级注入能力"的环境：
# 它只读 /proc、pm、logcat，用来判断 LSPosed 有没有把模块装进目标进程。

MODULE_PKG="com.hyperfix.misoundx"
TARGET_PKG="com.miui.misound"
TAG="MisoundFix"

echo "===== 1. LSPosed 是否存在 ====="
pm list packages 2>/dev/null | grep -i lsposed || echo "  (未发现 lsposed 包)"
ls -d /data/adb/lspd 2>/dev/null && echo "  /data/adb/lspd 存在" || echo "  (无 /data/adb/lspd，可能不是 LSPosed 环境)"

echo
echo "===== 2. 模块与目标应用 ====="
pm path "$MODULE_PKG" 2>/dev/null || echo "  模块未安装"
pm path "$TARGET_PKG" 2>/dev/null || echo "  目标应用未安装"

echo
echo "===== 3. 目标进程是否加载了模块 dex（关键判定）====="
PID=$(pidof "$TARGET_PKG" 2>/dev/null)
if [ -z "$PID" ]; then
  echo "  目标进程未运行 —— 请先打开一次「音质音效」"
else
  echo "  pid=$PID"
  if [ -r "/proc/$PID/maps" ]; then
    # 模块 apk 路径出现在目标进程的内存映射里 == 注入成功
    if grep -q "$MODULE_PKG" "/proc/$PID/maps" 2>/dev/null; then
      echo "  ✅ 已加载：/proc/$PID/maps 中出现 $MODULE_PKG"
      grep -m3 "$MODULE_PKG" "/proc/$PID/maps"
    else
      echo "  ❌ 未加载：目标进程没有映射模块 apk（注入没发生）"
    fi
  else
    echo "  (无权限读 /proc/$PID/maps，请用 su -c 重跑本脚本)"
  fi
fi

echo
echo "===== 4. 模块日志（最近 40 行）====="
logcat -d -s "$TAG":V 2>/dev/null | tail -40 || echo "  logcat 不可用"

echo
echo "===== 5. 结论对照 ====="
echo "  · 第 3 步 ✅ + UI 显示「运行中」   → 正常，可用"
echo "  · 第 3 步 ✅ + UI 显示「未检测到」 → 心跳通道被挡（本版本已改为应用启动即发心跳，重装后应消失）"
echo "  · 第 3 步 ❌                       → LSPosed 未启用模块/未勾作用域/未重启目标应用；"
echo "                                      纯 root（Magisk/KernelSU 无 Zygisk+LSPosed）无法运行本模块"
echo "  · 第 1 步为空                      → 当前环境没有 LSPosed，需要先装 Zygisk + LSPosed，再重启"

# 可选：读 LSPosed 的模块开关与作用域（需要 root，只读）
# su -c "sqlite3 /data/adb/lspd/config/modules_config.db '.tables'" 2>/dev/null
