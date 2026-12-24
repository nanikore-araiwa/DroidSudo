# DroidSudo

**Android Biometric Authentication for Linux sudo**

DroidSudo adalah proyek eksperimental yang bertujuan menghadirkan autentikasi biometrik melalui perangkat Android untuk membantu proses otorisasi perintah administratif pada sistem Linux.

Proyek ini mengeksplorasi komunikasi aman antara aplikasi Android dan komputer Linux menggunakan TLS serta mekanisme pasangan kunci kriptografi.

> **Status: Experimental / Work in Progress**
>
> DroidSudo masih dalam tahap pengembangan. Integrasi penuh dengan `sudo` melalui PAM belum selesai. Jangan gunakan proyek ini sebagai satu-satunya mekanisme autentikasi untuk sistem produksi.

## Overview

Konsep utama DroidSudo adalah menggunakan smartphone Android sebagai perangkat autentikasi tambahan untuk komputer Linux.

Aplikasi Android dirancang untuk memanfaatkan autentikasi biometrik perangkat, seperti fingerprint, sebelum memberikan persetujuan terhadap permintaan autentikasi dari komputer.

Komunikasi antara kedua perangkat dirancang menggunakan koneksi TLS dan validasi kunci kriptografi.

## Project Components

### Android Application

Aplikasi Android yang dikembangkan menggunakan Kotlin.

Komponen utama:

- `MainActivity.kt` — aktivitas utama aplikasi.
- `CryptoManager.kt` — pengelolaan operasi kriptografi.
- `PcTlsClient.kt` — komunikasi TLS dengan komputer Linux.
- `TransportKeyManager.kt` — pengelolaan kunci transport.

### Linux Components

Komponen sisi Linux mencakup:

- `local_daemon.py` — daemon lokal untuk menangani komunikasi dan permintaan.
- `server.py` — komponen server/relay untuk pengembangan mekanisme komunikasi.
- `pam_droidsudo_probe.c` — modul PAM eksperimental untuk pengujian integrasi.
- `pam_test.c` — program pengujian PAM.

## Security Design

DroidSudo mengeksplorasi beberapa mekanisme keamanan:

- **TLS:** Mengamankan komunikasi antara Android dan Linux.
- **Certificate Validation:** Menggunakan sertifikat server untuk memvalidasi identitas endpoint TLS.
- **SHA-256:** Digunakan untuk fingerprint sertifikat.
- **ECDSA P-256 (secp256r1):** Digunakan dalam mekanisme pasangan kunci perangkat.
- **Android Biometric Authentication:** Memanfaatkan mekanisme autentikasi biometrik Android.

Kunci privat, kredensial, dan data pairing perangkat tidak boleh dimasukkan ke repository publik.

## Technology Stack

| Component | Technology |
|---|---|
| Android | Kotlin |
| Android Build | Gradle |
| Linux Daemon | Python |
| PAM Integration | C |
| Secure Communication | TLS |
| Cryptography | ECDSA P-256, SHA-256 |
| Version Control | Git |

## Project Structure

```text
DroidSudo/
├── app/
│   └── src/
│       └── main/
│           ├── java/id/droidsudo/
│           │   ├── CryptoManager.kt
│           │   ├── MainActivity.kt
│           │   ├── PcTlsClient.kt
│           │   └── TransportKeyManager.kt
│           └── res/
├── gradle/
├── linux/
│   ├── config/
│   │   └── server.crt
│   ├── daemon/
│   │   ├── local_daemon.py
│   │   └── server.py
│   └── pam/
│       ├── pam_droidsudo_probe.c
│       └── pam_test.c
├── .gitignore
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

## Status Proyek
### Transport authentication
Berhasil diuji

- Pairing transport key berhasil.
- Verifikasi ECDSA berhasil.
- Replay protection diuji.
- Challenge kedaluwarsa diuji.
- Session token dan polling status berhasil.
  Biometric authentication
  Belum selesai
- Kunci biometrik Android sudah menjadi bagian desain.
- Belum ada bukti pengujian biometrik end-to-end melalui jalur PAM.
  Integrasi PAM / sudo
  Belum aktif
- Belum mengubah /etc/pam.d/sudo.
- sudo_integration masih disabled.
- Password fallback tetap dipertahankan.


## TODO yang diketahui dari status arsitektur
1. Membuat challenge biometrik khusus untuk permintaan autentikasi PAM.
2. Mengirim challenge ke Android dan menampilkan BiometricPrompt.
3. Menandatangani challenge menggunakan kunci biometrik DroidSudoDeviceKey.
4. Memverifikasi tanda tangan di PC menggunakan public key biometrik.
5. Membuat mekanisme lokal yang aman untuk menghubungkan hasil verifikasi dengan PAM.
6. Menguji kegagalan koneksi, challenge kedaluwarsa, replay, dan penolakan biometrik.
7. Baru setelah itu menguji integrasi PAM dan mempertahankan password fallback.

## Development

### Requirements

- Android Studio
- Android SDK
- JDK compatible with the project's Gradle configuration
- Linux environment
- Python 3
- C compiler and PAM development headers (for PAM experiments)

### Build Android Application

Clone repository:

```bash
git clone https://github.com/nanikore-araiwa/DroidSudo.git
cd DroidSudo
```

Build the Android debug APK:

```bash
./gradlew assembleDebug
```

The generated APK is normally located at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Current Development Status

DroidSudo is actively being developed.

The current project focuses on:

- Android biometric authentication.
- Secure Android-to-Linux communication.
- TLS certificate validation.
- Device key pairing and validation.
- Linux daemon and relay development.
- Experimental PAM integration.

The complete authentication workflow and production-ready `sudo` integration remain under development.

## Security Notice

This project is experimental software.

- Do not expose private keys or device pairing credentials.
- Do not commit local configuration containing secrets.
- Do not replace the system's existing `sudo` PAM configuration with experimental DroidSudo modules.
- Maintain an alternative administrative access method when testing authentication components.
- Review the source code and security implementation before deploying it.

## License

No license has been specified yet. All rights are reserved by the copyright holder unless a license is added to this repository.

## Author

**nanikore-alaiwa**

GitHub: [@nanikore-araiwa](https://github.com/nanikore-araiwa)

Repository: [DroidSudo](https://github.com/nanikore-araiwa/DroidSudo)
