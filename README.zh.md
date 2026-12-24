# DroidSudo

[English](README.md) | [Bahasa Indonesia](README.id.md) | **简体中文**

**DroidSudo** 是一个实验性项目，旨在使用 Android 设备的生物识别授权来开发 Linux 上的 `sudo` 身份验证系统。

本项目的主要目标是让用户通过 Android 指纹或生物识别来确认 Linux 身份验证请求，从而在保留系统现有安全机制的前提下，使身份验证过程更加便捷。

> **项目状态：实验性 / 开发中**
>
> 传输层身份验证已成功测试。Android 生物识别与 PAM 及 sudo 的集成仍在开发中。

---

## 1. 项目目标

DroidSudo 的开发目标包括：

- 将 Android 设备用作身份验证授权设备。
- 利用 Android BiometricPrompt 进行生物识别验证。
- 使用 Android Keystore 保护加密密钥。
- 在 Android 设备与 Linux 计算机之间使用加密通信。
- 在授予身份验证授权之前，在计算机端验证数字签名。
- 将该授权机制与 PAM 和 sudo 集成。
- 保留密码身份验证作为回退机制。

## 2. 架构概览

从概念上讲，DroidSudo 由三个主要组件构成：

### Android 应用

Android 应用充当身份验证与授权设备。

设计的组件包括：

- 用于请求生物识别验证的 Android BiometricPrompt。
- 用于存储加密密钥的 Android Keystore。
- `DroidSudoDeviceKey`，受生物识别身份验证保护的密钥。
- `DroidSudoTransportKey`，用于传输层身份验证。
- 与 Linux 计算机的 TLS 通信。

### Linux 服务器

Linux 服务器负责处理与 Android 设备的通信。

其职责包括：

- 接受 TLS 连接。
- 处理配对过程。
- 发送身份验证挑战。
- 验证 ECDSA 签名。
- 检查挑战的有效期。
- 防止挑战被重复使用（重放保护）。

### Linux 身份验证集成

该组件旨在将 sudo 身份验证请求与 Android 授权流程连接起来。

正在开发的组件包括：

- PAM 模块。
- 本地守护进程。
- Sudo 授权插件。
- 发送和验证授权结果的机制。

该集成尚未作为生产级 sudo 身份验证机制启用。

## 3. 使用的技术

| 组件 | 技术 |
|---|---|
| Android 应用 | Kotlin |
| Android 生物识别 | Android BiometricPrompt |
| 密钥管理 | Android Keystore |
| 数字签名 | ECDSA |
| 传输安全 | TLS |
| Linux 身份验证 | PAM |
| 权限管理 | sudo |
| Linux 守护进程 | Python |
| 原生 Linux 模块 | C |
| 加密库 | OpenSSL |

## 4. 开发状态

### 传输层身份验证

**状态：已成功测试**

已成功测试的功能：

- 传输密钥配对。
- 挑战交换。
- 使用 ECDSA 对挑战进行签名。
- 在 Linux 计算机上验证签名。
- 拒绝重复使用的挑战。
- 处理过期挑战。
- 会话令牌与状态轮询。

这些测试证明了测试路径上的通信与加密验证机制，但并不能证明 sudo 身份验证集成已经完成。

### 生物识别身份验证

**状态：未完成**

已纳入设计的组件：

- Android BiometricPrompt。
- 受生物识别身份验证保护的 `DroidSudoDeviceKey`。
- 使用 Android Keystore。
- 使用 ECDSA 对挑战进行签名。

从 sudo 身份验证请求到 Android 生物识别授权的端到端测试尚未成功证明。

### Linux PAM 集成

**状态：实验性**

已进行的开发与诊断测试包括：

- PAM 上下文探测。
- 进程上下文信息获取。
- 请求指纹生成。
- 隔离环境下的 PAM 行为测试。

该诊断模块尚不是生产级身份验证机制，也尚未与 Android 生物识别授权集成。

### Sudo 授权插件

**状态：实验性**

已创建一个诊断性授权插件，用于研究 sudo 授权插件接口。

测试包括获取用户信息和命令元数据。

该诊断插件不是生物识别身份验证机制，不得视为可直接使用的 sudo 安全机制。

### 本地守护进程

**状态：实验性**

已开发一个本地守护进程，用于研究通过 Unix 域套接字的本地通信。

开发内容包括：

- 通过 `SO_PEERCRED` 检查进程身份。
- 限制套接字访问。
- 检查目录与套接字的所有权。
- 验证套接字元数据。
- 处理本地连接。

该通信路径尚未连接到完整的生物识别授权流程。

## 5. 安全性

安全性是 DroidSudo 设计的重要组成部分。

采用的若干原则：

- 私钥从不通过网络发送。
- 生物识别身份验证密钥使用 Android Keystore 存储。
- 设备通信使用 TLS。
- 使用挑战以降低重放攻击风险。
- 在计算机端验证数字签名。
- 限制对 Unix 域套接字的访问。
- 保留密码回退机制。

这些安全实现仍需进行集成测试与审计，之后才能作为日常 sudo 身份验证机制使用。

## 6. 项目结构

主要仓库结构：

```text
DroidSudo/
├── app/
│   └── src/
│       └── main/
├── backup/
├── gradle/
├── linux/
│   ├── approval/
│   ├── config/
│   ├── daemon/
│   └── pam/
├── protocol/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── README.md
```

说明：

- `app/` — Android 应用代码。
- `linux/approval/` — sudo 授权插件实验。
- `linux/config/` — 服务器配置与证书材料。
- `linux/daemon/` — Linux 守护进程实现。
- `linux/pam/` — PAM 模块与诊断组件。
- `protocol/` — 通信协议文档与设计。
- `backup/` — 开发备份目录。

## 构建 Android 应用

### 环境要求

- Android Studio
- Android SDK
- 与项目 Gradle 配置兼容的 JDK

克隆仓库：

```bash
git clone https://github.com/nanikore-araiwa/DroidSudo.git
cd DroidSudo
```

构建调试版 APK：

```bash
./gradlew assembleDebug
```

生成的 APK 通常位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 7. 路线图

后续开发阶段：

1. 完成与 PAM 请求相连的生物识别身份验证协议。
2. 从 Linux 计算机向 Android 发送身份验证挑战。
3. 在收到身份验证请求时显示 BiometricPrompt。
4. 使用 `DroidSudoDeviceKey` 对挑战进行签名。
5. 在 Linux 计算机上验证生物识别签名。
6. 将验证结果安全地连接到 PAM 身份验证流程。
7. 开发 PAM、本地守护进程与服务器之间的通信机制。
8. 测试生物识别拒绝、网络故障、超时、挑战过期和重放攻击。
9. 在隔离环境中进行安全与集成测试。
10. 在保留密码回退机制的前提下测试 sudo 集成。

**注意：** 在完整的身份验证路径与恢复机制经过测试之前，不得启用与 `/etc/pam.d/sudo` 的集成。

## 8. 开发配置状态

之前的 Linux 测试已停止，系统配置已恢复到正常状态。

最后已知状态：

- 没有正在运行的 DroidSudo 测试守护进程。
- 测试套接字已删除。
- 测试端口 `47832` 的自定义防火墙规则已删除。
- `/etc/pam.d/sudo` 配置未被修改。
- `/etc/sudo.conf` 已恢复为默认配置。
- 仍使用密码身份验证作为 sudo 机制。

开发源代码仍保存在仓库中。

## 9. 免责声明

DroidSudo 是一个实验性项目，不适用于生产环境。

在身份验证机制、签名验证、故障处理与访问恢复经过全面测试之前，请勿启用 PAM 或 sudo 集成。

用户必须保留替代身份验证方式，以免失去对 Linux 系统的管理员访问权限。

## 10. 仓库

GitHub:

[https://github.com/nanikore-araiwa/DroidSudo](https://github.com/nanikore-araiwa/DroidSudo)

---

*DroidSudo — Experimental Android Biometric Authorization for Linux sudo.*

## 许可证

本仓库尚未确立软件许可证。代码的使用、修改和分发权利尚未通过开源许可证授予。相关条款需由版权持有人正式确立。
