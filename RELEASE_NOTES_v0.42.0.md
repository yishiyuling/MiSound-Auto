# MiSound Auto v0.42.0（versionCode 51）

## 变更摘要

界面风格切换为 **Liquid Glass 液态玻璃**（参考 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)，
Apache-2.0），基于本地最新 **v0.41.1** 业务逻辑改造，**仅渲染层变化**，切换链路、设备锁定、
B/A 双通道、统一回读校验、生命周期轮询与单测全部保持不变。

## 新增

- `ui/liquid/`：`LiquidEngine`、`LiquidModifiers`、`LiquidComponents`、`LiquidPhysics`、`LiquidIcons`
- 双层折射管线：`meshBackdrop`（流体背景 → 卡内玻璃采样）+ `contentBackdrop`（背景 + 滚动内容 → 悬浮顶栏/导航采样）
- 悬浮液态玻璃顶栏、底栏胶囊标签栏、大屏左侧悬浮导览条
- 玻璃卡片 / 弹性胶囊按钮 / 水滴开关 / 操作卡 / 状态徽标
- 边到边沉浸（`setDecorFitsSystemWindows(false)`）+ 深浅色系统栏图标同步
- Liquid Glass 色板（accent / status / scrim）

## 保留与兼容

- 三个页面交互与信息结构不变：主页状态概览 + 档位 / 沉浸声、设置七个开关 + 设备锁定、关于诊断导出 + 仓库
- `PENDING_TIMEOUT_MS` 回执关闸、「已下发」禁用态、无乐观高亮、恢复入口语义区分
- 2 秒轮询仅在 `RESUMED` 运行，`ON_PAUSE` 暂停
- Android 12 以下 / 无 RuntimeShader 设备自动降级为高斯模糊与纯色高光

## 校验

- `python tests/verify_repo.py`（新增 P13-1~P13-7，共 70 项不变量）
- `python tests/verify_apk.py`（关键符号新增液态组件 7 项）
- `./gradlew :app:testReleaseUnitTest`（EffectPolicy 13 项）

## 版本

- versionCode 50 → 51，versionName 0.41.1 → 0.42.0
- 产物：`out/MiSound-Auto-0.42.0.apk`
