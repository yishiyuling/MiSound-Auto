# MiSound Auto v0.42.1（versionCode 52）

## 变更摘要

导航过渡动画对齐上游 Kyant0/AndroidLiquidGlass，补齐 v0.42.0 遗留的三处动效，业务逻辑与页面结构不变。

## 补齐内容

- **宽屏侧栏 `LiquidFloatingSideRail`**：纵向复用底栏同一套液态动效
  - `DampedDragAnimation` 弹簧指示胶囊（`spring(1f, 1000f, 0.001f)`），可上下拖拽，松手按 2.5% 阈值吸附最近项
  - 拖动速度驱动胶囊拉伸（`scaleY /= 1 - v*0.75`、`scaleX *= 1 - v*0.25`）
  - 按压反馈：整条栏放大、胶囊 `pressedScale = 76/56`、透镜折射 + 高光 + 阴影 + 内阴影随 `pressProgress` 渐入
  - 隐藏 accent 着色层录入 `tabsBackdrop`，指示胶囊通过 `rememberCombinedBackdrop` 折射着色图标
  - `InteractiveHighlight` 触点光斑跟随手指并回弹；面板拖动 ±4dp 偏移，松手 `spring(1f, 300f, 0.5f)` 回弹
  - `selectedTabIndex` 改为 `() -> Int`，与底栏接口一致
- **顶栏标题 `LiquidTopBar`**：`AnimatedContent` 过渡（淡入 220ms + 纵向滑入 `it/5`；淡出 140ms + 反向滑出）
- **页面切换**：`Crossfade` 由固定 220ms tween 改为与指示胶囊同源的 `spring(1f, 1000f, 0.001f)`，指示器滑动与页面淡入同步

## 校验

- `python tests/verify_repo.py`：10 项全过，不变量新增 P13-8~P13-10（共 73 项）
- `python tests/verify_apk.py`：9 项全过（关键符号 42 项）
- `./gradlew :app:testReleaseUnitTest`：EffectPolicy 13/13

## 版本

- versionCode 51 → 52，versionName 0.42.0 → 0.42.1
- 产物：`out/MiSound-Auto-0.42.1.apk`
