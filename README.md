<div align="center">

<img src="docs/assets/logo.png" alt="MiSound Auto" width="180" />

# MiSound Auto

基于 **LSPosed** 的小米「音质音效」接管模块

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
[![Version](https://img.shields.io/badge/version-v0.40.1-green.svg)](CHANGELOG.md)
[![Platform](https://img.shields.io/badge/platform-Android%208%2B-lightgrey.svg)](#快速开始)
[![LSPosed](https://img.shields.io/badge/LSPosed-module-orange.svg)](#快速开始)

</div>

---

接管目标应用 `com.miui.misound` 的音效档位读写，提供状态监测、档位切换、蓝牙联动、按设备锁定档位与运行日志抓取。界面基于 **Jetpack Compose + Material3**，配色与圆角对齐澎湃 OS 4（HyperOS 4）设计规范。

> 当前版本：**v0.40.1**（versionCode 48）｜UI：Jetpack Compose + Material3
> 目标应用：`com.miui.misound`（仅注入该进程，**不碰 system_server**）
> 许可：[Apache-2.0](LICENSE)

---

## 特性

| 能力 | 说明 |
|---|---|
| 状态监测 | 显示模块是否注入成功、注入来源、心跳时间、目标应用版本 |
| 档位切换 | 小米音效 / 杜比全景声 / 原声三档切换，按钮高亮与真实档位同步 |
| 沉浸声联动 | 切到杜比时自动开沉浸声；切走时只还原模块自己打开的那次 |
| 按设备锁定 | 为扬声器与每台蓝牙/有线设备固定档位，连上即生效；可随时解锁恢复自动规则；未锁定的设备沿用蓝牙切原声 / 其它恢复上次档位 |
| 抓取日志 | 关于页一键把运行日志复制到剪贴板，便于反馈问题 |
| 高刷新率 | 仅为本窗口申请 120Hz，系统可覆盖 |
| 响应式界面 | 手机底部 `NavigationBar`；≥600dp 大屏切换为左侧 `NavigationRail`（Compose 实现） |

**明确不做**：不注入系统框架、不枚举全部安装包、不收集数据、不联网。

---

## 快速开始

### 1. 环境

- 一台已安装 **Magisk/KernelSU + Zygisk + LSPosed** 的 Android 设备（minSdk 26）
- 目标应用 `com.miui.misound` 已安装
- 仅 root 但无 LSPosed 的环境**无法运行**本模块

### 2. 构建

v0.30.0 起 UI 迁移到 Compose，构建改用 **Gradle**（wrapper 已内置，Gradle 8.14.3）：

```bash
./gradlew :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
# 发布命名：out/MiSound-Auto-0.30.0.apk
```

环境要求：

- JDK 17
- Android SDK：compileSdk 35、build-tools 35.0.0；在 `local.properties` 指定 `sdk.dir`
- 首次构建需联网拉取 Kotlin 2.5.0 / AGP 8.8.2 / Compose 1.9.0 / Material3 1.4.0；
  `settings.gradle.kts` 已把阿里云镜像放在最前，国内网络可直连
- 签名使用 `~/.android/debug.keystore`，可在 `app/build.gradle.kts` 的 `signingConfigs` 修改

> View 时代的手工构建链（`tools/build_apk.sh`）已移除，请统一使用 Gradle 构建。

> 关于 miuix：所有 miuix 发布版本都要求 `minCompileSdk=37`，当前 SDK 只到 35，
> 因此组件库使用 Material3 + 自绘 HyperOS 配色。详见 [docs/09](docs/09-整体迁移Compose.md)。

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
│   ├── build.gradle.kts              # Compose / Material3 / Xposed 编译依赖
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml       # 模块声明 / Provider / queries
│       ├── assets/xposed_init        # 入口：ModuleEntry
│       ├── java/com/hyperfix/misoundx/
│       │   ├── Config.kt             # 全局常量（包名、键名、档位值）
│       │   ├── ModuleEntry.kt        # LSPosed 入口
│       │   ├── core/                 # 偏好、日志仓库、IPC、Hook 日志
│       │   ├── hook/                 # 引擎、探针、规则、配置读取
│       │   └── ui/                   # MainActivity、Splash、UiState、UiMetrics
│       │       └── compose/          # AppRoot / AppState / 三个 Screen
│       └── res/                      # values / drawable / mipmap（旧布局已移除）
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

架构说明：

- **v0.30.0 起 UI 为 Jetpack Compose**：`ui/compose/AppRoot` 负责主题与脚手架，`AppState` 持有可观察状态与业务动作，三个 Screen 只负责渲染；`core/*` 与 `hook/*` 零改动
- v0.17.0 曾参考 [HyperExtreme](https://github.com/22Frederic/HyperExtreme) 的组织方式做重构——只提炼设计思路，不复制代码（该项目为 AGPL-3.0）
- `UiState.kt` 状态对象化；`UiMetrics.kt` 集中动效/刷新常量
- `hook/ConfigFlag.kt` 统一跨进程配置读取，解决 `XSharedPreferences` 快照缓存导致的开关失效

---

## 风格来源与引用

界面风格参考 [YuKongA/miuix](https://github.com/YuKongA/miuix)（上游 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)）——一个面向 Compose Multiplatform 的 **HyperOS / miuix 风格 UI 组件库**（Apache-2.0）。

| 项 | 说明 |
|---|---|
| 仓库用途 | 提供与小米 HyperOS 设计规范一致的 Compose 组件（Scaffold、Card、Switch、NavigationBar、Glass 等），支持 Android / Desktop / iOS / Web |
| 引用方式 | **仅作设计规范参考**：配色、圆角、字阶、组件尺寸对齐其规范；**未引入其代码或 Maven 依赖** |
| 与当前项目的关系 | 非 fork、非依赖。当前 UI 基于 Jetpack Compose + Material3 自实现；miuix 所有发布版本均要求 `minCompileSdk=37`，当前 SDK 35 环境无法接入，详见 [docs/09](docs/09-整体迁移Compose.md) |
| 后续演进 | SDK 升到 37 后，可将 `ui/compose/` 下的容器组件替换为 miuix，业务层不受影响 |

---

## 数据契约

以下键名/协议跨进程共享，**改名等于配置失效**：

```
SharedPreferences 文件 : hyperfix_prefs
总开关                 : enabled
详细日志               : diagnostic_logging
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
| [整体迁移 Compose](docs/09-整体迁移Compose.md) | v0.30.0 View → Compose/Material3、构建系统迁移、踩坑记录 |
| [切换链路稳定性修复](docs/10-切换链路稳定性修复.md) | v0.30.1–v0.34.0 P0–P4 根因、修复、验证 |
| [入口失活自愈](docs/11-入口失活自愈.md) | v0.36.0 入口就绪上报、一键恢复、延迟清理、自动拉起、直写兜底 |
| [功能整合与设备锁定检查](docs/12-功能整合与设备锁定检查.md) | v0.38.0 重复逻辑收敛、解锁入口、锁定变更轮询、边界场景 |
| [按钮去重与文案区分](docs/13-按钮去重与文案区分.md) | v0.38.1 合并诊断导出、锁定按钮独立文案、手动/自动恢复区分 |
| [内部切档通道 B 方案](docs/15-内部切档通道B方案.md) | v0.40.0 AudioEffectCenter 主通道、回读防假成功、A 直写偏好默认降级 |
| [蓝牙回扬声器沉浸声联动修复](docs/16-蓝牙回扬声器沉浸声联动修复.md) | v0.40.1 B 通道补充 spatial 控制、顺序修正、入口失效降级 |

---

## 已知限制

- v0.30.0 已完成构建、签名与静态校验，**尚未在真机逐项点检**（Compose 首帧、深浅色、导航与设备锁定渲染）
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
界面风格参考 [YuKongA/miuix](https://github.com/YuKongA/miuix)（Apache-2.0）的设计规范，同样未复制其代码、未引入依赖。

### 第三方组件

- 导航手写字体 `nav_handwrite.ttf`：取自 [霞鹜文楷（LXGW WenKai）](https://github.com/lxgw/LxgwWenKai) 的子集（仅「主页设置关于」6 字），
  遵循 **SIL Open Font License 1.1**，衍生字体已改名（不含原保留名称），许可证全文见 [`OFL-NavHandwrite.txt`](OFL-NavHandwrite.txt) 与 APK 内 `assets/OFL-NavHandwrite.txt`。
- GitHub mark 图标仅用于指向本项目仓库。
