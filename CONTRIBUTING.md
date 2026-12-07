# 贡献指南

## 开发环境

- JDK 17
- 工作区同级 `.toolchain/`：android.jar、aapt2、d8、zipalign、apksigner、kotlinc
- Python 3（构建脚本与验证脚本使用）
- Android 设备 + Zygisk + LSPosed（真机验证需要）

不要求 Android Studio；Gradle 配置仅作标准工程结构与 IDE 索引参考。

## 构建与验证

```bash
bash tools/build_apk.sh          # 手工构建，产物 out/MiSound-Auto-<version>.apk
python tests/verify_repo.py      # 静态校验，无需设备
```

真机排查：

```bash
adb push tools/verify_injection.sh /data/local/tmp/
adb shell sh /data/local/tmp/verify_injection.sh
```

## 改动约束

1. **数据契约不可随意改名**。`PrefKeys`、`Config.EFFECT_*`、Provider authority、命令槽格式是跨进程协议；改名等于配置失效。改动前先读 `tests/contracts.txt`。
2. **不要引入 Compose / miuix**。当前为手工 `kotlinc` 构建链，无 Compose 编译器插件；引入会破坏构建。
3. **不要复制 HyperExtreme 代码**。该项目为 AGPL-3.0；本仓库只借鉴组织方式与设计理念，保持 Apache-2.0 独立。
4. **Kotlin 注释中不要写 `/*` 序列**（如 `ui/*Page.kt`），会开启块注释导致 `unclosed comment`。用 `<Name>Page.kt` 形式。
5. **跨进程配置读取统一走 `ConfigFlag` / `RemotePrefs`**。`XSharedPreferences` 是构造时快照，直接读会导致开关失效。
6. **页面 View 由对应 Binder 自持**，`MainActivity` 只做装配与跨页服务，不要重新堆回 God Class。
7. **触感统一走 `Haptics`**；Switch 等自带触感的控件不要重复调用。

## 提交前检查

- [ ] `python tests/verify_repo.py` 通过
- [ ] `bash tools/build_apk.sh` 构建并签名成功
- [ ] 若改了版本号，同步 `Config.kt`、`tools/build_apk.sh`、`app/build.gradle.kts`、`README.md`
- [ ] 若改了界面，检查 `layout/` 与 `layout-sw600dp/` 的 View ID 一致
- [ ] 若改了字符串，确认布局与代码中无悬空引用

## 提交信息

使用简短祈使句，例如：`修复详细日志开关缓存`、`补充 sw600dp 导航度量`。
