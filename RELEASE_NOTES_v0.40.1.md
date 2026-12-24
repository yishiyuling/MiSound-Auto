# MiSound Auto v0.40.1 变更说明

- 版本：`0.40.1`（versionCode `48`）
- 发布类型：Bug 修复 / 沉浸声联动
- 基线版本：`0.40.0`（versionCode `47`）
- 适用目标：`com.miui.misound`（HyperOS 4，LSPosed 模块）
- 完整技术文档：[docs/16-蓝牙回扬声器沉浸声联动修复.md](docs/16-蓝牙回扬声器沉浸声联动修复.md)
- 历史记录：[CHANGELOG.md](CHANGELOG.md)

---

## 一、本次解决什么问题

蓝牙连接时模块按规则切到原声并关闭沉浸声；断开蓝牙回到扬声器后目标档位恢复为杜比，
杜比已生效，但**沉浸声没有随之打开**。

根因有三点：

1. v0.40.0 的 B 内部通道只切主音效，未接管框架 `spatial` 效果；`presenter.setEffectDeactivate()`
   还可能把 spatial 一并关闭，之后没有恢复路径；
2. B 成功后依赖 Preference 入口开沉浸声，而设置页从未打开 / 关闭销毁后 `spatialPref` 为空或被清空，
   `setSpatial(true)` 直接失败；
3. B 路径先切杜比再尝试开沉浸声，与原 Preference 路径「先开沉浸声再切杜比」顺序不一致。

---

## 二、核心变更

### 1. P0-1：`InternalEffectChannel` 补齐沉浸声能力

- 新增 `EFFECT_SPATIAL = "spatial"`；
- 新增 `readSpatialActive(context)`：读取 `isEffectActive("spatial")`；
- 新增 `applySpatialAndVerify(context, on)`：检查 `isEffectSupported / isEffectAvailable` 后调用
  `setEffectActive("spatial", on)`，400ms 内轮询 `isEffectActive("spatial")` 回读；
  成功 `Ok`、不一致/异常 `Mismatch`、明确不支持 `Unavailable`，不把"没抛异常"当成功。

### 2. P0-2：B 主路径正确联动沉浸声

B 主音效 `applyAndVerify` 回读成功后，在**同一工作线程**执行 `bHandleSpatial`：

| 场景 | 行为 |
|---|---|
| 切杜比，且「杜比时自动开沉浸声」开启 | spatial 关/未知时 `applySpatialAndVerify(true)`；已开则只同步上报，不改写 `spatial_forced` |
| 切非杜比，且「切走还原沉浸声」开启且 `spatial_forced=true` | `applySpatialAndVerify(false)` 并清除 `spatial_forced` |
| 联动 / 还原开关关闭 | 跳过，不触碰 spatial |
| B 沉浸声失败 | 仅用 Preference 入口再试一次（不重复回调 B），主档位仍成功并上报 |

成功写入 `KEY_SPATIAL_FORCED`、`reportIpcSpatial`、同步偏好存储，日志
`Cal 沉浸声 → on（reason, channel=internal）`。

### 3. P0-3：`setSpatial` 入口降级

入口优先级改为「Preference 回调 → B 内部通道（回读确认）」：

- 设置页从未打开、已销毁，或手动点主页「沉浸声 开/关」，均可经 B 生效；
- B 可用且 `spatialPref` 已标记待验证时，直接以 B 回读为准，避免旧控件值误判「已是开启」。

### 4. P1：入口延迟清理、偏好同步与 forced 语义

- `spatialPref` 延迟清理：`onSpatialDetached` 不再立即清空，新增 `spatialPrefStale`；
  先尝试，捕获 `not attached` / `has been destroyed` 才清理并转 B（兼容非 FW 机型）；
- 偏好同步：B 开/关 spatial 成功后同步目标应用 `spatial_audio_switch` 并发送刷新广播，
  避免下次打开设置页读到旧值把沉浸声改回去；
- `forced` 语义：仅在模块把沉浸声从关→开时写 `spatial_forced=true`，用户自己保持开启时切走不误关；
- B 不可用 / 失败时完整保留原 Preference 与 A 直写降级路径。

---

## 三、涉及文件

| 文件 | 类型 | 说明 |
|---|---|---|
| `app/src/main/java/com/hyperfix/misoundx/hook/InternalEffectChannel.kt` | 修改 | `SpatialResult`、`EFFECT_SPATIAL`、`readSpatialActive`、`applySpatialAndVerify` |
| `app/src/main/java/com/hyperfix/misoundx/hook/EffectSwitchEngine.kt` | 修改 | `spatialPrefStale`、`SpatialOutcome`/`PrefSpatialResult`、`bHandleSpatial`、`applySpatialInternal`、`syncStoredSpatial`、`trySetSpatialByPref`、`handleSpatial(allowInternal)`、新 `setSpatial` |
| `app/src/main/java/com/hyperfix/misoundx/Config.kt` | 修改 | 版本 `0.40.1` |
| `app/build.gradle.kts` | 修改 | versionCode `48` / versionName `0.40.1` |
| `tests/verify_repo.py` | 修改 | 新增 P11-1…P11-5 不变量（共 51 项） |
| `tests/verify_apk.py` | 修改 | 新增 4 个关键符号校验（共 32 项） |
| `docs/16-蓝牙回扬声器沉浸声联动修复.md` | 新增 | 根因、修复链路、验证点 |
| `CHANGELOG.md` / `README.md` | 修改 | v0.40.1 记录与版本同步 |
| `RELEASE_NOTES_v0.40.1.md` | 新增 | 本变更说明 |

未改动：界面布局与文案、IPC 协议、设备锁定逻辑、权限与 `AndroidManifest.xml`。

---

## 四、验证结果

| 校验 | 结果 |
|---|---|
| `python tests/verify_repo.py` | 10/10 通过；P0–P11 不变量 51 项全在 |
| `python tests/verify_apk.py` | 9/9 通过；0.40.1(48)、minSdk 26 / targetSdk 34、非 debuggable、无危险权限、签名有效；32 个关键符号在 dex 中 |
| Release 构建 | `gradle :app:assembleRelease --offline` 成功 |
| 安装包 | `MiSound-Auto-0.40.1.apk`，8,178,726 字节，sha256 `a749b8e7e1dc81e6f4d09de26dbaec1d52e7c1185cf9cd7d544b358d51de1224` |

---

## 五、升级与验证建议

1. 覆盖安装后重启目标应用（或重启手机）使 LSPosed 重新注入；
2. 蓝牙连接（自动原声、沉浸声关闭）→ 断开回扬声器且目标为杜比：
   日志应同时出现 `dolby（engine:…, channel=internal）` 与
   `沉浸声 → true（…, channel=internal）`，实际沉浸声开启；
3. **全程不打开「音质音效」页**重复步骤 2，仍能开启沉浸声；
4. 打开设置页后退出销毁，再重复步骤 2，仍生效；
5. 未捕获 `spatialPref` 时手动点「沉浸声 开/关」仍生效；
6. 关闭「杜比时自动开沉浸声」切杜比不应自动开；关闭「切走还原沉浸声」切走不应关闭；
   用户手动保持的沉浸声切走不被误关；
7. 无 `AudioEffectCenter` 的机型：日志显示 B 不可用，走 `spatialPrefStale` 延迟清理与原偏好路径，不崩溃。

---

## 六、已知限制

- B 的 spatial 控制依赖框架 `AudioEffectCenter` 对 `spatial` 效果的支持；明确不支持时自动回落 Preference 入口；
- 若目标应用进程被系统杀死，任何进程内方案都会随 Hook 消失；建议将 `com.miui.misound` 设为电池无限制并允许自启动；
- 本次未做真机逐项点检，以上为构建产物与静态链路校验结论。
