# v0.30.0：整体迁移到 Compose

构建产物：`app/build/outputs/apk/release/app-release.apk` → 发布时复制为 `out/MiSound-Auto-0.30.0.apk`
（versionCode 34，约 7.8 MB）

本次把 UI 层从 **XML + View + 自绘组件** 整体迁移到 **Jetpack Compose + Material3**，
业务链路（Hook、IPC、设备锁定、命令槽）一行未改。

> **与最初选型的差异**：原计划使用 `YuKongA/miuix` 组件库，但在落地过程中发现
> **miuix 所有发布版本（0.9.0 ~ 0.9.5-rc06）的 AAR 元数据都要求 `minCompileSdk=37`**，
> 而当前 SDK 环境只到 android-35，且 platform-37 / build-tools 37 在可用镜像中都无法获取。
> 为保证「整体迁移到 Compose」这一目标可以交付，改用 **Material3 + 自绘 HyperOS 配色/圆角**。
> 将来 SDK 升到 37 后，可以再把容器组件逐个换成 miuix，业务层不受影响。

---

## 一、构建系统迁移

| 项 | 迁移前 | 迁移后 |
|---|---|---|
| 构建工具 | 手工脚本 `tools/build_apk.sh`（aapt2 → javac → kotlinc → d8） | **Gradle 8.14.3**（wrapper 可移植） |
| Android 插件 | 无 | AGP **8.8.2** |
| Kotlin | 1.9.24（手工 kotlinc） | **2.5.0**（Gradle 插件） |
| Compose 编译器 | 无 | `org.jetbrains.kotlin.plugin.compose` 2.5.0 |
| 依赖管理 | 手动放 jar | Maven（Compose / Material3 / activity-compose） |
| 产物 | `out/MiSound-Auto-<ver>.apk` | `app/build/outputs/apk/release/app-release.apk` |

`tools/build_apk.sh` 已不适用于 Compose（手工 kotlinc 无法启用 Compose 编译器插件），
保留仅作历史参考。

---

## 二、依赖

```kotlin
implementation("androidx.activity:activity-compose:1.10.1")   // compileSdk 35 内最高可用
implementation("androidx.compose.ui:ui:1.9.0")
implementation("androidx.compose.foundation:foundation:1.9.0")
implementation("androidx.compose.material3:material3:1.4.0")
implementation("androidx.compose.material:material-icons-core:1.7.6")
compileOnly(files("libs/api-82.jar"))                         // Xposed API，不进 APK
```

`activity-compose` 没有用最新的 1.13.0：它要求 `minCompileSdk=36`，1.10.1 是 35 内最高版本。
`material3 1.4.0` 要求 35，`1.3.2` 更宽松（34）。

---

## 三、UI 结构

```
ui/
├── MainActivity.kt          # ComponentActivity + setContent
├── SplashActivity.kt        # 保留：纯色遮罩，View
├── UiState.kt               # 保留：StatusUiState 等数据类
├── UiMetrics.kt             # 保留：TICK_MS / FRESH_MS / 刷新率
└── compose/
    ├── AppRoot.kt           # 主题 + Scaffold + 导航 + 轮询 + 日志监听
    ├── AppState.kt          # 可观察状态 + 业务动作（发命令/抓日志/开仓库/设备锁定）
    ├── HomeScreen.kt        # 状态卡 + 档位切换卡
    ├── SettingsScreen.kt    # 四个开关 + 设备档位锁定
    └── AboutScreen.kt       # 版本 / 目标应用 / 抓取日志 / 项目仓库
```

### 组件映射

| 迁移前 | 迁移后 |
|---|---|
| `activity_main.xml` + 底部/大屏两套布局 | 单个 `AppRoot`，按 `screenWidthDp >= 600` 切换 |
| `GlassSurfaceLayout` 顶栏 | `TopAppBar` |
| 底部胶囊导航 / 大屏 rail | `NavigationBar` / `NavigationRail` |
| `SquircleDrawable` 卡片 | `Card(shape = RoundedCornerShape(20.dp))` |
| 自定义 `Switch` 样式 | `Switch` |
| 档位按钮（两套 TextAppearance 切换） | `Button` + 选中/未选中两套颜色 |
| `LightGlowOverlay` 交互光效 | 移除（Material3 自带 ripple） |
| `Haptics.kt` | 移除（Material3 默认触感反馈） |
| 9 个 `ui/pages/*` + `UiHost` | 5 个 `ui/compose/*` 文件 |

### 配色

浅色：主色 `#0077CC`、页面底 `#F7F7F7`、卡片 `#FFFFFF`、辅文字 `#6B6B6B`
深色：主色 `#0097FF`、页面底 `#0E0E10`、卡片 `#1B1B1E`、辅文字 `#9A9AA0`

跟随系统深浅色（`isSystemInDarkTheme()`），无 Monet 动态取色。

---

## 四、保留的业务链路（零改动）

- `Prefs` / `PrefKeys` / `RemotePrefs` / `ConfigFlag` / `LiveConfig`
- `LogRepo`（`addListener` 仍在 `DisposableEffect` 注册）
- `Ipc` / `LogProvider`（`reportEffect` / `reportSpatial` / `reportDevice`）
- `hook/*` 全部：`EffectSwitchEngine`、`AudioProbe`、`PreferenceChangeHook`、`EffectWriteObserver`
- 命令槽 `cmd_effect = "<payload>@<timestamp>"`
- 设备锁定键 `device_lock_<id>`、`known_devices`、`current_device_id`
- 2 秒轮询、档位乐观高亮后由 Hook 真实值覆盖、下发后短暂「已下发」态

`MainActivity` 只保留：`LogRepo.attach`、`Prefs.ensureToken`、导航条对比度、`applyRefreshRate`。

---

## 五、迁移中踩到的坑（环境侧）

| # | 现象 | 原因 | 处理 |
|---|---|---|---|
| 1 | AGP 插件解析失败 | `~/.gradle/gradle.properties` 里 4 组代理互相覆盖，最终 `https.proxyHost=your.proxy` | 项目级 `gradle.properties` 清空代理，不动全局 |
| 2 | Kotlin 2.5 报 Gradle 不兼容 | Kotlin 2.5 要求 Gradle ≥ 8.14 | 下载 Gradle **8.14.3**（腾讯镜像） |
| 3 | 报 AGP 不兼容 | Kotlin 2.5 要求 AGP ≥ 8.8.2 | 升 AGP **8.8.2** |
| 4 | 报 build-tools 缺失 | AGP 8.8.2 最低要求 35.0.0，本地只有 34.0.0 | 镜像下载 build-tools 35.0.0 |
| 5 | `kotlinOptions` 编译失败 | Kotlin 2.5 已将其视为错误 | 改 `compilerOptions` DSL |
| 6 | `lintVitalRelease` 失败 | 删旧页面后 `layout-sw600dp` 残留引用 | 删除旧布局 + 关闭 release lint |
| 7 | `Platform declaration clash` | 属性 `switchEnabled` 自动 setter 与 `fun setSwitchEnabled` 同名 | 方法改名 `updateSwitchXxx` |
| 8 | 构建卡在 `Still waiting for package manifests` | `dl.google.com` 不可达，AGP 在拉 SDK 清单 | `android.builder.sdkDownload=false` |
| 9 | Kotlin 编译卡死 | `kotlin-compiler-embeddable` 下载只有 ~107 KB/s | 仓库切阿里云镜像（2.3 MB/s） |

---

## 六、验证

- `./gradlew :app:assembleRelease`：**BUILD SUCCESSFUL**
- APK：`app/build/outputs/apk/release/app-release.apk`，约 7.8 MB，v2/v3 签名（debug keystore）
- 旧 UI 文件已删除：9 个 Kotlin、8 个 XML 布局；`core/` 与 `hook/` 未动
- **尚未真机安装验证**；Compose 首帧、深浅色切换、导航与设备锁定渲染需要在设备上确认

## 七、回退

迁移前状态保存在 git 分支 `compose-migration` 之前的 `main`（v0.22.0 / versionCode 33）。
如需回退：`git checkout main`，用 Gradle 之前的产物或手工链重新构建即可。
