# 商业广告 SDK 接入指南（上架变现前阅读）

本工程默认使用 `NoOpAdProvider`，**不打包任何第三方商业广告 SDK**，因此当前 APK 没有任何广告请求、也不收集任何广告标识。这是一项刻意的合规设计：没有你的开发者账号与正式广告位 ID，预置广告 SDK 只会带来审核风险和启动报错。

当你申请好广告平台账号与广告位 ID 后，按本文接入即可开启真实广告收入。

---

## 1. 广告架构入口

代码位于 `app/src/main/java/com/soundtrace/app/ads/Ads.kt`：

- `AdProvider` 接口：
  - `initialize(context, consentGranted, nonPersonalized)`
  - `isInitialized: Boolean`
  - `@Composable fun BannerContent(modifier: Modifier, slot: AdSlot)`
  - `showRewardedForBannerFree24h(activity, onRewardGranted, onUnavailable)`
- `AdManager`：
  - 负责**隐私同意门控**：只有 `BuildConfig.ENABLE_ADS == true`、用户状态为 `AGREED`、政策版本号 ≥ `policyVersion` 时才允许初始化外部 Provider；
  - 负责 **24 小时免横幅** 本地计时（`settingsStore.bannerFreeUntil`）；
  - `AdSlotComposable(slot, modifier)` 只在满足展示条件时渲染广告内容。
- `SoundTraceApp` 启动时只调用 `adManager.onPrivacyStateChanged()`，该方法对 `NoOpAdProvider` 直接返回，**绝不在 `Application.onCreate` 中无条件初始化广告 SDK**。
- `MainActivity` 的 `PrivacyGateDialog` 在用户点击「同意并继续」后，也会调用 `container.adManager.onPrivacyStateChanged()`。因此如果你接入了外部 Provider，用户在首次弹窗点「同意」后广告才会初始化；点「暂不同意」则永远走离线纯净模式。

## 2. 国内候选平台与海外平台

| 地区 | 推荐平台 | 说明 |
|---|---|---|
| 中国大陆 | 穿山甲（字节跳动 GroMore 聚合亦可）、优量汇（腾讯广告）、快手联盟、百度联盟、华为鲸鸿动能（面向华为设备） | 国内包需要企业/个体户或符合平台要求的开发者主体实名与结算账户；以各平台当前准入政策为准 |
| 海外 / Google Play | AdMob（Google Mobile Ads SDK） | 欧盟地区需接入 Google UMP 或合规 CMP 同意管理；非个性化广告设置 `npa=1` |

建议用**单 SDK 接入**而非一开始就堆 4 个广告 SDK：包体小、隐私清单短、工信部抽检违规风险低。

## 3. 接入步骤（以标准 Banner + 激励视频为例）

### 步骤 1：添加官方依赖与 Keep 规则

只在 `store` flavor 需要的依赖，可使用 flavor 专属配置（避免污染 `pure` 包）：

```kotlin
dependencies {
    "storeImplementation"("com.pangle.cn:ads-sdk-pro:<版本号>") // 示例，版本号以官方文档为准
    // 或优量汇 / AdMob: implementation("com.google.android.gms:play-services-ads:<版本>")
}
```

在 `app/proguard-rules.pro` 中按广告官方文档补充 `-keep` 规则。

### 步骤 2：编写你的 `ExternalAdProvider`

新建 `ads/ExternalAdProvider.kt` 实现 `AdProvider`：
- `initialize()` 内部调用厂商 SDK 初始化接口，传入 `nonPersonalized`（非个性化配置项）并关闭：
  - 摇一摇/扭一扭/前倾交互（如果平台后台也提供开关，务必在广告位后台同时关闭）；
  - 自启动、拉活、静默下载安装包；
  - 个性化推荐（默认）。
- `BannerContent` 中用 `AndroidView` 包装厂商 Banner 视图；外层用 Column 加一行明显的「广告」小字标签与 ≥48dp 的关闭按钮（若平台模板自带合规「广告」标识与关闭键，也需确保不被圆角裁切）。
- `showRewardedForBannerFree24h` 映射厂商激励视频回调：只有收到平台明确的「奖励已发放 / onReward」回调才调用 `onRewardGranted`；用户中途关闭调用 `onUnavailable`（不要伪造观看完成）。

### 步骤 3：替换 `AdManager` 默认 Provider

在 `AppContainer`（`SoundTraceApp.kt`）中：

```kotlin
val adManager = AdManager(context, settingsStore, provider = ExternalAdProvider())
```

**并把 `AdManager.onPrivacyStateChanged()` 中对 `provider.id == "noop"` 的特殊跳过逻辑保留**，确保 `NoOp` 不做事，而你的 `ExternalAdProvider`（`id` 非 `"noop"`）走正常初始化门控。

### 步骤 4：隐私政策 & 第三方 SDK 清单同步更新（商店必查）

修改 `app/src/main/assets/legal/` 下文本与 `docs/` 下对应文档：
1. `sdk_list.txt`：补充 SDK 全称、运营公司名称、版本号、收集字段（如设备型号、操作系统版本、OAID 等以官方公示为准）、调用的权限、隐私政策链接、集成目的。
2. `privacy_policy.txt`：在第五章写明实际接入的广告平台名称与用途，并明确「可在设置中撤回同意，撤回后广告停止加载」。
3. 同步修改 `Ads.kt` 中 `AdManager.policyVersion`（例如从 `1` 改为 `2`）——这样已安装老版本的用户下次启动会**重新弹窗征询授权**，未重新同意前不会初始化广告 SDK。这是符合工信部监管要求的关键机制，代码已经内置！

### 步骤 5：权限收紧与 Manifest 合并审计

接入后构建合并后的 Manifest（`app/build/intermediates/merged_manifests/storeRelease/.../AndroidManifest.xml`），确认：
- 广告 SDK 带入的 `REQUEST_INSTALL_PACKAGES`、`READ_PHONE_STATE`、`ACCESS_FINE_LOCATION`、`QUERY_ALL_PACKAGES` 等非必要权限，在 `app/src/main/AndroidManifest.xml` 中用 `tools:node="remove"` 移除（以不影响广告合规展示为前提，具体参考广告平台官方权限裁剪文档）。
- 默认不启用 `com.google.android.gms.permission.AD_ID`（当前 `src/store/AndroidManifest.xml` 已用 `tools:node="remove"` 主动移除；如果以后开启个性化广告或 AdMob 要求，需移除该 remove 节点并在商店表单如实申报）。
- `pure` flavor（`app/src/pure/AndroidManifest.xml`）已强制移除 `INTERNET`，且 `pure` 构建 `ENABLE_ADS=false`，继续保持零广告联网。

## 4. 当前广告位放置与频控红线（已落地在 UI 与 AdManager）

| 位置 | 代码挂点 | 约束 |
|---|---|---|
| 历史记录列表最底部 | `HistoryScreen` 中的 `AdSlotComposable(AdSlot.HISTORY_BOTTOM)` | 独立于记录列表、间距充足；录音页、详情正文、字幕区**永远没有广告** |
| 数据中心底部 | `DataScreen` 中的 `AdSlotComposable(AdSlot.DATA_BOTTOM)` | 用户主动浏览数据页时展示 |
| 推荐页底部 | `InviteScreen` 中的 `AdSlotComposable(AdSlot.INVITE_BOTTOM)` | 推荐页底部独立位置 |
| 24 小时免横幅 | 设置页「领取 24 小时免横幅体验」按钮 | 调用激励视频（或平台未配置时诚实提示并直接赠送纯净体验，绝不伪造广告播放） |

## 5. 联调测试建议

- 优先使用各广告联盟官方提供的**测试 AppID / 测试广告位 ID**联调，不要用自己的正式广告位频繁点测试（会被平台判无效流量/作弊封号）。
- 测「首次启动未同意前抓包」：用 Android Studio Profiler 或 Charles（仅自己测试设备）验证用户点击「同意」之前没有任何广告域名请求、没有读取 OAID/Android_ID。
- 用不同品牌真机测试广告关闭按钮是否被手势条遮挡、返回键是否误触跳转、横竖屏旋转后 Banner 宽高是否自适应。
