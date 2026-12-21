# MiSound Auto v0.40.0 变更说明

- 版本：`0.40.0`（versionCode `47`）
- 发布类型：功能增强 / 后台稳定性治理
- 基线版本：`0.38.1`（versionCode `45`）
- 适用目标：`com.miui.misound`（HyperOS 4，LSPosed 模块）
- 完整技术文档：[docs/15-内部切档通道B方案.md](docs/15-内部切档通道B方案.md)
- 历史记录：[CHANGELOG.md](CHANGELOG.md)

---

## 一、本次解决什么问题

目标应用「音质音效」在后台时，设置页的 `Preference` 与 `PreferenceChangeListener` 会被销毁，
模块原本依赖的切档入口随页面失活：即使进程还在、设备事件也正常，也无法再通过回调切档，
只能等用户手动打开一次设置页。

v0.40.0 将切档主通道切换到应用常驻的框架音效 API，不再依赖设置页 Widget；
原「直写偏好 + 刷新广播」方案完整保留，作为默认降级路径。

---

## 二、核心变更

### 1. 新增内部切档通道（B 方案，主路径）

新增 `hook/InternalEffectChannel.kt`，在目标应用进程内通过反射调用：

| 能力 | 调用 |
|---|---|
| 获取单例 | `android.media.audiofx.AudioEffectCenter.getInstance(Context)` |
| 切换音效 | `setEffectActive(String, boolean)`（`dolby` / `misound`） |
| 关闭主音效 | `mPresenter.setEffectDeactivate()`，不可用时逐个 `setEffectActive(name, false)` |
| 回读状态 | `isEffectActive("dolby")` / `isEffectActive("misound")` → 归并为 `dolby / misound / none` |

- 调用后在 400ms 内轮询回读，**回读一致才判定成功**（`Result.Ok`）；
- 调用异常、回读不一致返回 `Result.Mismatch`，类或方法缺失返回 `Result.Unavailable`，均自动降级；
- 所有反射 / binder 调用在独立单线程执行器 `MiSoundAuto-Internal` 中执行，不阻塞主线程；
- 能力探测写入日志（`B/内部切档通道就绪` 或 `B/内部切档通道不可用（原因）`）；不可用后冷却 60 秒再探测。

### 2. A 方案保留为默认降级路径

`EffectSwitchEngine.apply()` 改为：

```
B 内部通道
  ├─ Ok        → 推进 applied、上报真实档位、处理沉浸声联动
  ├─ Mismatch  → 记录失败原因 → executeFallback
  └─ Unavailable → executeFallback
                    ├─ 有 pref/listener → 原 Preference 回调路径（保持 v0.38.1 行为）
                    └─ 无入口 → fallbackWrite 直写 effect_selection + 刷新广播 + 入队重试
```

- `fallbackWrite(context, actual, reason)` 的调用、开关 `auto_wake_entry`（默认开）与 30 秒节流保持不变；
- 原 `execute`、`verifyApplied`、`onApplyRejected`、`onApplyFailure` 等链路未改动。

### 3. B 成功后的状态一致性处理

- **同步目标偏好存储**：写入目标应用的 `effect_selection` 并发送刷新广播，避免下次打开设置页读到旧值把档位改回去；
- **定位增强**：偏好文件解析顺序为「已捕获的 PreferenceManager 名 → 默认候选 → 扫描 `shared_prefs/*.xml` 中包含该键的文件 → 默认 `<package>_preferences`」；
- **二次回读**：B 成功后 300ms 再读取一次框架状态，若被外部改走，上报真实值、清除 `applied` 并重新排队；
- **入口就绪判定**：B 可用时直接 `reportReady(true)`，主页不再提示「入口未就绪」；
- `maybeSilentRecover` 在 B 可用时跳过 A 直写，避免与内部通道重复操作；B 真正失败时仍会落到 A。

---

## 三、涉及文件

| 文件 | 类型 | 说明 |
|---|---|---|
| `app/src/main/java/com/hyperfix/misoundx/hook/InternalEffectChannel.kt` | 新增 | B 内部切档通道与回读确认 |
| `app/src/main/java/com/hyperfix/misoundx/hook/EffectSwitchEngine.kt` | 修改 | B 优先调度、降级链、偏好同步、二次回读、就绪判定 |
| `app/src/main/java/com/hyperfix/misoundx/Config.kt` | 修改 | 版本 `0.40.0` |
| `app/build.gradle.kts` | 修改 | versionCode `47` / versionName `0.40.0` |
| `tests/verify_repo.py` | 修改 | 新增 P10-1…P10-5 不变量（共 46 项） |
| `tests/verify_apk.py` | 修改 | 新增 4 个关键符号校验（共 28 项） |
| `docs/15-内部切档通道B方案.md` | 新增 | 原理、执行链路、日志与验证点 |
| `CHANGELOG.md` / `README.md` | 修改 | v0.40.0 记录与版本同步 |
| `RELEASE_NOTES_v0.40.0.md` | 新增 | 本变更说明 |

未改动：界面布局与文案、IPC 协议、设备锁定逻辑、权限与 `AndroidManifest.xml`。

---

## 四、验证结果

| 校验 | 结果 |
|---|---|
| `python tests/verify_repo.py` | 10/10 通过；P0–P10 不变量 46 项全在 |
| `python tests/verify_apk.py` | 9/9 通过；0.40.0(47)、minSdk 26 / targetSdk 34、非 debuggable、无危险权限、签名有效；28 个关键符号在 dex 中 |
| Release 构建 | `gradle :app:assembleRelease --offline` 成功 |
| 安装包 | `MiSound-Auto-0.40.0.apk`，8,178,726 字节，sha256 `d79bfa0f6dd8ecc17b4d52a0e28d985f232fc56702c92078d29da9009ab71cae` |

---

## 五、升级与验证建议

1. 覆盖安装后重启目标应用（或重启手机）使 LSPosed 重新注入；
2. 查看日志是否出现 `B/内部切档通道就绪`（含 supported / available / active 探测结果）；
3. **不打开**「音质音效」页，直接连接/断开蓝牙或在主页点档位按钮，日志应出现 `channel=internal` 且实际听感生效；
4. 打开「音质音效」页后退出使其销毁，再触发锁定/自动切换，仍应走 `channel=internal`；
5. 打开设置页核对档位显示与实际一致（验证偏好同步）；
6. 若机型无 `AudioEffectCenter`，日志会显示不可用并自动回落原路径，不应崩溃。

---

## 六、已知限制

- B 通道依赖框架隐藏类 `android.media.audiofx.AudioEffectCenter`（FW 音效模式）；非 FW 模式或类被改名时自动降级，此时仍依赖设置页入口或 A 直写偏好；
- 尚未在不同 HyperOS 版本的机型上实机验证 `mPresenter` 字段与 `setEffectDeactivate` 方法；presenter 不可用时已提供备用关闭方式，再失败则回读判定并降级；
- 目标应用进程被系统杀死后，任何进程内方案都会随 Hook 消失；建议将 `com.miui.misound` 设为电池无限制并允许自启动；
- 本次未做真机逐项点检，以上为构建产物与静态链路校验结论。
