#!/usr/bin/env python3
"""MiSound Auto APK 产物门禁校验（无需设备；依赖本地 build-tools 的 aapt2 / apksigner）。

用法：
    python tests/verify_apk.py                       # 默认校验 out/MiSound-Auto-<version>.apk
    python tests/verify_apk.py path/to/release.apk   # 指定 APK

检查项：
    1. APK 存在
    2. 体积合理（5–15MB，Compose 运行时约 7.8MB）
    3. build-tools（aapt2 / apksigner）可用
    4. versionCode / versionName 与 Config.kt、app/build.gradle.kts 一致
    5. minSdk=26 / targetSdk=34
    6. 非 debuggable 构建
    7. 无 android.permission.* 危险权限
    8. 签名有效（apksigner verify）
    9. 切换链路、设备锁定、界面去重、内部切档、沉浸声联动、性能优化与液态玻璃 P0-P13 关键符号在 dex 中
"""

from __future__ import annotations

import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CONFIG = ROOT / "app/src/main/java/com/hyperfix/misoundx/Config.kt"
GRADLE = ROOT / "app/build.gradle.kts"

checks: list[str] = []
errors: list[str] = []


def check(name: str, ok: bool, detail: str = "") -> None:
    checks.append(f"{'PASS' if ok else 'FAIL'}  {name}" + (f"  -- {detail}" if detail else ""))
    if not ok:
        errors.append(name)


def read(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except OSError:
        return ""


def find_tool(name: str) -> str | None:
    roots = [
        ROOT.parent / ".toolchain" / "sdk" / "build-tools",
        Path.home() / "Android" / "Sdk" / "build-tools",
    ]
    exts = ["", ".exe", ".bat"] if sys.platform == "win32" else [""]
    for base in roots:
        if not base.exists():
            continue
        dirs = sorted((p for p in base.iterdir() if p.is_dir()), reverse=True)
        for d in dirs:
            for ext in exts:
                cand = d / (name + ext)
                if cand.exists():
                    return str(cand)
    return shutil.which(name)


def run(cmd: list[str]) -> tuple[int, str]:
    r = subprocess.run(cmd, capture_output=True, text=True, errors="ignore")
    return r.returncode, (r.stdout or "") + (r.stderr or "")


def main() -> int:
    version = re.search(r'const val VERSION = "([^"]+)"', read(CONFIG))
    code = re.search(r"versionCode = (\d+)", read(GRADLE))
    vname = version.group(1) if version else "<未找到>"
    vcode = code.group(1) if code else "<未找到>"

    apk = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "out" / f"MiSound-Auto-{vname}.apk"
    check("1. APK 存在", apk.exists(), str(apk))
    if not apk.exists():
        return finish()

    size = apk.stat().st_size
    check("2. APK 体积合理（5–15MB）", 5_000_000 <= size <= 15_000_000, f"{size / 1024 / 1024:.1f} MB")

    aapt2 = find_tool("aapt2")
    apksigner = find_tool("apksigner")
    check(
        "3. build-tools 可用",
        bool(aapt2 and apksigner),
        f"aapt2={'有' if aapt2 else '无'} apksigner={'有' if apksigner else '无'}",
    )

    if aapt2:
        _, badging = run([aapt2, "dump", "badging", str(apk)])
        m = re.search(r"versionCode='(\d+)' versionName='([^']+)'", badging)
        check(
            "4. 版本号与源码一致",
            bool(m) and m.group(1) == vcode and m.group(2) == vname,
            f"apk={m.groups() if m else None} 源码={vcode}/{vname}",
        )
        check(
            "5. minSdk=26 / targetSdk=34",
            "minSdkVersion:'26'" in badging and "targetSdkVersion:'34'" in badging,
        )
        check("6. 非 debuggable 构建", "application-debuggable" not in badging)

        perms = re.findall(r"uses-permission: name='([^']+)'", badging)
        dangerous = [p for p in perms if p.startswith("android.permission.")]
        check(
            "7. 无系统危险权限",
            not dangerous,
            f"危险权限: {dangerous}" if dangerous else (", ".join(perms) if perms else "无"),
        )

    if apksigner:
        rc, out = run([apksigner, "verify", "--print-certs", str(apk)])
        first = out.strip().splitlines()[0] if out.strip() else ""
        check("8. 签名有效（v2/v3）", rc == 0, first)

    symbols = [
        "isSelfCall", "onApplyRejected", "openSpatialBeforeDolby", "lockedState",
        "verifyApplied", "restoreApplied", "persistApplied", "probeAllowedValues",
        "rejectedBackoffUntil", "KEY_LAST_CMD", "justAppliedUntil", "verifyRestored",
        "fromUser", "captureDiagnostics",
        "reportReady", "setHookReady", "prefStale", "maybeSilentRecover",
        "fallbackWrite", "onSettingsResumed", "openTargetSettings",
        "clearLock", "watchLockConfig", "lastLockSig",
        "InternalEffectChannel", "applyAndVerify", "executeFallback", "syncStoredState",
        "applySpatialAndVerify", "readSpatialActive", "bHandleSpatial",
        "EffectPolicy", "readPrefs", "supportedEffectValues", "EngineStorage",
        "LiquidGlassCard", "LiquidGlassButton", "LiquidGlassToggle", "LiquidFloatingBottomTabs",
        "LiquidMeshBackground", "LiquidTopBar", "layerBackdrop",
    ]
    dex = b""
    try:
        z = zipfile.ZipFile(apk)
        dex = b"".join(z.read(n) for n in z.namelist() if n.endswith(".dex"))
    except Exception as e:  # noqa: BLE001
        check("9. dex 可读", False, f"{e.__class__.__name__}: {e}")
    missing = [s for s in symbols if s.encode("utf-8") not in dex]
    check(
        "9. 切换链路、设备锁定、界面去重、内部切档、沉浸声联动、性能优化与液态玻璃关键符号在 dex 中",
        not missing,
        f"缺失: {missing}" if missing else f"{len(symbols)} 项全在",
    )
    return finish()


def finish() -> int:
    print("=" * 72)
    print("MiSound Auto APK 门禁校验")
    print("=" * 72)
    for line in checks:
        print(line)
    print("=" * 72)
    if errors:
        print(f"结果：失败，共 {len(errors)} 项未通过")
        return 1
    print(f"结果：全部通过（{len(checks)} 项）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
