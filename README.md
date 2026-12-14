<div align="center">

<img src="docs/assets/logo.png" alt="MiSound Auto" width="180" />

# MiSound Auto

基于 **LSPosed** 的小米「音质音效」接管模块

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
[![Version](https://img.shields.io/badge/version-v0.21.0-green.svg)](CHANGELOG.md)
[![Platform](https://img.shields.io/badge/platform-Android%208%2B-lightgrey.svg)](#快速开始)
[![LSPosed](https://img.shields.io/badge/LSPosed-module-orange.svg)](#快速开始)

</div>

---

接管目标应用 `com.miui.misound` 的音效档位读写，提供状态监测、档位切换、蓝牙联动与运行日志抓取，界面按澎湃 OS 4（HyperOS 4）设计规范构建。

> 当前版本：**v0.22.0**（versionCode 33）
> 目标应用：`com.miui.misound`（仅注入该进程，**不碰 system_server**）
> 许可：[Apache-2.0](LICENSE)

---

## 特性

| 能力 | 说明 |
|---|---|
| 状态监测 | 显示模块是否注入成功、注入来源、心跳时间、目标应用版本 |
| 档位切换 | 小米音效 / 杜比全景声 / 原声三档切换，按钮高亮与真实档位同步 |
| 沉浸声联动 | 切到杜比时自动开沉浸声；切走时只还原模块自己打开的那次 |
| 按设备锁定 | 为扬声器与每台蓝牙/有线设备固定档位，连上即生效；未锁定的设备沿用蓝牙切原声 / 其它恢复上次档位 |
| 抓取日志 | 关于页一键把运行日志复制到剪贴板，便于反馈问题 |
| 高刷新率 | 仅为本窗口申请 120Hz，系统可覆盖 |
| 响应式界面 | 手机底部悬浮胶囊导航；`sw600dp` 大屏切换为左侧 Navigation rail |

**明确不做**：不注入系统框架、不枚举全部安装包、不收集数据、不联网。

---

## 快速开始

### 1. 环境

- 一台已安装 **Magisk/KernelSU + Zygisk + LSPosed** 的 Android 设备（minSdk 26）
- 目标应用 `com.miui.misound` 已安装
- 仅 root 但无 LSPosed 的环境**无法运行**本模块

### 2. 构建

项目提供两条构建路径，**推荐手工脚本**（Gradle 配置仅作 IDE / 标准工程参考）：

```bash
bash tools/build_apk.sh
# 产物：out/MiSound-Auto-0.21.0.apk
```

手工链依赖工作区同级的 `.toolchain/`（android.jar、aapt2、d8、zipalign、apksigner、kotlinc）与 JDK 17、debug keystore；不依赖 Android Studio 或 Gradle 下载。

Gradle 路径（需联网拉取 AGP / Kotlin 插件 / Xposed API）：

```bash
./gradlew assembleRelease   # 未提供 wrapper 时使用本地 gradle
```

> `settings.gradle.kts` 中的 Xposed API 仓库地址在国内可能不通，可改为 `compileOnly(files("libs/api-82.jar"))` 离线回退。

### 3. 安装与启用

1. 安装 APK
2. LSPosed 模块页勾选「MiSound Auto」，**作用域只勾 `com.miui.misound`**
3. 强制停止一次「音质音效」（首次启用或改作用域后必须重启目标进程）
4. 打开 MiSound Auto，主页应显示「运行中 · x 秒前」

### 4. 验证

```bash
adb push tools/verify_injection.sh /data/local/tmp/
adb shell sh /data/local/tmp/verify_injection.sh
```

该脚本只读 `/proc`、`pm`、`logcat`，用于判断 LSPosed 是否把模块装进目标进程。关键判定是第 3 步：`/proc/<pid>/maps` 中出现模块包名。

抓取日志验证：

- 打开「关于」页，点「抓取」按钮
- Toast 提示「已复制 N 条日志」，到任意输入框粘贴即可看到运行记录

---

## 项目结构

```
.
├── app/
│   ├── build.gradle.kts              # Gradle 参考配置（版本与手工脚本同步）
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml       # 模块声明 / Provider / queries
│       ├── assets/xposed_init        # 入口：ModuleEntry
│       ├── java/com/hyperfix/misoundx/
│       │   ├── Config.kt             # 全局常量（包名、键名、档位值）
│       │   ├── ModuleEntry.kt        # LSPosed 入口
│       │   ├── core/                 # 偏好、日志仓库、IPC、Hook 日志
│       │   ├── hook/                 # 引擎、探针、规则、配置读取
│       │   └── ui/                   # Activity、玻璃/光效/圆角组件
│       │       └── pages/            # 三个页面 Binder（主页 / 设置 / 关于）
│       └── res/                      # 布局 / drawable / values（含 sw600dp）
├── docs/                             # 迭代与改造说明
├── tests/                            # 静态验证脚本（无需设备）
├── tools/                            # 构建与真机排查脚本
├── .github/workflows/                # CI 静态校验
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── CHANGELOG.md
└── LICENSE
```

架构说明：v0.17.0 参考 [HyperExtreme](https://github.com/22Frederic/HyperExtreme) 的组织方式做了针对性重构——只提炼设计思路，不复制代码（该项目为 AGPL-3.0），也不迁移技术栈。要点：

- `ui/pages/*Page.kt` 页面 Binder 各自持有 View，`MainActivity` 退化为装配层
- `UiState.kt` 状态对象化，`buildStatusState()` 只计算不碰 View
- `UiMetrics.kt` 集中动效/光效/玻璃参数
- `Haptics.kt` 触感单一入口
- `hook/ConfigFlag.kt` 统一跨进程配置读取，解决 `XSharedPreferences` 快照缓存导致的开关失效

---

## 数据契约

以下键名/协议跨进程共享，**改名等于配置失效**：

```
SharedPreferences 文件 : hyperfix_prefs
总开关                 : enabled
详细日志               : diagnostic_logging
蓝牙恢复               : restore_on_disconnect
IPC 校验               : ipc_token
Provider authority     : com.hyperfix.misoundx.logs
命令槽                 : cmd_effect（格式 @时间戳）
档位取值               : misound / dolby / none
档位 Preference key    : effect_selection
沉浸声 Preference key  : spatial_audio_switch
```

完整契约清单见 [`tests/contracts.txt`](tests/contracts.txt)，CI 会自动校验。

---

## 文档

| 文档 | 内容 |
|---|---|
| [界面重建与 OS4 对齐](docs/01-界面重建与OS4对齐.md) | 从零重建 UI、设计 token、对比度校正 |
| [真机异常修复](docs/02-真机异常修复.md) | 卡片椭圆、手写体、导航重叠 |
| [档位同步与设置调整](docs/03-档位同步与设置调整.md) | 状态型按钮、详细日志首轮修复 |
| [详细日志与壁纸移除](docs/04-详细日志修复与壁纸移除.md) | 缓存根因、壁纸功能移除 |
| [架构重构](docs/05-架构重构说明.md) | v0.17.0 HyperExtreme 设计映射 |
| [项目执行计划](docs/06-项目执行计划.md) | 阶段规划与验收标准 |
| [设备锁定稳定性优化](docs/08-设备锁定稳定性优化.md) | v0.22.0 失败重试、锁定变更即时生效、三道闸 |

---

## 已知限制

- 界面改动与 v0.17.0 架构重构均已完成构建、签名与静态校验，**尚未在真机逐项点检**
- 档位真实状态来自 Hook 侧上报；目标应用未运行或注入失败时，档位高亮可能不可信
- 「优先高刷新率」只对本窗口申请 120Hz，低亮度 / 省电 / 高温 / ROM 限制下可能不生效
- 「切走时还原沉浸声」只还原模块自己打开的那次，不会覆盖用户手动设置

---

## 贡献

见 [CONTRIBUTING.md](CONTRIBUTING.md)。提交前请运行：

```bash
python tests/verify_repo.py
```

---

## 许可

[Apache License 2.0](LICENSE)。

本项目参考了 HyperExtreme 的组织方式与设计理念，但**未复制其任何代码**；HyperExtreme 为 AGPL-3.0，两者许可独立。

### 第三方组件

- 导航手写字体 `nav_handwrite.ttf`：取自 [霞鹜文楷（LXGW WenKai）](https://github.com/lxgw/LxgwWenKai) 的子集（仅「主页设置关于」6 字），
  遵循 **SIL Open Font License 1.1**，衍生字体已改名（不含原保留名称），许可证全文见 [`OFL-NavHandwrite.txt`](OFL-NavHandwrite.txt) 与 APK 内 `assets/OFL-NavHandwrite.txt`。
- GitHub mark 图标仅用于指向本项目仓库。
