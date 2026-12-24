# LiquidGlass 液态玻璃风格（v0.42.0）

## 1. 背景

v0.42.0 在 **v0.41.1 全部功能与行为不变** 的前提下，把渲染层从 HyperOS 风格切换为
Liquid Glass 液态玻璃风格。业务链路（`core/*`、`hook/*`、`AppState`、IPC 契约、设备锁定、
B/A 双通道、统一回读校验）零改动，仅替换 `ui/liquid/` 与三个页面及根组件的渲染实现。

视觉与代码结构参考 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
（Apache-2.0）。

## 2. 上游引用策略

| 项 | 说明 |
|---|---|
| 上游分支 | `kmp`（Compose Multiplatform：`backdrop` 核心库 + Catalog `LiquidButton/Toggle/Slider/BottomTabs`） |
| 依赖门槛 | AGP 9.5.3 / Kotlin 2.5.0 / Compose 1.13.0 / `io.github.kyant0:shapes:1.2.1`，且为 KMP 工程 |
| 当前环境 | compileSdk 35、AGP 8.8.2、Compose 1.9.0、离线构建，**无法直接引入上游模块** |
| 落地方式 | 在 `ui/liquid/` 编写等价适配实现：保留 Backdrop 采样、RuntimeShader 高光、内/外阴影、Liquid 按钮 / 开关 / 悬浮标签栏的交互与着色结构，去掉 KMP 与外部 shapes 依赖 |
| 后续演进 | 升级到 Compose 1.13+ 后可把 `ui/liquid/` 替换为上游 `backdrop` 库，页面层 API 不变 |

## 3. 文件与职责

| 文件 | 行数（约） | 职责 |
|---|---|---|
| `ui/liquid/LiquidEngine.kt` | 840 | `LiquidRuntimeShader`（API 33+ `android.graphics.RuntimeShader` 封装）、`LiquidShaderCache`、`RenderEffect` 链式组合、`Backdrop` / `LayerBackdrop` 图层录制与采样、`ShapeProvider`、`BackdropEffectScope` |
| `ui/liquid/LiquidModifiers.kt` | 695 | `Modifier.drawBackdrop`（背景录制 + 折射采样）、`Modifier.layerBackdrop`（录入图层）、`Highlight`（高光描边，RuntimeShader 着色 + AI 降级 Plain）、`Shadow` / `InnerShadow` |
| `ui/liquid/LiquidComponents.kt` | 1220 | `LiquidPalette` 光学色板、`LiquidMeshBackground` 流体光影背景、`LiquidGlassCard`、`LiquidGlassButton`、`LiquidGlassToggle`（水滴开关）、`LiquidGlassActionCard`、`LiquidBadge`、`LiquidTopBar`、`LiquidFloatingBottomTabs`、`LiquidFloatingSideRail` |
| `ui/liquid/LiquidPhysics.kt` | 281 | 弹簧 / 阻尼 / 动画与手势物理常量与工具 |
| `ui/liquid/LiquidIcons.kt` | 230 | 自绘线性矢量图标（Home / Settings / About / SoundWave / SpatialOrbit / AlertBolt / ExportDoc / ExternalLink） |

页面层（`ui/compose/`）：

- `AppRoot.kt`：双层折射管线 + 悬浮顶栏 / 导航 + 生命周期感知轮询
- `HomeScreen.kt`：玻璃状态卡、恢复提示卡、档位 / 沉浸声胶囊按钮
- `SettingsScreen.kt`：七个水滴开关 + 设备档位锁定玻璃卡
- `AboutScreen.kt`：品牌 Hero 卡 + 诊断导出 / 项目仓库操作卡
- `Components.kt`：`SectionCard` / `SectionHeader` / `SelectButton`（桥接页面与 `ui/liquid`）

## 4. 双层折射管线

```
Box(contentBackdrop)                       ← 录制「背景 + 滚动内容」，供悬浮栏采样
 ├─ LiquidMeshBackground(meshBackdrop)     ← 流体光影底，单独录制给卡片 / 按钮采样
 ├─ 滚动页面（Home / Settings / About）
 └─ 顶层：LiquidTopBar / LiquidFloatingBottomTabs（或 SideRail）  ← 采样 contentBackdrop
```

- `meshBackdrop`：页面内玻璃卡片、按钮、开关折射流体背景，产生厚度与色散感
- `contentBackdrop`：顶栏与底栏采样「背景 + 内容」，卡片滚动经过下方时产生滚动穿透折射
- 两个 `LayerBackdrop` 由 `rememberLayerBackdrop()` 创建，`rememberLiquidGraphicsLayer()` 负责
  `GraphicsLayer` 的创建与 `DisposableEffect` 释放

## 5. 行为一致性清单（相对 v0.41.1）

- 轮询仍为 2 秒，且仅在 `ON_RESUME` 时运行、`ON_PAUSE` 暂停（`LocalLifecycleOwner` + `LifecycleEventObserver`）
- Hook 上报到达立即 `refreshEffect()`；命令回执到达解锁按钮、超时 `PENDING_TIMEOUT_MS` 兜底
- 无乐观高亮：档位 / 沉浸声高亮只看 Hook 上报真实值；回执未到时按钮显示「已下发」并禁用
- 设备锁定、解锁、锁定按钮独立文案、诊断导出单一入口、恢复入口语义区分全部保持
- 文案资源化补齐：`home_effect_section`、`home_spatial_section`、`home_spatial_on/off/unknown`、`about_badge_liquid`、`btn_pending`
- 配色更新为 Liquid Glass 色板（`hx_accent` / 状态色 / 启动遮罩），`MainActivity` 开启边到边，
  `AppRoot` 按深浅色同步状态栏与导航条图标

## 6. 适配与降级

| 能力 | 最低 API | 低于阈值时 |
|---|---|---|
| `RenderEffect` 模糊 / 链式效果 | 31（Android 12） | 自动降级为高斯模糊 / 半透明纯色表面 |
| `RuntimeShader` 高光着色 / 色散 | 33（Android 13） | 降级为 `HighlightStyle.Plain` 纯色高光 |
| 边到边 `setDecorFitsSystemWindows(false)` | 全版本（androidx） | 低版本仍按系统栏 inset 正常留白 |

项目 `minSdk=26`，Android 12 以下仍可安装运行，仅视觉效果简化。

## 7. 校验

- `python tests/verify_repo.py`：新增 P13-1~P13-7（液态引擎 / 双层管线 / 悬浮导航 / 边到边 / 三页组件接入 / 文件齐全 / 文案资源化）
- `python tests/verify_apk.py`：dex 关键符号新增 `LiquidGlassCard`、`LiquidGlassButton`、`LiquidGlassToggle`、
  `LiquidFloatingBottomTabs`、`LiquidMeshBackground`、`LiquidTopBar`、`layerBackdrop`
- `./gradlew :app:testReleaseUnitTest`：`EffectPolicy` 13 个用例保持通过
- 版本：`Config.VERSION = "0.42.0"`、`versionCode = 51`

## 8. 导航过渡动画（v0.42.1 对齐上游）

| 组件 | 动效 | 对齐上游 |
|---|---|---|
| `LiquidFloatingBottomTabs` | 指示胶囊 `DampedDragAnimation`（`spring(1f, 1000f, 0.001f)`）+ 速度拉伸 + 2.5% 吸附阈值 + 按压透镜/高光/阴影/内阴影 + `InteractiveHighlight` 光斑 + 面板 ±4dp 偏移回弹 | 与上游 `LiquidBottomTabs` 结构、弹簧参数一致 |
| `LiquidFloatingSideRail` | 纵向复用同一套 `DampedDragAnimation` 与 `InteractiveHighlight`：可上下拖拽吸附、按压放大与透镜折射、accent 隐藏层供胶囊折射着色图标、面板偏移回弹 | 沿用底部标签栏同一套物理与视觉参数（上游无侧栏组件） |
| `LiquidTopBar` | 标题变化 `AnimatedContent`：淡入 220ms + 纵向滑入 `it/5`，淡出 140ms + 反向滑出 | 本地扩展，动效时长与页面过渡一致 |
| 页面切换 | `AppRoot` 的 `Crossfade` 使用 `spring(1f, 1000f, 0.001f)`，与指示胶囊 `valueSpec` 同一物理曲线 | 消除指示器与页面淡入不同步 |

与上游的少量参数差异（不影响手感）：底栏模糊 10dp（上游 8dp）、底栏 lens 22/24dp（上游 24/24dp）、
整条栏按压放大 +12dp/宽度（上游 +16dp）、按压缩放 76/56（上游 78/56）、隐藏层图标缩放 1.18（上游 1.20）。

## 9. 已知限制

- 尚未真机逐项点检（Liquid Glass 首帧、深浅色、悬浮导航拖拽动画、滚动折射性能）
- 低端机 / Android 12 以下高光与模糊能力降级，视觉弱于 Android 13+
- 上游 `kmp` 分支无法直接依赖，`ui/liquid/` 为适配实现，升级 Compose 后可回归上游库
