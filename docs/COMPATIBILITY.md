# 机型、系统与外设兼容性设计说明

## 1. 支持基线

- **系统**：Android 8.0（API 26）～ Android 15（API 35，目标平台），并适配 Android 16 的 16KB 页大小 ELF 布局要求。
- **CPU 架构**：`arm64-v8a`（骁龙 600 系以上、天玑全系、麒麟 64 位、Exynos 64 位主流机型均为此架构）。
- **鸿蒙边界**：支持基于 AOSP 的 HarmonyOS 4.x 及更早版本（如 Mate 40/P40/Mate 50 等未升级 NEXT 的机型）；**纯血鸿蒙 HarmonyOS NEXT 不再兼容 Android APK**，需要 ArkTS 原生重写，商店文案切勿宣称支持纯血鸿蒙。
- **页大小对齐**：`CMakeLists.txt` 使用 `-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384`，已用 `llvm-readelf -l` 实测确认 `.so` `LOAD` 段 `Align = 0x4000`（16384 字节）。

## 2. 各品牌 ROM 的后台录音策略

本应用有「我的 → 机型保活与兼容性助手」页，会自动识别小米/红米、华为/荣耀、OPPO/一加/realme、vivo/iQOO、三星、魅族等品牌，展示对应操作步骤并一键跳系统设置。

工程层做了以下处理：
1. 前台服务严格声明 `microphone` 类型（Android 14+ `FOREGROUND_SERVICE_MICROPHONE`），`startForegroundService` 由前台 Activity 用户手势触发，5 秒内完成 `startForeground`。
2. 常驻通知可见且默认只显示已录时长（不显示识别文本），提供「暂停/继续」「停止并保存」两个操作按钮；支持用户未授予 Android 13 `POST_NOTIFICATIONS` 权限时依然录音（`START_NOT_STICKY` 防止进程死后被系统自动拉起偷录）。
3. `PARTIAL_WAKE_LOCK` 仅在录音非暂停状态持有，最长超时 4 小时兜底，暂停/停止立即释放。
4. 来电/其他音频应用抢占焦点：通过 `AudioFocusRequest` 收到 `AUDIOFOCUS_LOSS` 或 `LOSS_TRANSIENT` 时自动暂停采集并释放 AudioRecord（不会录到通话私密声音），回前台后由用户手动继续。**不需要读取 `READ_PHONE_STATE` 电话权限**。

## 3. 屏幕、折叠屏、小窗与大字体

- 实测设备为 **Samsung Galaxy Z Flip5（SM-F731B，骁龙 8 Gen 2）**：
  - 在物理全尺寸 `1080×2640 @480dpi`（360×880dp）验证通过；
  - 在用户常用覆盖尺寸 `1080×1920 @480dpi`（360×640dp 紧凑高度）验证通过：首屏标题、场景、录音主卡、底部 5 Tab 正常排布，次要卡片自然纵向滚动；
  - 在横屏小高度（逻辑高度 360dp）验证隐私页底部按钮固定可达、实时录音按钮吸底固定。
- 宽度 ≥600dp 自动切换左侧 `NavigationRail` 适配平板横屏与大折叠内屏。
- 布局使用 `WindowInsets` 处理状态栏、刘海挖孔、手势条与 IME 键盘顶起；长文本使用 `LazyColumn` 虚拟列表，避免上万字长文一次性渲染卡顿。

## 4. 芯片大小核与内存策略

- TinyASR C 头文件建议绑定大核簇。JNI 桥读取 `/sys/devices/system/cpu/cpuX/cpu_capacity`（≥90% 最大 capacity 视为大核），若国产内核 SELinux 禁止读取则回退 `cpuinfo_max_freq`，再失败则仅限制线程数不绑核，**任何一步失败都不会崩溃**。
- 默认 `threads = 2`（官方实测 2 个大核最有性价比，更多线程收益递减且发热），用户可在设置切换 1/2/4 线程。
- **只常驻一个识别模型**（中文模型或用户导入的扩展语言包）；切换语言时先释放旧模型再加载新模型。当系统回调 `onTrimMemory` 内存压力（UI 不可见低内存级别）时释放临时分享缓存；设置/模型页提供「释放模型内存」手动按钮。

## 5. 麦克风与外设

- 采样参数：16kHz / 单声道 / PCM 16bit；音源优先 `VOICE_RECOGNITION`（开启设备级语音降噪/AGC 优化），初始化失败自动回退 `MIC`。
- 暂停即释放 AudioRecord、继续时重新创建 AudioRecord：这样有线耳机插拔、USB 麦切换后恢复录音会自动路由到当前最新输入设备，同时保证暂停时段不计入音频时间轴，词级时间戳与播放位置严格对齐。
- 默认不强制开启蓝牙 SCO 通话链路（避免音质下降与额外 `MODIFY_AUDIO_SETTINGS` 权限），界面明确提示「机身内置麦克风/系统默认输入」。
- 详情页回听统一播放转码/录制后的 16kHz mono WAV，绕开不同品牌播放器对冷门 MP3/AAC 码率解码差异。

## 6. 上架前建议补充的真机矩阵

本次已在你连接的 Z Flip5 上实测通过；上架前建议再覆盖以下代表机型（可用云真机平台）：
- 小米/红米 HyperOS 1 台（重点看神隐模式与电池无限制提示跳转）
- 华为 HarmonyOS 4.x 无 GMS 1 台（重点看无 GMS 环境下 ZXing/Compose/SQLite 与后台自启动）
- OPPO/一加 ColorOS 1 台、vivo OriginOS 1 台（后台高耗电与自启动引导）
- 4GB RAM 天玑低端机 1 台（开启 `low_cpu` 测试长录音发热与内存）
- Android 15/16 16KB 页大小设备 1 台（ELF 已对齐，实测安装与 native 加载）


## 补充实测设备（2026-12-31 新增）

| 设备 | SoC / ABI | 系统 | 屏幕与方向 | 状态 |
|---|---|---|---|---|
| 小米 10（Mi 10 / umi）`192.168.6.8:5555` | 骁龙 865 (SM8250) / arm64-v8a | MIUI 14 (V816.0.7.0) / Android 13 (API 33) | 物理 1080×2340，440dpi；系统已锁定竖屏，App 内默认开启「锁定竖屏显示」 | 商店版 Release 全流程实测通过（SAF 选择 MP3 → MIUI MediaCodec 解码 → 二遍精修落库详情展示正常，结果与三星一致；`user_rotation=1` 强横屏下 App 仍锁定竖屏） |
| 三星 Galaxy Z Flip5（SM-F731B）`10.1.1.65:5555` | 骁龙 8 Gen 2 (SM8550) / arm64-v8a | Android 15 (API 35) | 已恢复原生 1080×2640、440dpi 取消覆盖（480dpi 原生）；系统锁定竖屏，App 内默认锁定竖屏 | 竖屏显示与强横屏（`user_rotation=1/3`）下锁竖屏均已实测通过 |

### 屏幕方向策略（v1.0.0 起默认）
- 系统层：`MainActivity` 默认请求 `SCREEN_ORIENTATION_PORTRAIT`（首帧前即生效，避免启动瞬间闪横屏）。
- 用户可控：「我的 → 偏好设置 → 外观与显示 → 锁定竖屏显示」默认开启；关闭后切回 `SCREEN_ORIENTATION_UNSPECIFIED` 跟随系统传感器/旋转锁定。
- 锁竖屏时录音前台服务与后台解码不受屏幕旋转影响，Activity 重建保护不影响进行中的前台服务。
