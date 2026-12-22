# Third-Party Notices

HyperPass 以 GNU General Public License v3.0（GPL-3.0）分发，许可证原文见根目录 `LICENSE`。项目包含或参考了以下第三方代码、材质和参数，分发时请保留本文件与各上游的许可证、版权声明。

## TeakUI / bdFun

- 上游：[QxTeak/bdFun](https://github.com/QxTeak/bdFun)
- 许可证：GPL-3.0
- 使用方式：`TeakUI/` 模块复制自 bdFun 的 TeakUI（GPLv3），并按 HyperPass 使用的 Miuix Maven 版本做了接口适配。
- 来源与逐文件说明：`TeakUI/README.md`、`TeakUI/docs/PROVENANCE.md`、`TeakUI/docs/CREDITS.md`

## Hyper-PiliPlus

- 仓库：[AritxOnly/Hyper-PiliPlus](https://github.com/AritxOnly/Hyper-PiliPlus)
- 许可证：GPL-3.0
- 使用方式：TeakUI 中玻璃材质参数、折射 shader、玻璃阴影、按压反馈、材质层级/调参模型、悬浮胶囊底栏与 `TeakProgressiveTopBar` 等存在直接移植或同源重构，文件级清单见 `TeakUI/docs/PROVENANCE.md`。

## Deadliner

- 仓库：[AritxOnly/Deadliner](https://github.com/AritxOnly/Deadliner)
- 许可证：MIT，Copyright (c) 2024 Aritx Zhou
- 使用方式：Dialog / Sheet 宿主、窗口采样、按钮与表单角色、Sheet 尺寸与布局迁移自 Deadliner。
- 许可证原文：`TeakUI/third_party/deadliner/LICENSE`

## Miuix / compose-miuix-ui

- 仓库：[compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)
- 许可证：Apache-2.0
- 使用方式：通过 Maven 依赖使用 Miuix 组件与模糊能力；`TeakUI` 中 `MiuixSheetContentLayout.kt`、`ScaffoldSheetOverlay.kt` 包含经 Deadliner 调整的 Miuix Sheet 源码（文件头保留 Apache-2.0 声明）。
- 许可证原文：`TeakUI/third_party/miuix/LICENSE`

## AndroidLiquidGlass / Shapes（Kyant0）

- 仓库：[Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) · [Kyant0/Shapes](https://github.com/Kyant0/Shapes)
- 许可证：Apache-2.0
- 使用方式：`GlassRefractionShader.kt` 参考了 AndroidLiquidGlass 的圆形透镜轮廓与圆角矩形 SDF 思路；通过 `io.github.kyant0:shapes` 依赖使用 `Capsule` 形状。

## Lucide / Lucide Extended

- 仓库：[lucide-icons/lucide](https://github.com/lucide-icons/lucide) · [applifted/lucide-extended](https://github.com/applifted/lucide-extended)
- 许可证：ISC；其中来自 Feather 的图形沿用 MIT
- 许可证原文：`TeakUI/docs/licenses/Lucide.txt`、`TeakUI/docs/licenses/Lucide-Extended.txt`

## 其他主要依赖

| 项目 | 地址 | 许可证 |
| --- | --- | --- |
| Kotpass | https://github.com/keemobile/kotpass | MIT |
| argon2kt | https://github.com/lambdapioneer/argon2kt | MIT |
| OkHttp | https://github.com/square/okhttp | Apache-2.0 |
| ZXing Android Embedded | https://github.com/journeyapps/zxing-android-embedded | Apache-2.0 |
| AndroidX / Jetpack Compose | https://github.com/androidx/androidx | Apache-2.0 |
| Kotlin / kotlinx.coroutines | https://github.com/JetBrains/kotlin | Apache-2.0 |
