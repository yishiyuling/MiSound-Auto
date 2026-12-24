# 变更日志

本文件记录用户可见或架构层面的重要变化。完整技术说明见 [docs/](docs/)。

## v0.42.1（versionCode 52）

导航过渡动画对齐上游 Kyant0/AndroidLiquidGlass：

- 宽屏侧栏 `LiquidFloatingSideRail` 补齐动效：`DampedDragAnimation` 纵向弹簧指示胶囊（可上下拖拽吸附，速度拉伸）、
  按压时胶囊/整条栏放大与透镜折射、高光/阴影/内阴影按 `pressProgress` 渐入、隐藏 accent 层 + `layerBackdrop`
  供指示胶囊折射着色图标、`InteractiveHighlight` 触点光斑
- 顶栏标题 `LiquidTopBar` 增加 `AnimatedContent`（淡入 + 轻微纵向滑入，淡出更快）
- 页面过渡 `Crossfade` 由固定 220ms tween 改为与指示胶囊同源的 `spring(1f, 1000f, 0.001f)`，两者同物理曲线同步
- `LiquidFloatingSideRail` 入参对齐底栏：`selectedTabIndex: () -> Int`
- `verify_repo` 新增 P13-8~P13-10（共 73 项不变量）
- 版本 0.42.0(51) → 0.42.1(52)

## v0.42.0（versionCode 51）

界面风格切换为 **Liquid Glass 液态玻璃**（参考 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)，仅渲染层，业务链路不变）：

- 新增 `ui/liquid/` 五个文件：`LiquidEngine`（RuntimeShader / Backdrop 采样 / 图层录制）、
  `LiquidModifiers`（drawBackdrop / layerBackdrop / Highlight / Shadow / InnerShadow）、
  `LiquidComponents`（流体光影背景、玻璃卡片、弹性按钮、水滴开关、悬浮顶栏 / 标签栏 / 侧栏）、
  `LiquidPhysics`（弹簧 / 阻尼 / 手势物理）、`LiquidIcons`（自绘线性图标）
- 双层折射管线：`meshBackdrop` 录制流体背景供页面内玻璃采样；`contentBackdrop` 录制背景 + 滚动内容供悬浮顶栏 / 导航采样，滚动穿透折射
- 三个页面改为液态玻璃渲染：主页玻璃状态卡 + 胶囊档位 / 沉浸声按钮；设置页水滴开关 + 玻璃设备锁定；关于页品牌卡 + 玻璃操作卡
- 边到边沉浸：`MainActivity` 开启 `setDecorFitsSystemWindows(false)`，`AppRoot` 随深浅色同步状态栏 / 导航条图标
- 保留 v0.41.1 全部行为：生命周期轮询（RESUMED 才轮询）、批量 IPC、B/A 双通道、统一回读校验、单测与静态校验
- 补全文案资源化（`home_effect_section/home_spatial_*/about_badge_liquid`、组件 `btn_pending`）
- 配色更新为 Liquid Glass 色板（accent / status / scrim），`docs/18` 记录风格来源与架构
- 版本 0.41.1(50) → 0.42.0(51)

## v0.41.1（versionCode 50）

架构收口（行为保持不变，未推送）：

- 引擎存储拆分：新增 `EngineStorage`（193 行），承接状态 SP 读写、applied 持久化、用户记忆、
  目标应用偏好定位/同步与 A 直写兜底；`EffectSwitchEngine` 保留同名薄封装供状态机调用（1739→1610 行）
- 统一两套回读校验：`verifyApplied` 与 `verifyInternalApplied` 合并为单一 `verifyApplied(..., VerifyChannel)`，
  `VerifyChannel.PREF/INTERNAL` 共用过期检查、失配处理与日志（`onVerifyMismatch`）
- `verify_repo` 新增 P12-11/P12-12（共 63 项）；`verify_apk` 关键符号 35 项
- 版本 0.41.0(49) → 0.41.1(50)

## v0.41.0（versionCode 49）

主项目性能与可维护性优化（行为保持不变）：

- UI 轮询随生命周期：`AppRoot` 用 `LocalLifecycleOwner` 监听 `ON_RESUME/ON_PAUSE`，
  仅在前台 RESUMED 时运行 2 秒轮询，退后台自动暂停；设备列表仅在内容变化时赋值
- 批量 IPC：`LogProvider` 新增 `getPrefs`（一次返回多键），`Ipc.readPrefs`；
  `pollCommand` 每拍一次批量读齐 `enabled / cmd_effect / device_lock_<dev>`，
  `ConfigFlag.readAll` 改为一次 `Ipc.readPrefs`（LiveConfig 每次 D 日志闸门从 2 次 IPC 降为 1 次）
- B 成功后的偏好同步合并：`syncStoredEffect` + `syncStoredSpatial` 合并为 `syncStoredState`
  （一次解析/一次 commit/一次广播），并在内部通道工作线程执行，不再在主线程落盘
- 并发与过期保护：`applySeq` 序号使 B 通道旧 worker 结果回主线程时自动丢弃；
  沉浸声内部降级请求 400ms 同目标去重；`HookLog` 去重状态加锁
- 能力矩阵兜底：未捕获 Preference 合法值集合时，用 `InternalEffectChannel` 探测的
  `supportedEffectValues()` + `none` 作为合法集合，提前回退不支持的档位
- 纯逻辑抽取与单测：新增 `EffectPolicy`（目标归一化/手动窗口/间隔闸/重试延迟/沉浸声策略）
  并由引擎实际调用；新增 `EffectPolicyTest`（13 个 JUnit 用例）；CI 增加 `unit-test` 任务
- 文案资源化：`已下发 / 运行中 / 待命` 移入 `strings.xml`；README 已知限制版本号更新
- `verify_repo` P0–P12 共 61 项不变量；`verify_apk` 关键符号 34 项
- 版本 0.40.1(48) → 0.41.0(49)

## v0.40.1（versionCode 48）

修复「蓝牙切回扬声器时杜比已生效但沉浸声没有自动打开」：

- `InternalEffectChannel` 补齐沉浸声能力：
  - 新增 `readSpatialActive()` / `applySpatialAndVerify(on)`：调用 `setEffectActive("spatial", on)`，
    400ms 轮询 `isEffectActive("spatial")` 回读；明确不支持时返回 `Unavailable`
- B 主路径联动沉浸声：
  - 主音效 `applyAndVerify` 回读成功后，在同一工作线程执行 `bHandleSpatial`：
    切杜比且「杜比时自动开沉浸声」开启时确保 spatial=on（覆盖 `setEffectDeactivate` 的清空效果）；
    切非杜比且「切走还原沉浸声」开启且为模块开启时关闭 spatial
  - spatial 已处于目标状态时不改写 `spatial_forced`（不冒充用户强制开启）
  - B 沉浸声失败时仅回退偏好入口再试一次（不再重复回调 B）
- `setSpatial` 入口优先级：Preference 回调 → B 内部通道 spatial（回读确认）
  - 设置页未打开或 Fragment 已销毁时手动/自动沉浸声切换仍可生效
  - B 可用且入口已标记待验证时直接以 B 回读为准，避免旧控件值误判「已是开启」
- `spatialPref` 延迟清理：`onSpatialDetached` 不再立即清空，先标记 `spatialPrefStale` 尝试，
  捕获 `not attached` / `has been destroyed` 才清理（非 FW 机型兜底）
- B 沉浸声成功后同步目标偏好 `spatial_audio_switch` 并发送刷新广播
- `verify_repo` 新增 P11-1…P11-5 不变量（共 51 项）；`verify_apk` 关键符号扩至 32 项
- 版本 0.40.0(47) → 0.40.1(48)

## v0.40.0（versionCode 47）

后台失活治理：B 方案（应用内部切档通道）作为主路径，A 方案（直写偏好 + 刷新广播）保留为默认降级路径：

- 新增 `hook/InternalEffectChannel.kt`：
  - 反射调用框架隐藏类 `android.media.audiofx.AudioEffectCenter`：
    `getInstance(Context)`、`setEffectActive(String, boolean)`、`isEffectActive/isEffectSupported/isEffectAvailable(String)`
  - 切换前通过 `mPresenter.setEffectDeactivate()`（或逐个 `setEffectActive(name,false)`）关闭旧主音效，
    再激活目标 `dolby` / `misound`；`none` 则关闭全部主音效
  - 调用后在 400ms 窗口内轮询 `isEffectActive` 回读，回读一致才返回 `Ok`，否则 `Mismatch` 降级，杜绝假成功
  - 能力探测结果写入日志（`B/内部切档通道就绪/不可用`），不可用后冷却 60 秒再探测
- `EffectSwitchEngine` 接入：
  - `apply()` 优先走 B（独立单线程执行器，不阻塞主线程），失败/不可用才进入 `executeFallback`
  - B 成功后同步目标应用偏好存储 `effect_selection` 并发送刷新广播，避免下次打开设置页读到旧值
  - B 成功后 300ms 再次回读，若被外部改走则上报真实值并重新排队
  - B 可用时 `reportReady(true)`，不再要求用户打开「音质音效」页；`maybeSilentRecover` 不再先用 A 直写
  - `executeFallback` 完整保留原 Preference 回调路径与 A 直写偏好路径（`fallbackWrite` 语义不变）
  - 偏好存储定位增强：已捕获名 → 默认候选 → 扫描 `shared_prefs` 目录中含 `effect_selection` 的 xml
- `verify_repo` 新增 P10-1…P10-5 不变量（共 46 项）；`verify_apk` 关键符号扩至 28 项
- 版本 0.38.1(45) → 0.40.0(47)

## v0.38.1（versionCode 45）

按钮去重与文案语义区分（仅界面层，不改 Hook / IPC / 切换链路）：

- 关于页合并导出入口：删除与「导出诊断信息」重叠的「抓取日志」卡片与 `AppState.captureLog()`；
  诊断导出保留状态快照 + 设备列表 + 完整日志；清理 5 条旧字符串资源
- 设备锁定按钮改名：「锁定小米 / 锁定杜比 / 锁定原声」，与主页「小米音效 / 杜比 / 原声」
  临时切换按钮区分；锁定提示补充「与主页的临时切换不同」
- 恢复入口语义区分：设置开关更名「入口失效时自动静默恢复」（副标题说明后台直写、与手动打开互补）；
  主页恢复按钮改为「手动打开音质音效页」
- `verify_repo` 新增 P8-1/P8-2/P8-3 不变量（共 41 项）
- 版本 0.38.0(44) → 0.38.1(45)

## v0.38.0（versionCode 44）

功能重复整合与设备档位锁定专项修复：

- 重复逻辑收敛（行为保持不变）：
  - `Ipc` 9 个上报方法与 3 个查询方法统一走私有 `call()`（自动附带 token、吞异常）
  - `RemotePrefs.readBool` 成为布尔配置读取的唯一三态实现，`RemotePrefs.bool(context…)` 与
    `ConfigFlag.read` 均委托它；删除未使用的 `ConfigFlag.readOr`、`RemotePrefs.isEnabled/isDiagnosticEnabled`、`Prefs.isEnabled`
  - `LogRepo` 抽出 `beatSp/persistBeat` 统一 5 处 SP 持久化；删除 3 个无调用的时间戳 getter
  - `LogProvider` 抽出局部 `fail()`；`setDevice` 单次 `apply()` 并清洗设备名分隔符
  - `AppState` 抽出 `persistSwitch` 统一 7 个开关写入（标题改取字符串资源）；设置加载一次取 SP；
    `buildStatus` 复用 `heartbeatAgeMs`；设备列表过滤畸形条目
  - `Config.DEVICE_SPEAKER` 统一 `"speaker"` 常量；引擎与日志清理全限定名调用
- 设备锁定有效性修复：
  - 新增解锁入口：设置页已锁定设备显示「解锁」（`AppState.clearLock` + `Prefs.remove`）
  - 锁定变更/解锁即时生效：`pollCommand` 每 2 秒 `watchLockConfig` 比对「设备+锁定」签名
  - 解锁时清空残留 `appliedLock`，避免重新锁成同一值时被误判为「锁定未变」
  - 解锁时丢弃队列中 `lock:*` 来源的旧锁定目标；`maybeSilentRecover` 直写兜底改为遵守当前锁定值
  - 蓝牙/有线设备名含 `,`/`|` 时清洗标识与标签，避免 `known_devices` 解析出假设备或锁定键错位
- 校验：`verify_repo` P0–P7 共 38 项不变量；`verify_apk` 关键符号 24 项
- 版本 0.37.0(43) → 0.38.0(44)

## v0.37.0（versionCode 43）

架构自查修复：消除"显示已切换但实际未生效"与前台自动拉起：

- UI 不再乐观高亮：`AppState.sendCommand` 只写命令槽并进入 pending，档位/沉浸声高亮只跟随
  Hook 上报的真实值；回执期按钮保持禁用，真实值到达或 2.8 秒超时才解锁
- 静默兜底不假成功：`fallbackWrite` 成功后不再 `reportEffect` / 推进 applied / 清队列，
  仅记录 `fallback-sp` 并继续排队；等真实入口或应用回写后再上报
- 回读语义修正：`verifyApplied` 不再用"自己 setValue 后的控件值"证明生效，
  改为检测应用回调回写/回滚（`lastCallbackValue/At`）
- 自动恢复改为后台静默：删除 Hook 侧 `startActivity` 自动拉起与模块 UI 侧自动跳转；
  仅保留用户点击「打开音质音效页」按钮（手动）与静默直写偏好
- 总开关单一来源：HomeScreen 直接读 `switchEnabled`；移除 `StatusUiState.enabled`
- 命令提示文案改为"等待目标应用确认"
- `verify_repo` 新增"引擎不得启动界面 / 模块不自动跳转"等不变量（共 30 条）
- 版本 0.36.1(42) → 0.37.0(43)

## v0.36.1（versionCode 42）

自动拉起扩展为"失活即拉起"并默认开启：

- `auto_wake_entry` 默认值改为开启；无排队目标、仅入口失效时等待 60 秒后拉起（节流 5 分钟）；
  有排队目标仍为 8 秒 / 节流 30 秒
- 模块 UI 侧兜底：打开模块时若入口未就绪（含目标进程失活），延迟 1.2 秒自动拉起目标设置页
  （每次前台会话一次，可在设置页关闭开关）
- 修正自动拉起日志中的等待时长计算
- 版本 0.36.0(41) → 0.36.1(42)

## v0.36.0（versionCode 41）

针对"设置页退出 / 目标失活后无法自动切换"的入口自愈与兜底：

- 入口就绪上报：Hook 在捕获/清理 pref 时经 `Ipc.reportReady` → `LogRepo.hookReady` 上报；
  主页状态卡新增「切换入口：就绪 / 未就绪 / 未知」
- 一键恢复：入口未就绪或目标应用失活（心跳 > 3 分钟）时，主页显示提示卡与「打开音质音效页」按钮
  （`AppState.openTargetSettings`，前台启动）
- 延迟清理入口：`onPreferenceDetached` 不再立即清空 pref/listener，改为 `prefStale` 标记；
  apply 先试，真抛 not attached 才清理并上报未就绪
- 回到设置页补执行：`SettingsActivityProbe.onResume` 调 `engine.onSettingsResumed()` → `flushDesired`
- 自动拉起（默认关）：`auto_wake_entry` 开关；入口失效且排队等待 ≥8 秒时尝试
  `startActivity(HeadsetSettingsActivity)`，节流 30 秒
- 无 UI 兜底：入口为空时尝试直写目标应用偏好（`effect_selection`）+ 发送
  `miui.intent.action.ACTION_AUDIO_EFFECT_REFRESH` 广播（`fallbackWrite`）
- `verify_repo.py` 不变量扩展至 P0–P5（26 条）
- 版本 0.35.0(40) → 0.36.0(41)

## v0.35.0（versionCode 40）

功能盘点后的代码清理与设置页补全：

- 入口去重：`ModuleEntry` 删除重复的 `prefHook` / `engine` 装载两行
- 死代码清理：
  - `UiMetrics` 仅保留 Compose 版常量（移除 View 时代按压/光效/玻璃/采样参数与重复的 `MAX_LOG_LINES`）
  - `UiState` 仅保留 `StatusUiState`（删除 `topStatusText` 与三个未用状态类）
  - `HookDsl` 删除未调用的 `callStaticMethod` / `setObjectField` / `debugProtect`
  - `AudioProbe` 删除只写不读的 `btNameByAddr`
  - `Config` 删除未启用的 `REFRESH_ACTION`、`NONE_TOKENS`
  - 删除 `isRestoreEnabled`（Prefs/RemotePrefs）与 `restore_on_disconnect` 契约
  - `Ipc.readPrefString` 删除，`RemotePrefs.string(ctx)` 改走三态 `lookupPrefString`
  - 删除无调用的 `LogRepo.d()` / `LogRepo.clear()`
- 常量与公共片段收敛：
  - `PrefKeys` 新增 `CMD_SLOT` / `RULE_AUTO` / `HIGH_REFRESH`；`Config` 新增 `CMD_SPATIAL_ON/OFF`
  - 引擎抽取 `lockValueOf` / `readControlValue`；`VALUE_NONE` 改用 `Config.EFFECT_NONE`；`DEV_NONE` 更名 `DEV_ID_NONE`
  - Compose 抽取 `ui/compose/Components.kt`（SectionCard / SectionHeader / SelectButton）
  - `AppState` 抽取 `copyText`；`refresh` 不再重复 `buildStatus`；状态卡 `enabled` 单一来源 `switchEnabled`
- 设置页补回迁移时遗漏的两项：
  - 「详细日志」开关（写 `diagnostic_logging`），副标题回显 Hook 侧实际值（`LogRepo.hookDiag`）
  - 「优先高刷新率」开关（写 `high_refresh`）
  - 详细日志默认值统一为关闭（`Prefs` / `RemotePrefs`），与 Hook 侧 fail-closed 语义一致
- 版本 0.34.0(39) → 0.35.0(40)

## v0.34.0（versionCode 39）

切换链路 P4（收尾与门禁）：

- 记忆来源判定：`onPreferenceTouched` 增加 `fromUser`；只有 `callChangeListener`（用户确认选择）
  才写 `last_user_effect`，`ListPreference.setValue` 路径（应用代码/异步回写）仅上报真实值
- APK 门禁：新增 `tests/verify_apk.py`，校验 versionCode/Name、min/targetSdk、非 debuggable、
  无危险权限、签名有效、P0–P4 关键 dex 符号、体积范围
- 清理废弃构建链：移除 `tools/build_apk.sh`，README 与 `verify_repo.py` 同步
- 诊断导出：关于页新增「导出诊断信息」，复制版本/目标/档位/开关/设备列表/日志快照
- 版本 0.33.0(38) → 0.34.0(39)

## v0.33.0（versionCode 38）

切换链路 P3（收尾与质量保障）：

- 命令游标持久化：`last_cmd` 写入 `misoundx_state`，`restoreApplied` 时恢复；
  进程重建后不再重放上次已消费的手动命令（新命令 raw 不同仍会执行）
- 记忆静默窗口：`execute` 成功后 1 秒内，`onPreferenceTouched` 只上报真实值、
  不写 `last_user_effect` —— 应用在 listener 返回后异步回写 misound 不再污染记忆
- 恢复后首次回读校验：入口重新捕获时 300ms 回读控件，记录值与实际不一致则按记录目标
  重切一次（`restore-verify`，不嵌套校验；设备已变则跳过）
- 静态校验脚本修正：版本检查去掉已废弃的 `build_apk.sh`；构建产物检查排除
  Gradle 的 `app/build`；新增第 9 项「切换链路不变量（P0-P3）」15 条
- 新增 [docs/10](docs/10-切换链路稳定性修复.md) 汇总 P0–P3 根因、修复与验证
- 版本 0.32.0(37) → 0.33.0(38)

## v0.32.0（versionCode 37）

切换链路 P2（持久化 / 异常处理 / 能力探测 / 拒绝冷却）：

- `applied*` 持久化：成功时写 `misoundx_state`（新增 `last_applied_lock`），`attach` 时恢复；
  进程重建后设备与锁定未变则不再重复切换
- 异常处理扩展：`not attached` / `has been destroyed` 按消息判定（不限异常类型）；
  `onApplyFailure` / `onApplyRejected` 清空内存与持久化状态，并回读控件真实值上报
- 档位能力探测：捕获偏好时从 `ListPreference.getEntryValues()` 读取合法值集合；
  `apply` 遇到不在集合内的档位回退小米音效（若可用），否则跳过并记 W
- 被拒冷却：`onApplyRejected` 记录 30 秒冷却，poll 兜底补执行在冷却期内不重试；
  新设备事件或手动命令立即清除冷却
- 版本 0.31.0(36) → 0.32.0(37)

## v0.31.0（versionCode 36）

切换链路 P1 优化（偶发不生效的余项）：

- 手动命令优先窗口：手动切档后 5 秒内，同设备事件不再按锁定/自动规则重判覆盖用户选择
  （换设备仍立即生效）
- 执行后回读校验：`execute` 成功后 300ms 回读控件真实值；不一致时按实际值上报并重试一次
  （不嵌套校验）；控件无 `getValue` / 已切换到新目标时跳过
- 命令槽合并：新手动命令取消旧的排队自动目标；UI 在收到实际档位回报前
  （或 2.8 秒超时）禁用档位与沉浸声按钮，避免 2 秒内连点导致"点了 A 却执行 B"
- `deviceId` 稳定化：蓝牙 MAC↔名称缓存，拿不到 MAC 时沿用缓存标识；
  多台蓝牙按「A2DP 优先 + 标识字典序」稳定排序；`wire` 名称空安全
- 版本 0.30.1(35) → 0.31.0(36)

## v0.30.1（versionCode 35）

切换链路 P0 修复（针对偶发不生效 / 只切到小米音效）：

- `onPreferenceChange` 返回 false 不再当成功：不 `setValue`、不推进 `applied*`、不 `reportEffect`，
  改为入队重试（`onApplyRejected`）
- 切杜比前先打开沉浸声：新增 `openSpatialBeforeDolby()`；若应用仍拒绝且沉浸声是本次刚开的，
  200ms 后重试一次
- 自触发隔离：引擎调用 listener / setValue / setChecked 期间置 `selfCall`，
  `PreferenceChangeHook` 跳过对应回调，避免模块自己或应用回写的值被记成"用户选择"污染记忆
- 设备锁定三态读取：`Ipc.lookupPrefString` 区分 Value / NotFound / Unavailable；
  `lockedState` 三态化，读取失败时不重判、沿用 `appliedLock`
- `setSpatial` 返回 Boolean（本次是否真的从相反状态切换），供杜比重试判断

## v0.30.0（versionCode 34）

**整体迁移到 Jetpack Compose + Material3**（业务链路零改动）：

- 构建系统：手工脚本 → Gradle 8.14.3 + AGP 8.8.2 + Kotlin 2.5.0 + Compose 编译器插件
- UI 层全部重写：`ui/compose/{AppRoot,AppState,HomeScreen,SettingsScreen,AboutScreen}.kt`
- 删除旧 UI：9 个 Kotlin 类（`pages/*`、`UiHost`、`Haptics`、`SquircleDrawable`、
  `GlassSurfaceLayout`、`GlassCapability`、`LightGlowOverlay`）与 8 个 XML 布局
- 组件映射：顶栏→`TopAppBar`、导航→`NavigationBar`/`NavigationRail`、卡片→`Card`、
  开关→`Switch`、档位→`Button`；移除自绘光效（用 Material3 ripple）
- 配色保留：浅色 `#0077CC / #F7F7F7`、深色 `#0097FF / #0E0E10`，跟随系统深浅色
- 保留不动：`core/*`、`hook/*`、`Config`、`ModuleEntry`、`LogRepo`、IPC、
  设备锁定键、`cmd_effect` 命令槽、2 秒轮询与乐观高亮
- 新增 `gradlew`（腾讯镜像分发地址），新增 `local.properties` 指向本机 SDK
- 为什么不是 miuix：所有 miuix 版本都要求 `minCompileSdk=37`，当前 SDK 只到 35，
  改用 Material3 实现同等视觉；详见 [docs/09](docs/09-整体迁移Compose.md)
- 已知问题：APK 从 985 KB 增至约 7.8 MB（Compose 运行时 + Material3）；
  **尚未真机验证**

## v0.22.0（versionCode 33）

在 v0.21.0「按设备锁定档位」的基础上补齐稳定性，解决锁定档位偶发不生效：

- **失败不再污染去重状态**：`lastClass` 改为 `appliedDevice`，只在 apply 成功后推进。
  旧实现失败后同一设备的后续事件会被永久拦掉，锁定档位再也不生效
- **目标进队列 + 退避重试**：入口为空时不再丢弃目标，按 2s/5s/15s/30s 重试；
  4 次仍失败转「等待入口」，2 秒轮询在入口恢复后补执行
- **锁定配置变更即时生效**：新增 `appliedLock` 比较，设备没变但用户在设置页改了锁定值时立即执行，
  且不受最小切换间隔限制
- **Fragment 失效可恢复**：捕获 `not attached to a context` 后清理 `pref`/`listener`；
  新增 `onDetachedFromHierarchy` 提前清理
- **设备事件三道闸**：1200ms 防抖 → 700ms 二次采样确认 → 同设备 3000ms 最小间隔
- **蓝牙期间不写档位记忆**：避免目标应用自动切到 misound 后污染断开蓝牙的恢复目标
- **修复沉浸声 `NoSuchMethodError`**：`setChecked` 是 void，不再用返回值判断成败
- 设备上报加 10 秒节流，避免每个事件都走一次 IPC
- 静态校验脚本修正：`build/` 与 `out/` 是标准输出目录，不再误报为仓库污染

## v0.21.0（versionCode 32）

- 按设备锁定档位：设置页新增「设备档位锁定」，可为扬声器与每台蓝牙/有线设备固定档位；
  连上即硬锁该档位（优先于旧的「蓝牙自动切原声」开关），手动切换仅本次有效；设备标识优先 MAC

## v0.20.0（versionCode 31）

- 导航栏重做：图标改为实心 + 镂空风格（主页房子 / 设置螺帽 / 关于 i），文字改手写体（霞鹜文楷子集，SIL OFL 1.1，许可证随包），图标放大 26dp、文字 13sp、间距收紧 1dp
- 关于页新增「项目仓库」入口，一键在浏览器打开 GitHub 仓库（无浏览器时回退复制地址）
- 品牌更名：应用名、LSPosed 模块名与日志标签统一为 **MiSound Auto** / `MiSoundAuto`；产物名改为 `MiSound-Auto-<version>.apk`（包名 `com.hyperfix.misoundx` 不变，避免 LSPosed 视为新模块导致配置丢失）
- 应用图标替换为提供的「MiSound Auto」图片：裁剪水印、去白底，作为自适应图标前景；背景改为白色贴合原图；主题图标（monochrome）保留原矢量轮廓
- 同步版本号到 Config / Gradle / 构建脚本 / README

## v0.19.0（versionCode 30）

- 关于页新增「抓取日志」入口：一键把运行日志复制到剪贴板，便于反馈问题；风格复用现有行式卡片与 Action 按钮
- 统一导航栏图标与文字：图标尺寸由 `nav_icon_size` 统一控制（手机底部导航与大屏 rail 一致），文字统一 `nav_text_size` 12sp，整体居中
- 代码自检：核对调用顺序、接口契约、资源引用与双布局 ID 一致性，修复文字大小 px↔sp 重复换算的精度隐患
- 同步版本号到 Config / Gradle / 构建脚本 / README

## v0.18.0（versionCode 29）

- **移除「日志」页签与整个日志显示页面**：底部导航/大屏 rail 由四页改为三页（主页 / 设置 / 关于）
- **移除设置页「详细日志」开关及 Hook 侧回显行**：不再提供该开关，避免开关状态与日志表现持续纠缠
- 删除 `LogPage.kt`、`page_log.xml`（手机 + 大屏）及相关字符串与状态类；清理宿主中的日志渲染/复制/清空逻辑
- 底层日志仓库保留：心跳、档位、沉浸声上报、「最近切换」仍依赖它，业务逻辑不变
- 同步版本号到 Config / Gradle / 构建脚本 / README

## v0.17.3（versionCode 28）

- 修复「关闭详细日志后日志页仍能看到 D 行」的残留问题：v0.17.2 只堵了新 D 行的写入，
  但 `LogRepo.attach()` 启动时会从 `hook.log` 恢复关闭之前写的历史 D 行，
  日志页一直显示，看起来就像开关没生效
- 新增 `LogRepo.append()` 终极闸门：详细日志关闭时任何来源的 D 行都不入库
- 日志页渲染时按开关过滤 D 行：关闭后历史 D 行也隐藏，重新打开后历史内容仍在（不删除）
- 同步版本号到 Config / Gradle / 构建脚本 / README

## v0.17.2（versionCode 27）

- **找到真机上关日志后仍冒 D 行的真正漏网之鱼**：那行 `D/UI 按钮恢复（700ms）«module»`
  来自模块 UI 自身（`MainActivity.flashLoading()` 直写 `LogRepo.append(..., "D", ...)`），
  并不经过 Hook 侧的 `HookLog.d()` / `LiveConfig.detailAllowed()` 闸门
- 模块侧 D 行统一改走 `LogRepo.d(context, tag, msg)`，开关关闭时直接丢弃；
  `LogProvider.append` 再兜底拦截所有来源的 D 行，I/W/E 必要日志不受影响
- 持久化 Hook 侧详细日志实际值，模块进程重建后设置页不再误显示「Hook 侧：未连接」
- 同步版本号到 Config / Gradle / 构建脚本 / README

## v0.17.1（versionCode 26）

- 修复「详细日志」已关闭但 D 级日志仍持续输出：配置读取失败时改为 fail-closed（按关闭处理），
  运行时缓存初值改为 false，避免沿用旧值；I/W/E 必要日志不受影响
- 配置不可读时输出一条 I 级可见日志，便于确认"已按关闭处理"
- 同步版本号到 Config / Gradle / 构建脚本 / README

## v0.17.0（versionCode 25）

- 参考 HyperExtreme 的设计理念做针对性架构重构；**不复制代码、不迁移 Compose**
- `MainActivity` 750 → 603 行，拆出 `HomePage` / `SettingsPage` / `LogPage` / `AboutPage` 四个 Binder
- 新增 `UiState.kt`（状态对象化）、`UiMetrics.kt`（度量单一来源）、`Haptics.kt`（触感单一入口）
- 新增 `hook/ConfigFlag.kt`，统一跨进程配置读取
- 12 项数据契约全部保留，行为等价

## v0.16.2

- 彻底修复「详细日志」开关：`XSharedPreferences` 读取前强制 `reload()`，新增 `contains()` 区分键缺失与 `false`
- `HookLog.always()` 输出开关变化的 I 级可见日志；LiveConfig TTL 降至 500ms，读失败不推进时间戳
- 移除全部自定义壁纸相关功能、入口、状态与依赖
- 移除「跟随系统取色（Monet）」「关于本模块」「柔光玻璃」描述

## v0.16.1

- 再次排查详细日志开关：IPC 返回值改为可空 `Boolean?`，移除自定义 Switch 样式
- 自定义壁纸新增 SAF 上传图片（`ACTION_OPEN_DOCUMENT` + 持久化 URI 授权 + 大图下采样）
- 后续按需求整体移除壁纸功能（见 v0.16.2）

## v0.16.0

- 档位按钮改为状态型选择按钮，仅当前档位高亮，随 Hook 上报实时同步
- 设置页新增「Hook 侧实际值」回显，解决开关状态不可见问题
- 删除设置菜单中的「关于本模块」

## v0.15.x

- 修复真机截图中的三处异常：卡片被画成椭圆（超椭圆方程误用）、中文显示手写体（未指定具体字体族）、设置页长卡片与底部导航重叠
- `SquircleDrawable` 改为「圆角矩形 + 四角超椭圆弧」，面积误差 <0.2%
- 主题显式指定 `MiSans` 字体族

## v0.14.0

- 从零重建界面 UI，对齐澎湃 OS 4 设计语言
- 统一设计 token：4dp 栅格、间距、圆角、字阶、色彩、图标与交互反馈
- 大屏采用 Navigation rail，手机采用底部悬浮胶囊导航

## v0.13.0 及更早

- P0：注入目标进程、心跳、探针、候选键快照、写入观察器
- P1/P2：档位切换引擎、沉浸声联动、蓝牙联动、跨进程日志通道
- 界面历经 Miuix / HyperExtreme 玻璃拟态对齐、RenderNode 模糊、顶栏渐进模糊等阶段
