#!/usr/bin/env python3
"""MiSoundX 仓库静态校验（纯标准库，无需设备、无需构建工具链）。

用法：
    python tests/verify_repo.py

检查项：
    1. 必备文件齐全
    2. 版本号一致（Config.kt / app/build.gradle.kts / README.md）
    3. 跨进程数据契约无丢失
    4. 资源引用完整（@string/@drawable/@color/@dimen/@style/@array/@mipmap、R.id）
    5. layout 与 layout-sw600dp 的 View ID 集合一致
    6. 自定义壁纸相关残留为 0
    7. Kotlin 注释中无会导致 unclosed comment 的 /* 路径通配
    8. 仓库中不含构建产物
    9. 切换链路、设备锁定、界面去重、内部切档、沉浸声联动、性能优化与液态玻璃不变量（P0-P13）仍在
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = ROOT / "app" / "src" / "main"
RES = APP / "res"
JAVA = APP / "java"

errors: list[str] = []
checks: list[str] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    checks.append(f"{'PASS' if ok else 'FAIL'}  {name}" + (f"  -- {detail}" if detail else ""))
    if not ok:
        errors.append(f"{name}: {detail}")


def read(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError):
        return ""


def all_files(globs: list[str]) -> list[Path]:
    out: list[Path] = []
    for pattern in globs:
        out.extend(p for p in ROOT.glob(pattern) if p.is_file())
    return sorted(set(out))


# ---------------------------------------------------------------- 1. 必备文件
REQUIRED = [
    "README.md", "LICENSE", "CHANGELOG.md", "CONTRIBUTING.md", ".gitignore",
    "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
    "app/build.gradle.kts", "app/proguard-rules.pro",
    "app/src/main/AndroidManifest.xml", "app/src/main/assets/xposed_init",
    "tools/verify_injection.sh", "tools/add_dex.py",
    "tests/contracts.txt", "tests/verify_repo.py", "tests/verify_apk.py",
    ".github/workflows/verify.yml",
]
missing = [f for f in REQUIRED if not (ROOT / f).exists()]
check("1. 必备文件齐全", not missing, f"缺失: {', '.join(missing)}" if missing else f"{len(REQUIRED)} 项")

# ---------------------------------------------------------------- 2. 版本号一致
config_text = read(JAVA / "com/hyperfix/misoundx/Config.kt")
gradle_text = read(ROOT / "app" / "build.gradle.kts")
readme_text = read(ROOT / "README.md")


def grab(pattern: str, text: str) -> str:
    m = re.search(pattern, text)
    return m.group(1) if m else "<未找到>"


# 注：tools/build_apk.sh 是 View 时代遗留脚本，已不参与构建，不再校验其版本
versions = {
    "Config.kt": grab(r'const val VERSION = "([^"]+)"', config_text),
    "app/build.gradle.kts": grab(r'versionName = "([^"]+)"', gradle_text),
    "README.md": grab(r'当前版本：\*\*v([0-9.]+)\*\*', readme_text),
}
check("2a. versionName 三处一致", len(set(versions.values())) == 1, str(versions))

codes = {
    "app/build.gradle.kts": grab(r'versionCode = (\d+)', gradle_text),
}
check("2b. versionCode 有效", codes["app/build.gradle.kts"].isdigit(), str(codes))

# ---------------------------------------------------------------- 3. 数据契约
contracts = read(ROOT / "tests" / "contracts.txt")
pairs = []
for line in contracts.splitlines():
    line = line.strip()
    if not line or line.startswith("#") or "=" not in line:
        continue
    key, value = line.split("=", 1)
    pairs.append((key.strip(), value.strip()))

source_text = "\n".join(read(p) for p in all_files([
    "app/src/main/java/**/*.kt",
    "app/src/main/res/**/*.xml",
    "app/src/main/AndroidManifest.xml",
]))
broken = [f"{k}={v}" for k, v in pairs if v not in source_text]
check("3. 数据契约无丢失", not broken, f"{len(pairs)} 项，丢失 {len(broken)}: {', '.join(broken)}" if broken else f"{len(pairs)} 项全在")

# ---------------------------------------------------------------- 4. 资源引用
value_names: dict[str, set[str]] = {}
for xml in RES.glob("values*/**/*.xml"):
    text = read(xml)
    for kind, name in re.findall(r'<(string|color|dimen|style|array|integer|bool|plurals)[^>]+name="([^"]+)"', text):
        value_names.setdefault(kind, set()).add(name)

file_names: dict[str, set[str]] = {}
for sub in ("drawable", "color", "mipmap-anydpi-v26", "layout", "layout-sw600dp"):
    directory = RES / sub
    if directory.exists():
        file_names[sub] = {p.stem for p in directory.glob("*") if p.is_file()}

# 统一资源表：layout-sw600dp 与 layout 合并；color 既可能在 values 也可能在 res/color（状态列表）
known: dict[str, set[str]] = dict(value_names)
known["drawable"] = file_names.get("drawable", set())
known["color"] = known.get("color", set()) | file_names.get("color", set())
known["mipmap"] = file_names.get("mipmap-anydpi-v26", set())
known["layout"] = file_names.get("layout", set()) | file_names.get("layout-sw600dp", set())
known["id"] = set()
for xml in RES.glob("layout*/**/*.xml"):
    known["id"].update(re.findall(r'@\+id/([A-Za-z0-9_]+)', read(xml)))

# 收集所有引用（XML + Kotlin）
all_text = source_text
refs: set[tuple[str, str]] = set()
for kind, name in re.findall(r'(?<![\w+@])@(string|color|dimen|style|array|mipmap|drawable|layout|id)/([A-Za-z0-9_.]+)', all_text):
    refs.add((kind, name))
# 排除 KDoc 中的通配写法（如 R.color.hx_dot_*），它不是真实引用
for kind, name in re.findall(r'\bR\.(string|color|dimen|style|array|mipmap|drawable|layout|id)\.([A-Za-z0-9_]+)(?![\w*])', all_text):
    refs.add((kind, name))

unresolved: list[str] = []
for k, v in sorted(refs):
    if k not in known or v in known[k]:
        continue
    # AAPT2 把 style 名中的点转成下划线生成 R 字段：Text.HyperFix.Segment -> Text_HyperFix_Segment
    if k == "style" and v.replace("_", ".") in known[k]:
        continue
    unresolved.append(f"@{k}/{v}")
check("4. 资源引用完整", not unresolved,
      f"{len(refs)} 个引用，未解析 {len(unresolved)}: {', '.join(unresolved[:20])}" if unresolved
      else f"{len(refs)} 个引用全部解析")

# ---------------------------------------------------------------- 5. 双布局 ID 一致
layout_pairs = []
for phone in sorted((RES / "layout").glob("*.xml")):
    wide = RES / "layout-sw600dp" / phone.name
    if wide.exists():
        layout_pairs.append((phone, wide))

id_diff = []
for phone, wide in layout_pairs:
    a = set(re.findall(r'@\+id/([A-Za-z0-9_]+)', read(phone)))
    b = set(re.findall(r'@\+id/([A-Za-z0-9_]+)', read(wide)))
    if a != b:
        id_diff.append(f"{phone.name}(仅手机:{sorted(a-b)}, 仅大屏:{sorted(b-a)})")
check("5. layout / layout-sw600dp 的 View ID 一致", not id_diff,
      f"{len(layout_pairs)} 对布局，差异 {len(id_diff)}: {'; '.join(id_diff)}" if id_diff
      else f"{len(layout_pairs)} 对布局 ID 完全一致")

# ---------------------------------------------------------------- 6. 壁纸残留
app_text = "\n".join(read(p) for p in all_files([
    "app/src/main/java/**/*.kt", "app/src/main/res/**/*.xml",
]))
wallpaper_hits = []
for pattern in ("wallpaper", "Wallpaper", "壁纸", "ACTION_OPEN_DOCUMENT", "takePersistableUriPermission"):
    for p in all_files(["app/src/main/java/**/*.kt", "app/src/main/res/**/*.xml"]):
        if pattern in read(p):
            wallpaper_hits.append(f"{p.relative_to(ROOT)}:{pattern}")
check("6. 自定义壁纸残留为 0", not wallpaper_hits,
      f"{len(wallpaper_hits)} 处: {', '.join(wallpaper_hits[:10])}" if wallpaper_hits else "0 处")

# ---------------------------------------------------------------- 7. Kotlin 注释陷阱
bad_comments = []
for p in all_files(["app/src/main/java/**/*.kt"]):
    for i, line in enumerate(read(p).splitlines(), 1):
        if "/*" in line and re.search(r'(ui|res)/\*|\*Page\.kt|ui/pages/\*', line):
            bad_comments.append(f"{p.name}:{i}")
check("7. Kotlin 注释无 /* 路径通配", not bad_comments,
      f"{len(bad_comments)} 处: {', '.join(bad_comments)}" if bad_comments else "0 处")

# ---------------------------------------------------------------- 8. 构建产物
# build/ 与 out/ 是构建脚本的标准输出目录，已在 .gitignore 中；
# 这里只检查源码区是否混入产物。
OUTPUT_DIRS = {"build", "out", ".git", ".gradle", "__pycache__"}
artifacts = []
for pattern in ("**/*.class", "**/*.apk", "**/*.dex", "**/res.zip", "**/*.pyc"):
    for p in ROOT.glob(pattern):
        if not p.is_file():
            continue
        rel = p.relative_to(ROOT)
        # 任一路径段是构建输出目录都跳过（含 Gradle 的 app/build 布局）
        if any(part in OUTPUT_DIRS for part in rel.parts[:-1]):
            continue
        artifacts.append(str(rel))
check("8. 源码区无构建产物", not artifacts,
      f"{len(artifacts)} 个: {', '.join(artifacts[:10])}" if artifacts else "0 个")

# ---------------------------------------------------------------- 9. 切换链路不变量（P0-P6）
engine_text = read(JAVA / "com/hyperfix/misoundx/hook/EffectSwitchEngine.kt")
hook_text = read(JAVA / "com/hyperfix/misoundx/hook/PreferenceChangeHook.kt")
ipc_text = read(JAVA / "com/hyperfix/misoundx/core/Ipc.kt")
audio_text = read(JAVA / "com/hyperfix/misoundx/hook/AudioProbe.kt")
metrics_text = read(JAVA / "com/hyperfix/misoundx/ui/UiMetrics.kt")
appstate_text = read(JAVA / "com/hyperfix/misoundx/ui/compose/AppState.kt")
home_text = read(JAVA / "com/hyperfix/misoundx/ui/compose/HomeScreen.kt")
logrepo_text = read(JAVA / "com/hyperfix/misoundx/core/LogRepo.kt")
approot_text = read(JAVA / "com/hyperfix/misoundx/ui/compose/AppRoot.kt")
remote_text = read(JAVA / "com/hyperfix/misoundx/core/RemotePrefs.kt")
strings_text = read(RES / "values" / "strings.xml")
about_text = read(JAVA / "com/hyperfix/misoundx/ui/compose/AboutScreen.kt")
settings_text = read(JAVA / "com/hyperfix/misoundx/ui/compose/SettingsScreen.kt")
internal_text = read(JAVA / "com/hyperfix/misoundx/hook/InternalEffectChannel.kt")
logprovider_text = read(JAVA / "com/hyperfix/misoundx/core/LogProvider.kt")
configflag_text = read(JAVA / "com/hyperfix/misoundx/hook/ConfigFlag.kt")
engine_storage_text = read(JAVA / "com/hyperfix/misoundx/hook/EngineStorage.kt")
loghook_text = read(JAVA / "com/hyperfix/misoundx/core/HookLog.kt")
workflow_text = read(ROOT / ".github" / "workflows" / "verify.yml")
liquid_dir = JAVA / "com/hyperfix/misoundx/ui/liquid"
liquid_engine_text = read(liquid_dir / "LiquidEngine.kt")
liquid_modifiers_text = read(liquid_dir / "LiquidModifiers.kt")
liquid_components_text = read(liquid_dir / "LiquidComponents.kt")
liquid_physics_text = read(liquid_dir / "LiquidPhysics.kt")
liquid_icons_text = read(liquid_dir / "LiquidIcons.kt")
components_text = read(JAVA / "com/hyperfix/misoundx/ui/compose/Components.kt")
mainactivity_text = read(JAVA / "com/hyperfix/misoundx/ui/MainActivity.kt")
rail_text = ""
if "fun LiquidFloatingSideRail" in liquid_components_text:
    rail_text = liquid_components_text[liquid_components_text.index("fun LiquidFloatingSideRail"):]
topbar_text = ""
if "fun LiquidTopBar" in liquid_components_text and "fun LiquidFloatingBottomTabs" in liquid_components_text:
    topbar_text = liquid_components_text[
        liquid_components_text.index("fun LiquidTopBar"):liquid_components_text.index("fun LiquidFloatingBottomTabs")
    ]

invariants = {
    "P0-1 被拒不当成功": "onApplyRejected" in engine_text,
    "P0-2 先开沉浸声再切杜比": "openSpatialBeforeDolby" in engine_text,
    "P0-3 自触发来源隔离": "isSelfCall" in engine_text and "isSelfCall" in hook_text,
    "P0-4 设备锁定三态": "lockedState" in engine_text and "PrefLookup" in ipc_text,
    "P1-1 手动命令优先窗口": "MANUAL_PRIORITY_MS" in engine_text,
    "P1-2 执行后回读校验": "verifyApplied" in engine_text,
    "P1-3 命令回执与按钮禁用": "PENDING_TIMEOUT_MS" in metrics_text,
    "P1-4 deviceId 缓存稳定化": "btAddrByName" in audio_text,
    "P2-1 applied 持久化": "restoreApplied" in engine_text and "persistApplied" in engine_text,
    "P2-2 异常判定与失败回读": "reportActualValue" in engine_text,
    "P2-3 档位合法值探测": "probeAllowedValues" in engine_text,
    "P2-4 被拒冷却": "rejectedBackoffUntil" in engine_text,
    "P3-1 命令游标持久化": "KEY_LAST_CMD" in engine_text,
    "P3-2 记忆静默窗口": "justAppliedUntil" in engine_text,
    "P3-3 恢复后首次校验": "verifyRestored" in engine_text,
    "P4-1 记忆来源判定": "fromUser" in engine_text and "fromUser" in hook_text,
    "P4-2 APK 门禁脚本": (ROOT / "tests" / "verify_apk.py").exists(),
    "P4-3 废弃构建链已移除": not (ROOT / "tools" / "build_apk.sh").exists(),
    "P4-4 诊断导出": "captureDiagnostics" in appstate_text,
    "P5-1 入口就绪上报": "reportReady" in engine_text and "setHookReady" in logrepo_text,
    "P5-2 延迟清理入口": "prefStale" in engine_text,
    "P5-3 静默恢复（不启动界面）": "maybeSilentRecover" in engine_text and "startActivity" not in engine_text,
    "P5-4 设置页恢复补执行": "onSettingsResumed" in engine_text,
    "P5-5 直写偏好兜底": "fallbackWrite" in engine_text,
    "P5-6 一键恢复入口": "openTargetSettings" in appstate_text,
    "P5-7 入口状态显示": "row_entry" in home_text,
    "P6-1 无乐观高亮": "effect = payload" not in appstate_text,
    "P6-2 模块不自动跳转": "openTargetSettings" not in approot_text,
    "P6-3 回读用回调判定": "lastCallbackValue" in engine_text,
    "P6-4 兜底不假成功": "fallbackWrite(context, actual, reason)" in engine_text and "已静默直写偏好等待目标应用重读" in engine_text,
    "P7-1 设备锁定可解锁": "clearLock" in appstate_text and "device_lock_clear" in strings_text,
    "P7-2 锁定变更轮询生效": "watchLockConfig" in engine_text and "lastLockSig" in engine_text,
    "P7-3 解锁清理 appliedLock": "if (locked == null && appliedLock != null)" in engine_text,
    "P7-4 直写兜底尊重锁定": "val lock = lockedState(context, AudioProbe.deviceId(context))" in engine_text,
    "P7-5 Ipc 统一调用通道": "private fun call(" in ipc_text,
    "P7-6 设备列表过滤畸形条目": "it.contains('|')" in appstate_text,
    "P7-7 布尔配置读取收敛": "fun readBool(" in remote_text,
    "P7-8 解锁丢弃过期锁定目标": "丢弃过期的锁定目标" in engine_text,
    "P8-1 诊断导出单一入口": "captureLog" not in appstate_text and "captureLog" not in about_text and "captureDiagnostics" in about_text,
    "P8-2 锁定按钮独立文案": all(k in settings_text for k in ("lock_btn_misound", "lock_btn_dolby", "lock_btn_none")),
    "P8-3 恢复入口语义区分": "手动打开音质音效页" in strings_text and "自动静默恢复" in strings_text,
    "P10-1 内部通道主路径": "internalChannel.applyAndVerify" in engine_text and "InternalEffectChannel" in engine_text,
    "P10-2 内部通道框架 API": "android.media.audiofx.AudioEffectCenter" in internal_text and "setEffectActive" in internal_text and "isEffectActive" in internal_text,
    "P10-3 内部通道回读防假成功": "readback-mismatch" in internal_text and "Result.Ok" in internal_text,
    "P10-4 A 降级路径保留": "private fun executeFallback" in engine_text and "fallbackWrite(context, actual, reason)" in engine_text,
    "P10-5 B 成功后同步偏好存储": "syncStoredState" in engine_text and "resolveEffectStoreName" in engine_text,
    "P11-1 B 通道支持沉浸声": "EFFECT_SPATIAL" in internal_text and "applySpatialAndVerify" in internal_text and "readSpatialActive" in internal_text,
    "P11-2 B 主路径联动沉浸声": "bHandleSpatial" in engine_text and "SpatialOutcome" in engine_text,
    "P11-3 沉浸声偏好失效降级 B": "trySetSpatialByPref" in engine_text and "applySpatialInternal" in engine_text,
    "P11-4 沉浸声入口延迟清理": "spatialPrefStale" in engine_text and "沉浸声偏好已从界面移除" in engine_text,
    "P11-5 B 沉浸声成功后同步偏好": "syncStoredState" in engine_text and "同步沉浸声偏好" in engine_storage_text,
    "P12-1 批量 IPC 读取": "fun readPrefs(" in ipc_text and '"getPrefs"' in logprovider_text and '"keys"' in logprovider_text,
    "P12-2 布尔配置批量读取": "Ipc.readPrefs(context, keys)" in configflag_text,
    "P12-3 轮询批量快照": "val pollKeys" in engine_text and "snapshotLockLookup" in engine_text,
    "P12-4 B 同步合并": "private fun syncStoredState" in engine_text and "syncStoredEffect" not in engine_text and "syncStoredSpatial" not in engine_text,
    "P12-5 内部结果过期保护": "applySeq" in engine_text and "丢弃过期的内部通道结果" in engine_text,
    "P12-6 沉浸声降级去重": "SPATIAL_FALLBACK_DEDUPE_MS" in engine_text,
    "P12-7 UI 轮询随生命周期": "LocalLifecycleOwner" in approot_text and "ON_PAUSE" in approot_text,
    "P12-8 日志去重并发安全": "dedupeLock" in loghook_text,
    "P12-9 纯策略单测与 CI": (ROOT / "app" / "src" / "test" / "java" / "com" / "hyperfix" / "misoundx" / "hook" / "EffectPolicyTest.kt").exists() and "testReleaseUnitTest" in workflow_text,
    "P12-10 能力矩阵兜底": "supportedEffectValues" in internal_text and "supportedEffectValues()" in engine_text,
    "P12-11 引擎存储拆分": "EngineStorage" in engine_text and "class EngineStorage" in engine_storage_text,
    "P12-12 统一回读校验": "enum class VerifyChannel" in engine_text and "verifyInternalApplied" not in engine_text,
    "P13-1 液态玻璃渲染引擎": "class LiquidRuntimeShader" in liquid_engine_text and "fun rememberLayerBackdrop" in liquid_engine_text and "fun Modifier.drawBackdrop" in liquid_modifiers_text and "fun Modifier.layerBackdrop" in liquid_modifiers_text,
    "P13-2 双层折射管线": "meshBackdrop" in approot_text and "contentBackdrop" in approot_text and "layerBackdrop(" in approot_text,
    "P13-3 悬浮导航与流体背景": all(k in approot_text for k in ("LiquidFloatingBottomTabs", "LiquidFloatingSideRail", "LiquidMeshBackground", "LiquidTopBar")),
    "P13-4 边到边沉浸与系统栏适配": "setDecorFitsSystemWindows" in mainactivity_text and "isAppearanceLightStatusBars" in approot_text and "isAppearanceLightNavigationBars" in approot_text,
    "P13-5 液态玻璃组件接入三页": "LiquidGlassCard" in components_text and "LiquidGlassToggle" in settings_text and "LiquidGlassActionCard" in about_text and "LiquidGlassButton" in home_text,
    "P13-6 液态组件文件齐全": all(read(liquid_dir / f) for f in ("LiquidEngine.kt", "LiquidModifiers.kt", "LiquidComponents.kt", "LiquidPhysics.kt", "LiquidIcons.kt")),
    "P13-7 液态文案资源化": "R.string.btn_pending" in components_text and "R.string.about_badge_liquid" in about_text and "R.string.home_effect_section" in home_text and "R.string.home_spatial_on" in home_text,
    "P13-8 宽屏侧栏弹簧指示器": all(k in rail_text for k in ("DampedDragAnimation", "InteractiveHighlight", "offsetAnimation", "pressedScale", "layerBackdrop(tabsBackdrop)")),
    "P13-9 顶栏标题过渡动画": all(k in topbar_text for k in ("AnimatedContent", "fadeIn", "fadeOut", "slideInVertically", "slideOutVertically")),
    "P13-10 页面过渡同源弹簧": "animationSpec = spring(1f, 1000f, 0.001f)" in approot_text and "selectedTabIndex = { state.tab }" in approot_text,
}
missing_inv = [k for k, ok in invariants.items() if not ok]
check("9. 切换链路、设备锁定、界面去重、内部切档、沉浸声联动、性能优化与液态玻璃不变量（P0-P13）", not missing_inv,
      f"缺失 {len(missing_inv)}: {', '.join(missing_inv)}" if missing_inv
      else f"{len(invariants)} 项全在")

# ---------------------------------------------------------------- 输出
print("=" * 72)
print("MiSoundX 仓库静态校验")
print("=" * 72)
for line in checks:
    print(line)
print("=" * 72)
if errors:
    print(f"结果：失败，共 {len(errors)} 项未通过")
    sys.exit(1)
print(f"结果：全部通过（{len(checks)} 项）")
