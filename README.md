# DroidSudo

**English** | [Bahasa Indonesia](README.id.md) | [简体中文](README.zh.md)

**DroidSudo** is an experimental project to develop a `sudo` authentication system on Linux using biometric approval from an Android device.

The main goal of this project is to allow users to confirm Linux authentication requests via Android fingerprint or biometrics, making the authentication process more convenient without removing the security mechanisms already available on the system.

> **Project status: Experimental / In Development**
>
> Transport authentication has been successfully tested. Integration of Android biometric authentication with PAM and sudo is still under development.

---

## 1. Project Goals

DroidSudo is developed with several goals:

- Use an Android device as an authentication approval device.
- Leverage Android BiometricPrompt for biometric verification.
- Use Android Keystore to protect cryptographic keys.
- Use encrypted communication between the Android device and the Linux computer.
- Verify digital signatures on the computer before granting authentication approval.
- Integrate the approval mechanism with PAM and sudo.
- Retain password authentication as a fallback mechanism.

## 2. Architecture Overview

Conceptually, DroidSudo consists of three main components:

### Android Application

The Android application acts as the authentication and approval device.

Designed components include:

- Android BiometricPrompt to request biometric verification.
- Android Keystore to store cryptographic keys.
- `DroidSudoDeviceKey` as a key protected by biometric authentication.
- `DroidSudoTransportKey` for transport authentication needs.
- TLS communication with the Linux computer.

### Linux Server

The Linux server handles communication with the Android device.

Its responsibilities include:

- Accepting TLS connections.
- Handling the pairing process.
- Sending authentication challenges.
- Verifying ECDSA signatures.
- Checking challenge validity.
- Preventing challenge reuse (replay protection).

### Linux Authentication Integration

This component is designed to connect sudo authentication requests with the Android approval process.

Components under development include:

- PAM module.
- Local daemon.
- Sudo approval plugin.
- Mechanism for sending and verifying approval results.

This integration is not yet active as a production sudo authentication mechanism.

## 3. Technologies Used

| Component | Technology |
|---|---|
| Android application | Kotlin |
| Android biometric | Android BiometricPrompt |
| Key management | Android Keystore |
| Digital signature | ECDSA |
| Transport security | TLS |
| Linux authentication | PAM |
| Privilege management | sudo |
| Linux daemon | Python |
| Native Linux module | C |
| Cryptographic library | OpenSSL |

## 4. Development Status

### Transport Authentication

**Status: Successfully tested**

Features that have been successfully tested:

- Transport key pairing.
- Challenge exchange.
- Challenge signing using ECDSA.
- Signature verification on the Linux computer.
- Rejection of reused challenges.
- Handling of expired challenges.
- Session token and status polling.

These tests prove the communication and cryptographic verification mechanism on the test path. They do not prove that sudo authentication integration has been completed.

### Biometric Authentication

**Status: Not completed**

Components that are part of the design:

- Android BiometricPrompt.
- `DroidSudoDeviceKey` with biometric authentication protection.
- Use of Android Keystore.
- Challenge signing using ECDSA.

End-to-end testing from a sudo authentication request to Android biometric approval has not yet been successfully demonstrated.

### Linux PAM Integration

**Status: Experimental**

Development and diagnostic testing have been carried out on:

- PAM context probe.
- Process context information retrieval.
- Request fingerprint generation.
- Isolated PAM behavior testing.

The diagnostic module is not a production authentication mechanism and is not yet integrated with Android biometric approval.

### Sudo Approval Plugin

**Status: Experimental**

A diagnostic approval plugin has been created to study the sudo approval plugin interface.

Testing includes retrieving user information and command metadata.

The diagnostic plugin is not a biometric authentication mechanism and must not be considered a ready-to-use sudo security mechanism.

### Local Daemon

**Status: Experimental**

A local daemon has been developed to study local communication via Unix domain sockets.

Development includes:

- Process identity checks via `SO_PEERCRED`.
- Socket access restriction.
- Directory and socket ownership checks.
- Socket metadata validation.
- Local connection handling.

This communication path is not yet connected to the full biometric approval flow.

## 5. Security

Security is an important part of the DroidSudo design.

Several principles are used:

- Private keys are never sent over the network.
- Biometric authentication keys are stored using Android Keystore.
- Device communication uses TLS.
- Challenges are used to reduce replay attack risk.
- Digital signatures are verified on the computer side.
- Access to the Unix domain socket is restricted.
- Password fallback is retained.

These security implementations still require integration testing and auditing before they can be used as an everyday sudo authentication mechanism.

## 6. Project Structure

Main repository structure:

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

Notes:

- `app/` — Android application code.
- `linux/approval/` — sudo approval plugin experiments.
- `linux/config/` — server configuration and certificate material.
- `linux/daemon/` — Linux daemon implementation.
- `linux/pam/` — PAM module and diagnostic components.
- `protocol/` — communication protocol documentation and design.
- `backup/` — development backup directory.

## Build Android Application

### Requirements

- Android Studio
- Android SDK
- JDK compatible with the project's Gradle configuration

Clone the repository:

```bash
git clone https://github.com/nanikore-araiwa/DroidSudo.git
cd DroidSudo
```

Build the debug APK:

```bash
./gradlew assembleDebug
```

The resulting APK is usually available at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 7. Roadmap

Next development stages:

1. Complete the biometric authentication protocol connected to PAM requests.
2. Send authentication challenges from the Linux computer to Android.
3. Display BiometricPrompt when an authentication request arrives.
4. Sign the challenge using `DroidSudoDeviceKey`.
5. Verify the biometric signature on the Linux computer.
6. Securely connect the verification result with the PAM authentication process.
7. Develop the communication mechanism between PAM, the local daemon, and the server.
8. Test biometric rejection, network failure, timeout, expired challenges, and replay attacks.
9. Perform security and integration testing in isolation.
10. Test sudo integration while retaining password fallback.

**Note:** Integration with `/etc/pam.d/sudo` must not be enabled before the entire authentication path and recovery mechanisms have been tested.

## 8. Development Configuration Status

Previous Linux testing has been stopped and the system configuration has been returned to its normal state.

Last known state:

- No DroidSudo test daemon is running.
- Test sockets have been removed.
- Custom firewall rules for test port `47832` have been removed.
- `/etc/pam.d/sudo` configuration has not been modified.
- `/etc/sudo.conf` has been restored to its default configuration.
- Password authentication remains the sudo mechanism in use.

The development source code remains stored in the repository.

## 9. Disclaimer

DroidSudo is an experimental project and is not intended for production use.

Do not enable PAM or sudo integration before the authentication mechanism, signature validation, failure handling, and access recovery have been thoroughly tested.

Users must retain access to alternative authentication so they do not lose administrative access to the Linux system.

## 10. Repository

GitHub:

[https://github.com/nanikore-araiwa/DroidSudo](https://github.com/nanikore-araiwa/DroidSudo)

---

*DroidSudo — Experimental Android Biometric Authorization for Linux sudo.*

## License

This repository has not yet established a software license. Rights to use, modify, and distribute the code have not been granted through an open-source license. Those terms need to be formally established by the copyright holder.
