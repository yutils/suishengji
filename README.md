# 随声记 SuiShengJi — 本地离线语音转文字（中文 / English）

> **随声记录，随声成文。** 一款 100% 本地离线、完全免费、无需注册登录、开源可审计的 Android 语音转文字 App。内置 **中文包 + 英文包** 双模型，支持中英识别一键切换、界面中英文切换、流式出字与二遍精修、词级时间戳回听、热词偏置纠错与金句分享海报。
>
> *Open-source, 100% offline Chinese & English speech-to-text for Android powered by TinyASR INT4. Free forever, no login, zero cloud.*

[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-3ddc84.svg)](https://developer.android.com)
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-16KB%20aligned-brightgreen.svg)](#兼容性说明)
[![Engine](https://img.shields.io/badge/Engine-TinyASR%20INT4%20(ABI%20v10)-0f766e.svg)](https://github.com/dkaraush/tinyasr)
[![Models](https://img.shields.io/badge/Bundled%20Models-zh--Hans%20%2F%20zh--Hant%20%2F%20en-orange.svg)](#内置模型与许可证)

![随声记开源主视觉](docs/assets/feature_graphic_1024x500.png)

- **开源地址**：https://github.com/yutils/suishengji
- **项目官网（GitHub Pages）**：https://yutils.github.io/suishengji/ （根目录 `index.html`）
- **English README**：[README.en.md](README.en.md) ｜ **English Privacy Policy**：[PRIVACY_POLICY.en.md](docs/PRIVACY_POLICY.en.md)
- **发布下载（APK）**：https://github.com/yutils/suishengji/releases

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/home_zh.png" width="240" alt="中文首页"><br><sub><b>中文首页 · 一键切换识别语言</b></sub></td>
    <td align="center"><img src="docs/screenshots/detail_en_result.png" width="240" alt="英文识别详情"><br><sub><b>词级波形回听 · 精修稿与分段</b></sub></td>
    <td align="center"><img src="docs/screenshots/home_en.png" width="240" alt="英文首页"><br><sub><b>English 首页 · 双语界面切换</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/share.png" width="240" alt="分享与开源"><br><sub><b>分享与开源 · 无邀请码口令</b></sub></td>
    <td align="center"><img src="docs/screenshots/settings_en.png" width="240" alt="英文设置页"><br><sub><b>偏好设置 · 模型与语言管理</b></sub></td>
    <td align="center"><img src="docs/screenshots/poster_sample.png" width="240" alt="金句海报"><br><sub><b>1080×1440 金句海报本地生成</b></sub></td>
  </tr>
</table>

---

## 一、为什么选随声记？

| 维度 | 随声记 SuiShengJi | 常见云端转写 App / 大模型端侧方案 |
|---|---|---|
| **隐私与离线** | **100% 本地芯片推理**，音频和文本不出手机；`INTERNET` 仅用于 GitHub 检查/下载更新，断网不影响全部核心功能 | 多数需上传音频到云端；或要求账号绑定 |
| **体积** | 内置中/英两个模型 + INT4 推理引擎后，APK 仅约 **83 MB** | Whisper small/medium 单模型动辄 460 MB～1.5 GB |
| **流式 + 精修** | 边说边出字（区分已确认/开放句/预测尾），说完先秒存初稿防丢，再后台做 **二遍全上下文精修** | 流式方案常只能小窗识别后拼句，长句易丢上下文 |
| **专有名词** | 模型原生 `set_context` **分层热词偏置**（title/caption/description）+ 识别后**错词替换表**双层保障 | 普通端侧 ASR 大多不支持解码前偏置 |
| **时间戳与字幕** | **词级时间戳**与录音逐词对齐：点句跳转回听、卡拉 OK 高亮、一键导出 **SRT / WebVTT** | 很多免费工具不输出逐词时间戳或限导出格式 |
| **费用与门槛** | 无账号、无广告墙、无「分享后才能导出」套路；核心功能永久免费不限时长 | 按时长/字数收费或强制登录是常态 |

## 二、围绕 TinyASR 优势打磨的核心功能

1. **内置中/英双模型，支持中英文切换与自动判种**
   - 中文模型原生支持 `zh-Hans`（简体）与 `zh-Hant`（繁体）两种语言标签，各自带中文标点与引号书写规则（不是简单汉字替换）。
   - 内置英文模型 `en-es-it-pt.tzf`（启用 `en` 语言代码；合包本身还含西/意/葡标签，可在模型管理中查看）。
   - **首页极光卡片右上角 `[中文 | EN]` 一键切换识别语言**，下拉小箭头可选繁体中文；实时页与导入页语言同步跟随默认设置，也可在导入页单独指定「自动中英识别」——先用内置 `tinylid`（78 语种、内置 Silero VAD 过滤非语音段）在本机判断语种，再自动调用中文或英文模型。
   - 调度器采用**双模型 LRU 常驻缓存（最多同时保留 2 个 ASR 模型在内存）**：首次加载某语言后，中英来回切换 **0 重载、零等待**；内存不足时仅在无会话期间自动淘汰最久未用的模型。
2. **界面中英文双语切换**
   - 设置路径：**我的 → 偏好设置 → 外观与显示 → 界面语言 / Language**（`跟随系统` / `中文` / `English`）。
   - 切换后按钮、菜单、Tab、弹窗、空状态、导出模板标题与通知文案即时刷新为对应语言（无需重启 App，也不跳页丢栈）；Android 系统桌面图标名在英文系统下显示 `SuiShengJi`。
3. **三态流式字幕 + 二遍全上下文精修 + 初稿/精修 Diff 对照**
   - 实时字幕用不同视觉层级区分已确认词（实色）、开放句 `partial.open`（主题色）与预测尾 `partial.tail`（淡色），并显示 EOU（句尾检测）次数与语速。
   - 停止录音后**先保存流式初稿入库防丢**，再后台执行 `beam=4`（可调 4/2/1）的全上下文二遍识别；详情页支持「分段 / 精修对照（字符级增删高亮，可一键选用初稿或精修稿）/ 全文编辑」三视图。
   - 每 10 秒自动持久化一次实时文本草稿，进程被系统回收也不丢已识别内容；崩溃/中断留下的未封口 WAV 下次启动自动修复 WAV 头。
4. **模型原生热词偏置 + 错词替换表**
   - 严格对齐 TinyASR `set_context(title, description, caption, score)` 的权重分层：**核心人名/品牌（title，内部权重 2.0）**、**主题词/型号（caption，权重 1.3）**、**背景描述（description，权重 1.0）**、`score` 强度滑杆。
   - 内置 4 套场景词库（默认不强制启用，可绑定场景或设全局）+ 自定义词库 CRUD；另配**识别后错词替换表**（至少 2 字防误伤、英文可选大小写敏感、可单独启停）。
5. **词级时间戳回听联动与专业文本工具箱**
   - 自绘矢量波形图（点击/拖动跳转，永不拉伸模糊），点任意句子从该句首词时间码播放，支持 ±15s、倍速、词级卡拉 OK 高亮与跟随滚动。
   - 工具箱（全部进本地撤销栈，不动初稿底稿）：简繁字表转换（OpenCC 字表）、**保守去语气词**（只删独立停顿处的语气词，保护句意）、智能标点去重、中英文/数字间自动加空格、`百分之三十 → 30%`、**一键隐私脱敏**（手机号/身份证/邮箱/银行卡掩码）。
   - **本地洞察**（纯规则统计、无云端大模型，App 内明确标注）：语速曲线、高频关键词 Top 榜点击高亮、重点句候选、待办行动项候选勾选后一键写入结构化 Markdown 纪要；支持手动说话人标签（诚实说明非声纹分离）。
6. **导出与数据管理**
   - 六种格式：**TXT、Markdown、SRT 字幕、WebVTT、JSON、CSV（带 UTF-8 BOM，Excel 直接打开不乱码）**，每种格式既支持通过系统 SAF 保存到任意目录（免存储权限），也支持直接调起系统分享发送。
   - 多选批量导出 ZIP 压缩包；全文搜索 + 场景/收藏/有音频/精修状态筛选 + 排序；30 天回收站可恢复或彻底删音频；桌面小组件、图标长按快捷方式、应用锁（生物识别或锁屏密码）。
7. **开源分享（无口令、无邀请码）**
   - 分享页直接提供 GitHub 开源仓库地址复制/打开、3 套场景推荐文案与 4 主题（暖纸晨光、深海极光、东方朱砂、极夜霓虹）1080×1440 金句海报。
   - 海报二维码离线生成（ZXing），内容直接指向开源主页 `https://github.com/yutils/suishengji`（**不含任何邀请码/ref 参数，海报上也没有好友口令**）。

## 三、真机实测数据

测试素材：标准中文语音 28.82s（127 个去标点有效字符）+ 英文测试语音 MP3；实测环境均锁定竖屏。

| 测试项 | 设备与系统 | 实测结果 |
|---|---|---|
| 中文流式初稿 | 三星 Galaxy Z Flip5（SM-F731B，骁龙 8 Gen 2，Android 15） | 实时 `partial.open` 正常更新；初稿 CER **3.94%**（5 处差异主要为新造词「随声记/精修」同音字，演示热词价值） |
| 中文二遍精修 | 同上 | `tinypar` 段落正常绑定，5 个分段、126 个带时间戳词单元，精修倍速 **21.56× 实时**（耗时 1.34s） |
| MP3 导入转写 | 同上 | 系统 MediaCodec 解码 MP3 + 重采样为 16kHz WAV（28.824s），全上下文识别 **35.11× 实时**，CER **4.72%** |
| MIUI 兼容性 | 小米 10（Mi 10，骁龙 865 SM8250，MIUI 14 V816 / Android 13） | SAF 选择 MP3 → 解码 → 二遍精修 → 详情展示全流程通过；28.8s 音频含模型首载约 **9.4s** 完成；结果与三星一致 |
| tinylid 中文判种 | Z Flip5 | 置信度 **96.3%** |
英语识别与双向自动判种 | Z Flip5（内置英文包 `en`） | 18.7s 英文 MP3 指定英文识别 **44.30× 实时**，原生输出大小写与标点；「自动中英识别」下英文音频 tinylid 判种 **English 88%** 并自动路由英文模型（**44.83×**），中文音频在默认英文设置下判种 **中文 96%** 并自动路由中文模型（**29.03×**）；双模型常驻缓存使中英来回切换免重载 |
| 后台麦克风前台服务 | Z Flip5 / 小米 10 | 前台服务类型精确为 `microphone`（Android 14+ 合规），暂停时不写入 WAV（词级时间轴零漂移），零崩溃 |

## 自动更新与版本规则（v0.0.1 开源分发版）

- **版本号映射规则**：只需在 `app/build.gradle.kts` 中修改 `versionCode`，`versionName` 按「百位.十位.个位」规则自动生成：
  - `versionCode = 1` → `0.0.1`；`versionCode = 2` → `0.0.2`
  - `versionCode = 12` → `0.1.2`；`versionCode = 206` → `2.0.6`；`versionCode = 1234` → `12.3.4`
- **GitHub Release 发布约定**（请按此命名才能在 App 内正确触发升级弹窗）：
  - **Tag**：纯数字三段，如 `0.0.1`、`0.0.2`、`0.0.3`（不带 `v`；App 也兼容带 `v` 的 tag）
  - **Release 名称**：带 `v` 前缀，如 `v0.0.1`、`v0.0.2`、`v0.0.3`
  - **附件**：将打好的正式签名 APK 上传到该 Release 的 Assets（未上传 APK 时点击更新会自动跳浏览器到 Release 页下载）
- **自动检查逻辑**：启动后（首启隐私提示处理完毕、延迟 3.5 秒）自动在后台查询一次 GitHub Releases（忽略草稿与预发布版）。**有更高版本**才弹出升级对话框（显示版本号、更新日志、大小），可点「立即更新」或「暂不升级」；**没有新版本或连接 GitHub 失败完全静默，不做任何提示**。
- **免限额更新通道**：为避免 `api.github.com` 匿名接口「每 IP 每小时 60 次」限额在共享代理/公司网络下触发 HTTP 403，App **优先走 `github.com` 网页端公开端点**（`releases/latest` 重定向识别正式版 tag + `releases/expanded_assets/{tag}` 获取 APK 附件、大小与官方 SHA-256 + `releases.atom` 获取更新说明，无需任何 Token），异常时自动回退 REST API。
- **手动检查与安装**：「我的 → 关于 → 检查更新」可随时手动触发；已是最新提示当前版本；真断网/无法连接时提示「当前网络无法访问 GitHub」，若遇接口限流则明确提示「GitHub 接口访问频率超限」。点击「立即更新」会在 App 内流式下载 APK（带进度百分比、可取消，支持 **HTTP Range 断点续传与断流自动重试**），下载完成后先做 **SHA-256 完整性校验**，随后**直接调起系统安装器**（App 内不做未知应用权限预检或跳转设置页，安装确认与系统权限提示均由系统安装界面原生处理）。国内直连 GitHub CDN 较慢，挂代理下载速度最快。
- **APK 产物命名**：固定为 `SuiShengJi_v{versionName}_release.apk`（例如 `SuiShengJi_v0.0.1_release.apk`，debug 为 `SuiShengJi_v0.0.1_debug.apk`），打包多次覆盖同名文件；debug 与 release 默认均使用 `app/doc/yujingtest.jks` 同一证书签名，安装后可互相覆盖升级。
- **网络权限说明**：当前阶段专注开源分发（GitHub Releases），暂不接入广告 SDK，也暂不考虑国内应用商店上架与备案。App Manifest 声明 `INTERNET` 权限，**仅用于上述 GitHub 更新检查与安装包下载**（核心语音识别与文本处理 100% 离线，不产生任何网络流量）。

### 项目官网（GitHub Pages，可选开启）

仓库根目录提供了独立的介绍与架构展示页 `index.html`（内置中英双语切换、智能获取最新 Release APK 的「下载最新版」按钮、完整分层架构图与端到端识别流水线图），并附带 `.nojekyll` 使 GitHub Pages 直接静态托管、无需 Jekyll 构建。

开启方法（只需一次）：GitHub 仓库 → **Settings → Pages → Build and deployment → Source 选择 `Deploy from a branch`** → **Branch 选择 `main`、目录选择 `/(root)`** → Save。约 1 分钟后即可通过 **`https://yutils.github.io/suishengji/`** 访问。

## 四、内置模型与许可证（版本固定、字节级校验）

所有模型与引擎均固定自上游提交 `c2e03f26442ab2e4b9e14c3919a85eede2f86d84`（2026-12-29 官方正式由 GPL-3.0 切换为 **Apache-2.0** 后的 commit，C ABI v10）。

> **为什么特意强调这个 commit？** 网上不少旧教程和旧 fork 还写着 GPL-3.0，闭源接广告存在许可证风险。本项目严格使用切换后的 Apache-2.0 源码交叉编译引擎、使用对应 commit 的模型权重，原始下载字节与解压后字节的 SHA-256 均在构建前由 `scripts/verify-model-assets.py` 自动核验，并在 App 内「关于与开源合规」页附全部许可证原文与语料归属。

| 资产文件 | 作用 | 解压后大小 | 许可证 / 来源 | 说明 |
|---|---|---|---|---|
| `zh.tzf` | 中文模型（`zh-Hans`、`zh-Hant`） | 49,852,403 B（≈47.5 MiB） | TinyASR · Apache-2.0 | 包内压缩资产自动解压，首启 SHA-256 校验 |
| `en-es-it-pt.tzf` | 英文模型（含 `en`/`es`/`it`/`pt`，内置用 `en`） | 36,923,569 B（≈35.2 MiB） | TinyASR · Apache-2.0 | 英文公开基准 FLEURS WER 7.8%（上游 README） |
| `tinypar.tpar` | 全语种自动分段模型 | 809,036 B（≈790 KiB） | TinyASR · Apache-2.0 | 源码标注 `all-languages`，中英文长文均适用 |
| `silero_vad.onnx` | 语音活动检测 VAD | 2,204,103 B（≈2.1 MiB） | **MIT**（Silero Team） | 判断语音区间、辅助 tinylid 只听人声 |
| `tinylid.bin` | 语种识别模型（78 语种） | 4,443,098 B（≈4.2 MiB） | TinyASR · Apache-2.0 | INT4 Whisper-tiny 编码器，仅在本机运行 |
| OpenCC 字表 / ZXing Core | 简繁文本字表 / 二维码生成 | 内置资源 / 3.5.3 | **Apache-2.0** | 本地离线使用 |

- 训练语料归属（按上游要求声明）：TinyASR 模型主要基于 **YODAS v3（ESPnet，CC BY 3.0）** 训练，详见 [数据集卡](https://huggingface.co/datasets/espnet/yodas3) 与仓库根目录 [`NOTICE`](NOTICE)。
- 本 App 自身源代码采用 **Apache License 2.0** 开源（见 [`LICENSE`](LICENSE)）。

## 五、快速编译（Clone 即可编，无需 Rust 环境）

仓库中已包含编译好的 ARM64 引擎静态库 `app/src/main/cpp/prebuilt/arm64-v8a/libtinyasr.a` 与全部内置模型资产，因此**普通开发者不需要安装 Rust 工具链**，装好 Android Studio 和 NDK 即可直接构建。

### 环境要求
- Android Studio（推荐新版；Gradle Daemon 通过 `gradle/gradle-daemon-jvm.properties` 自动使用 JDK 25，也可用 JDK 17+ 运行 `JAVA_HOME`）
- Android SDK **35**（编译目标 `compileSdk 37`）、Build-Tools **35.0.0**、**NDK 27.0.12077973**、**CMake 3.22.1**
- Gradle Wrapper 已内置（Gradle 9.9.4 + AGP 9.5.3 + Kotlin/Compose 插件 2.5.0 + Jetpack Compose 1.13.1）

### 命令行构建

```bash
# 正式签名 Release APK（当前阶段无广告，默认 NoOpAdProvider）
./gradlew :app:assembleRelease

# AAB 应用包
./gradlew :app:bundleRelease

# 一键脚本：自动先校验 5 个内置模型的 SHA-256，再跑 JUnit 单测并打包到 dist/
bash scripts/build-release.sh
```
Windows 下可运行 `gradlew.bat`，或在 PowerShell/Git Bash 中执行 `./gradlew.bat :app:assembleRelease`。

### 单一构建变体说明

当前项目已合并为**单一 flavor**（无 `store` / `pure` 之分），`assembleRelease` 打出的就是唯一的正式分发 APK：

| 项目 | 说明 |
|---|---|
| `applicationId` | **`io.github.yutils.suishengji`** |
| 广告接口 | `BuildConfig.ENABLE_ADS = false`，使用 `NoOpAdProvider`，零广告 SDK、零广告位展示 |
| 网络权限 | 声明 `INTERNET` / `ACCESS_NETWORK_STATE`（仅用于 GitHub 更新检查与安装包下载），核心识别 100% 离线 |
| 单元测试任务 | `./gradlew :app:testDebugUnitTest` |

### Release 签名规则

`app/build.gradle.kts` 中的规则非常直接，只看本机有没有 `app/doc/yujingtest.jks`：

- **存在 `app/doc/yujingtest.jks`**：自动使用该证书签名（`storePassword=123456`、`keyAlias=test`、`keyPassword=123456`）。
- **不存在该文件**（例如其他开发者刚 clone 仓库）：自动回退使用 `debug` 签名，保证任何人都能直接编译出可安装的 Release 包。

`*.jks` 与 `app/doc/*.jks` 已在 `.gitignore` 中排除，证书文件不会被提交到 GitHub。若未来要换正式证书，放入 `app/doc/` 后修改 `app/build.gradle.kts` 里 `localJks` 的文件名与密码参数即可。

如需从 Rust 源码重新交叉编译 `libtinyasr.a`（例如修改引擎行为或升级 TinyASR commit）：安装 Rust + `aarch64-linux-android` target 后执行 `bash scripts/build-engine.sh`。

### 上架前需要修改的配置项（`app/build.gradle.kts` → `defaultConfig`）

- `SHARE_DOWNLOAD_URL`：已默认设为开源 Releases 地址 `https://github.com/yutils/suishengji/releases`（分享文案同时带 GitHub 仓库地址）。
- `PRIVACY_POLICY_URL`：已默认指向开源仓库的隐私政策公网地址 `https://github.com/yutils/suishengji/blob/main/docs/PRIVACY_POLICY.md`。国内部分商店若打不开 GitHub，建议开启 GitHub Pages 或托管到你自己的域名后替换此项。
- `BEIAN_NUMBER`：填工信部 APP 备案号（默认空字符串；填入后「关于」页会自动展示并可点击跳转 `miit.gov.cn`）。
- `SUPPORT_EMAIL`：客服邮箱（默认留空；开源社区反馈入口已默认指向 `https://github.com/yutils/suishengji/issues`）。

## 六、技术架构与关键工程约束

- **UI 与界面语言**：Jetpack Compose + Material3，自绘矢量图标库与波形/图表组件（不依赖图标字体包）；内置极光背景图由 `scripts/gen_art.py` 算法生成。界面多语言由 `core/i18n/L10n.kt` 提供运行时查表与 `{0}` 参数模板替换，配合根部 `key(effectiveUiLang)` 实现无重启全树即时切换，中文模式返回原串保证零回归。
- **单线程原生引擎执行器**：TinyASR C API 模型与 Session 内部状态非线程安全，因此所有 JNI 推理调用统一收敛到单线程 `engineExecutor`（线程名 `TinyAsrEngine`），从根上杜绝并发访问冲突。
- **多模型缓存与 tinypar 动态绑定**：`ensureModelLoadedBlocking` 按 `modelPath` 缓存最多 2 个常驻模型；开关「tinypar 智能分段」时对缓存中的所有模型调 `tinyasr_set_para_file` 热更新，无需卸载重载。
- **JNI 编码可靠性**：JNI 返回字符串统一走 UTF-8 `byte[]` 由 Kotlin 构造 `String`（避免 JNI 默认 Modified UTF-8 在生僻字/Emoji 下崩溃或乱码）；包名固定为 `io.github.yutils.suishengji`。
- **音频与生命周期**：`RecordingService` 前台服务采集 16kHz 单声道 PCM，实时流式喂给 session，同时写 WAV；暂停时停止写入 WAV 与模型时间轴，保证回听进度与文字时间戳严丝合缝；支持来电/音频焦点丢失自动暂停保护。文件导入采用 `MediaExtractor` + `MediaCodec` 异步解码并流式重采样到 16kHz（不一次性把整段一小时音频读进内存），单文件解码超时保护防国产 ROM 硬解卡死。
- **广告与合规解耦**：`AdProvider` 接口 + `AdManager` 频控（启动/导出冷却、日展示上限）+ 隐私政策同意门控 + 「不同意」纯离线模式。当前默认 `NoOpAdProvider` 不打包任何商业广告 SDK，接入真实广告（穿山甲/优量汇/AdMob）的方法见 [`docs/AD_SDK_INTEGRATION.md`](docs/AD_SDK_INTEGRATION.md)。
- **16KB 页对齐**：ELF `LOAD` 段对齐强制 `-Wl,-z,max-page-size=16384`（实测 `Align 0x4000`），兼容 Android 15+ 16KB 内存页新机型。

## 七、权限与隐私

- 仅申请：`RECORD_AUDIO`（麦克风）、`FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE`、`POST_NOTIFICATIONS`（通知栏状态）、可选 `USE_BIOMETRIC` / `USE_FINGERPRINT`（应用锁）、`INTERNET` / `ACCESS_NETWORK_STATE` 与 `REQUEST_INSTALL_PACKAGES`（后三者仅用于 GitHub 自动检查更新、下载 APK 与调起系统安装器）。
- **明确不申请**：通讯录、短信、通话记录、精确定位、外部存储读写（导入/导出全走 SAF）、`QUERY_ALL_PACKAGES`、悬浮窗、相机。
- 完整隐私政策：[中文全文](docs/PRIVACY_POLICY.md) ｜ [English](docs/PRIVACY_POLICY.en.md) ｜ [第三方组件与归属](docs/THIRD_PARTY_NOTICES.md)。

## 八、兼容性说明

- **支持范围**：Android 8.0（API 26）及以上、`arm64-v8a` 设备；支持基于 AOSP 的 **HarmonyOS 4.x 及更早版本**。
- **不支持**：纯血鸿蒙 **HarmonyOS NEXT**（不兼容 Android APK）；32 位-only 的老设备（模型引擎仅编译 ARM64 以控制体积与性能）。
- **各品牌 ROM 后台保活**：内置「机型保活助手」（自动识别小米/红米 HyperOS/MIUI、华为/荣耀、OPPO/一加/realme、vivo/iQOO、三星 One UI、魅族等），给出对应的后台无限制、自启动、最近任务加锁跳转路径。
- **折叠屏与小窗**：默认开启「锁定竖屏」（可在偏好设置关闭以跟随系统横屏，适配平板）；Z Flip5 内屏竖屏与紧凑高度均已实测。
- 专题文档：[兼容性矩阵与 ROM 排查](docs/COMPATIBILITY.md)。

## 九、上架与商业化参考

- [上架材料与合规清单（软著/备案/商店 Data safety/隐私预检）](docs/STORE_SUBMISSION.md)
- [第三方广告 SDK 接入指南与合规门控改造](docs/AD_SDK_INTEGRATION.md)
- [开源仓库 About / Topics / F-Droid 发布指南](docs/OPEN_SOURCE_GUIDE.md)

## 十、已知边界（不夸大宣传）

1. **说话人标签为手动标记**：TinyASR 本身不含声纹聚类，「说话人 A/B/C」需要用户手动标注或编辑句子归属；界面与导出均已如实说明。
2. **单次会话只跑一种语言模型**：TinyASR `Session` 创建时需指定一个语言代码。App 通过「识别前一键中英切换」和「导入音频 tinylid 自动判种」支持中英文，但**同一句里中英文无缝混读（code-switching）不在单次会话内切换模型**；若日常中英夹杂说话，中文段落用中文模型（模型本身能识别夹带的少量英文词）即可，导入多文件场景推荐使用「自动中英识别」。
3. **「本地洞察」是规则算法而非大模型摘要**：提取重点、待办、高频词和语速曲线均为确定性统计打分，App 内明确提示，不会冒充 LLM 生成结果。
4. **系统语音输入服务受输入法限制**：App 实现了标准 `RecognitionService`，支持遵循 Android `SpeechRecognizer` 接口的键盘/搜索框离线调用；但搜狗、讯飞、百度等第三方输入法通常调用自家私有语音服务，不走系统默认识别接口（App 内已说明）。

## 十一、参与贡献与 Star

如果你喜欢这个项目，欢迎在 GitHub 点一个 **Star ⭐**（https://github.com/yutils/suishengji），帮助更多注重隐私的用户发现它！
- 提交 Bug / 建议：请附「我的 → 关于与开源合规 → 复制诊断信息」（仅含机型、系统、内存与引擎版本，**绝不包含转写正文**）并提交到 [Issues](https://github.com/yutils/suishengji/issues)。
- 欢迎提交 Pull Request。修改核心逻辑后请运行 `./gradlew :app:testDebugUnitTest` 确保单元测试通过。
