# HyperPass

HyperOS 3 / TeakUI + Miuix 风格的 Android KeePass (KDBX 3/4) 密码管理器客户端。

## 功能特性

- **KDBX 3/4 完整读写**：基于 Kotpass，并集成 ARM64 原生 C 版 Argon2 (`argon2kt`) 加速，支持本地镜像优先秒开与后台静默同步。
- **内置 OneDrive 原生双向同步**：直连 Microsoft Graph API，免第三方同步工具，支持切回前台自动静默刷新、下拉刷新与本地未同步改动防覆盖保护。
- **生物识别指纹解锁**：基于 `AndroidKeyStore` AES-GCM 每次生成全新随机 IV 加密绑定主密码。
- **独立 TOTP / OTP 验证码**：支持无需绑定密码的纯 OTP 条目、实时倒计时复制，以及离线摄像头二维码扫码添加（ZXing）。
- **系统集成**：支持 Android 全系统自动填充（`AutofillService`，填充密码时自动同步复制 OTP）与 Android 14+ 系统通行密钥（`CredentialProviderService`，兼容 KeePassXC / KeePassium 的 `KPEX_PASSKEY_*` 规范）。

## 构建

```bash
./gradlew testDebugUnitTest assembleDebug
```

## 许可

本项目以 [GPL-3.0](LICENSE) 分发。界面组件 `TeakUI` 来自 [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0），并依赖 [Miuix](https://github.com/compose-miuix-ui/miuix)（Apache-2.0）；来源与第三方声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与 `TeakUI/docs/PROVENANCE.md`。
