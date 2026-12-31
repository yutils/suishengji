# 随声记（SuiShengJi）开源发布指南（v0.0.1 起适用）

## 一、仓库与官网地址

- **GitHub 仓库**：https://github.com/yutils/suishengji
- **Git Clone**：`https://github.com/yutils/suishengji.git`
- **默认分支**：`main`
- **官网（GitHub Pages）**：https://yutils.github.io/suishengji/
- **License**：Apache License 2.0（根目录 `LICENSE` 与第三方归属 `NOTICE`）
- **包名（applicationId）**：`io.github.yutils.suishengji`（`store` 与 `pure` 两个 flavor 包名一致，签名相同时可直接覆盖安装并保留本地数据）
- **深链 Scheme**：`suishengji://`（例如 `suishengji://share`）

### 开启 GitHub Pages（只需操作一次）

1. 打开 https://github.com/yutils/suishengji/settings/pages
2. **Build and deployment → Source** 选择 `Deploy from a branch`
3. **Branch** 选择 `main`，右侧目录选择 `/(root)`，点击 **Save**
4. 仓库根目录已有 `index.html` 与空的 `.nojekyll` 文件，GitHub 会在约 1 分钟内直接以静态站点发布，无需 Jekyll 构建。
5. 发布后建议在仓库首页右上角 **About → ⚙ → Website** 填入 `https://yutils.github.io/suishengji/`，并在 **Releases** 页发布首个 `0.0.1` 版本，官网「下载最新版」按钮就会自动指向该版本的 APK 附件直链。

## 二、GitHub About 短介绍

**英文（推荐填在 About → Description）：**
```
Offline, open-source Chinese & English speech-to-text for Android powered by TinyASR INT4. Streaming + 2-pass refine, timestamps, SRT export. No login, zero cloud.
```

**中文（适合国内社区简介）：**
```
随声记（SuiShengJi）：开源免费的安卓本地离线语音转文字 App。内置中/英双模型包，支持流式出字、二遍精修、词级时间戳回听、热词纠错与 SRT/TXT 导出。无需注册登录，音频不出手机。
```

## 三、GitHub Topics 标签

```
speech-to-text, asr, offline-asr, android, chinese-asr, english-asr, tinyasr, zipformer, int4, speech-recognition, voice-to-text, transcription, subtitle, srt, privacy, offline-first, kotlin, jetpack-compose, open-source, f-droid
```

## 四、发版与版本号约定（App 自动升级强依赖）

1. **`app/build.gradle.kts` → `codeForVersion`**：
   每次发版只需把 `val codeForVersion = ...` 改为新的 `versionCode`，`versionName` 会按「百位.十位.个位」自动生成：
   - `versionCode = 1` → `0.0.1`
   - `versionCode = 2` → `0.0.2`
   - `versionCode = 12` → `0.1.2`
   - `versionCode = 206` → `2.0.6`
   - `versionCode = 1234` → `12.3.4`

2. **GitHub Release 命名（非常重要）**：
   - **Tag**：不带 `v` 的三段数字，如 **`0.0.1`**、**`0.0.2`**、**`0.0.3`**（App 同时兼容带 `v` 的 tag，但统一不带 `v` 最规范）
   - **Release 标题（name）**：带 `v` 前缀，如 **`v0.0.1`**、**`v0.0.2`**
   - **不要勾选** `Set as a pre-release`（预发布版会被自动升级忽略）

3. **打包与上传附件**：
   - 执行 `bash scripts/build-release.sh`，脚本会先校验模型哈希、跑 JUnit 单测，再把最新 APK 收集到 `dist/` 并生成 `dist/SHA256SUMS.txt`。
   - 脚本只产出文件，**不会执行任何 git commit 或 git push**。
   - 默认输出 APK 文件名格式为 `SuiShengJi_v{versionName}_{yyyyMMddHHmm}_release.apk`（`pure` 变体在整理到 `dist/` 后追加 `-pure.apk` 后缀）。
   - 将 **`dist/SuiShengJi_v..._release.apk`**（推荐主包）上传到 Release 的 **Assets**，也可以把 `-pure.apk` 和 `SHA256SUMS.txt` 一起上传。
   - 如果用户手机安装的是旧签名包，覆盖安装前需确保签名一致（正式分发统一使用你自己的正式 keystore）。

## 五、GitHub Release 文案模板（首发 v0.0.1）

- Tag：`0.0.1`
- Title：`v0.0.1`

正文：
```markdown
随声记（SuiShengJi）v0.0.1 —— 首个开源版本！

### 亮点
- 100% 本地离线转写（基于 TinyASR INT4 Zipformer，Apache-2.0），无需联网、无需注册登录
- 内置中文包（原生简体 zh-Hans / 繁体 zh-Hant）与英文包（en），一键中英文切换 + tinylid 自动判种
- 界面支持中文 / English 无重启即时切换
- 流式初稿秒存 + 二遍全上下文精修（真机实测约 21–35× 实时）+ 初稿/精修 Diff 对照
- 模型原生热词偏置 set_context + 错词替换表双层纠错
- 词级时间戳回听联动、SRT / WebVTT / TXT / Markdown / CSV / JSON 导出与批量 ZIP
- 4 套主题金句海报（本地离线生成二维码）
- 内置 GitHub Releases 自动升级检查（后台静默检查失败不打扰，手动检查失败明确提示网络原因）

### 下载与安装说明
- 推荐下载 Assets 中的 **`SuiShengJi_v0.0.1_..._release.apk`**（标准包，约 83 MB，内置中英双模型，无广告）。
- `*-pure.apk` 为同包名的纯净变体（同样不接入广告 SDK，同样保留联网检查 GitHub 更新的能力）。两种包名均为 `io.github.yutils.suishengji`，签名一致时可直接覆盖安装。
- **关于网络权限**：App 声明 `INTERNET` 权限仅用于检查 GitHub 新版本和下载安装包；语音识别、二遍精修、导出与海报均在本地离线完成，关闭网络权限后核心功能照常可用。
- 最低系统要求：Android 8.0（API 26）及以上，ARM64（arm64-v8a）设备。

### 哈希校验与源码
- `SHA256SUMS.txt` 为发布附件的 SHA-256 校验值。
- 完整源码见本仓库（Apache-2.0），执行 `./gradlew :app:assembleStoreRelease` 可自行编译。
```

## 六、提交与推送

本项目源码历史以单个 `v0.0.1` 初始提交为起点。日常维护时：

```bash
git status
git add .
git commit -m "Release v0.0.2"
git push origin main
```

> 注意：本机签名证书 `app/doc/yujingtest.jks` 和临时目录 `temp/` 均已在 `.gitignore` 中排除，不会被提交。Release 签名只读取 `app/doc/yujingtest.jks`；其他开发者 clone 仓库后没有这个 `jks` 文件时，Release 构建会自动回退 debug 签名以保证可编译。

## 七、未来渠道扩展（暂缓事项）

- **国内应用商店与软著/备案**：当前阶段纯开源直发，暂不办理。未来若上架，再补充软著、工信部 APP 备案号（填入 `BEIAN_NUMBER`）并决定广告策略。
- **F-Droid**：`pure` 构建不含任何商业闭源广告 SDK；网络访问仅指向 GitHub 开源仓库自身的更新接口。未来如提交 F-Droid 收录，在元数据 `metadata/io.github.yutils.suishengji.yml` 中声明准确的权限与网络用途说明即可。
