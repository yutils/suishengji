# 第三方 SDK 与开源组件清单

## 一、商业/第三方闭源 SDK

当前交付构建（v1.0）默认不打包任何第三方商业广告 SDK 或第三方统计/推送 SDK（使用内置 `NoOpAdProvider` 广告抽象接口）。
这意味着在未配置商业广告 SDK 时：
- 没有任何第三方 SDK 在后台收集设备标识、应用列表、位置或日志；
- 应用核心识别不需要 INTERNET 权限（纯离线 `.pure` 版本已在 Manifest 层面移除 INTERNET 与网络状态权限）。

若运营方后续正式接入商业广告联盟（如穿山甲、优量汇、快手联盟、AdMob 等），会在上架前：
1. 在此清单中补充每个 SDK 的完整名称、运营公司、集成版本、用途、收集的个人信息类型、调用权限与官方隐私政策链接；
2. 更新《隐私政策》版本号并重新弹窗取得用户同意；
3. 在用户同意隐私政策前绝不初始化广告 SDK。

## 二、开源组件（本地离线运行，不收集数据）

1. TinyASR（含 `zh.tzf` 中文模型权重、`en-es-it-pt.tzf` 英文模型权重（内置英/西/意/葡，本应用默认启用英文 `en`）与 `tinypar` 段落模型）
   - 来源：https://github.com/dkaraush/tinyasr 与 https://huggingface.co/TelegramMessenger/TinyASR
   - 固定版本：commit c2e03f26442ab2e4b9e14c3919a85eede2f86d84（C ABI v10）
   - 许可证：Apache License 2.0（自 2026-12-29 官方提交 ded454fb 起由 GPL-3.0 正式切换为 Apache-2.0，本包严格采用切换后的版本）
   - 用途：本地 INT4 Zipformer 语音识别、流式与二遍全上下文推理、词级时间戳、自动段落

2. Silero VAD（语音活动检测模型 `silero_vad.onnx`）
   - 来源：https://github.com/snakers4/silero-vad
   - 许可证：MIT License（全文见 LICENSE_SILERO_MIT）

3. tinylid（语种识别模型 `tinylid.bin`，随 TinyASR 项目发布）
   - 许可证：随 TinyASR 仓库采用 Apache License 2.0
   - 用途：在用户导入多个语言包后，于本机判断导入音频的语种

4. OpenCC（Open Chinese Convert）简繁字符映射词典
   - 来源：https://github.com/BYVoid/OpenCC（ver.1.1.7 STCharacters / TSCharacters）
   - 许可证：Apache License 2.0（全文见 LICENSE_OPENCC）
   - 说明：仅用于详情页「文本工具箱」中文本级简繁互转；模型原生输出使用 zh-Hans / zh-Hant 各自书写规则

5. ZXing Core（二维码生成引擎）
   - 来源：https://github.com/zxing/zxing（core 3.5.3）
   - 许可证：Apache License 2.0（全文见 LICENSE_ZXING）
   - 用途：在本地 Canvas 海报中离线绘制下载/邀请二维码，不请求在线二维码服务

6. Kotlin 标准库与 AndroidX / Jetpack Compose 组件
   - 来源：https://kotlinlang.org/ 与 https://developer.android.com/jetpack
   - 许可证：Apache License 2.0

## 三、训练语料来源与归属声明（Attribution）

根据 TinyASR 上游 README 的归属声明：
「Models were trained primarily on YODAS v3 (ESPnet, CC BY 3.0), a corpus of Creative Commons-licensed YouTube audio; see the dataset card for per-source attribution. Voice activity detection uses Silero VAD (MIT).」
- YODAS v3 数据集主页：https://huggingface.co/datasets/espnet/yodas3
- 许可说明：https://creativecommons.org/licenses/by/3.0/
- 乌兹别克语模型协作归属（本中文包未包含，仍按上游 README 声明列出）：kotib.ai（https://kotib.ai/）贡献了相关数据采集与评测。
