# DroidSudo

[English](README.md) | **Bahasa Indonesia** | [简体中文](README.zh.md)

**DroidSudo** adalah proyek eksperimental untuk mengembangkan sistem autentikasi `sudo` pada Linux menggunakan persetujuan biometrik dari perangkat Android.

Tujuan utama proyek ini adalah memungkinkan pengguna mengonfirmasi permintaan autentikasi Linux melalui sidik jari atau biometrik Android, sehingga proses autentikasi dapat dilakukan secara lebih praktis tanpa menghilangkan mekanisme keamanan yang sudah tersedia pada sistem.

> **Status proyek: Experimental / In Development**
>
> Transport authentication telah berhasil diuji. Integrasi autentikasi biometrik Android dengan PAM dan sudo masih dalam tahap pengembangan.

---

## 1. Tujuan Proyek

DroidSudo dikembangkan dengan beberapa tujuan:

- Menggunakan perangkat Android sebagai perangkat persetujuan autentikasi.
- Memanfaatkan Android BiometricPrompt untuk verifikasi biometrik.
- Menggunakan Android Keystore untuk melindungi kunci kriptografi.
- Menggunakan komunikasi terenkripsi antara perangkat Android dan komputer Linux.
- Memverifikasi tanda tangan digital pada komputer sebelum memberikan persetujuan autentikasi.
- Mengintegrasikan mekanisme persetujuan tersebut dengan PAM dan sudo.
- Mempertahankan autentikasi password sebagai mekanisme fallback.

## 2. Gambaran Arsitektur

Secara konseptual, DroidSudo terdiri dari tiga komponen utama:

### Android Application

Aplikasi Android bertugas sebagai perangkat autentikasi dan persetujuan.

Komponen yang dirancang meliputi:

- Android BiometricPrompt untuk meminta verifikasi biometrik.
- Android Keystore untuk menyimpan kunci kriptografi.
- `DroidSudoDeviceKey` sebagai kunci yang dilindungi autentikasi biometrik.
- `DroidSudoTransportKey` untuk kebutuhan autentikasi transport.
- Komunikasi TLS dengan komputer Linux.

### Linux Server

Server Linux bertugas menangani komunikasi dengan perangkat Android.

Tanggung jawabnya meliputi:

- Menerima koneksi TLS.
- Menangani proses pairing.
- Mengirim challenge autentikasi.
- Memverifikasi tanda tangan ECDSA.
- Memeriksa masa berlaku challenge.
- Mencegah penggunaan ulang challenge (replay protection).

### Linux Authentication Integration

Komponen ini dirancang untuk menghubungkan permintaan autentikasi sudo dengan proses persetujuan Android.

Komponen yang sedang dikembangkan meliputi:

- PAM module.
- Local daemon.
- Sudo approval plugin.
- Mekanisme pengiriman dan verifikasi hasil persetujuan.

Integrasi ini belum aktif sebagai mekanisme autentikasi sudo produksi.

## 3. Teknologi yang Digunakan

| Komponen | Teknologi |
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

## 4. Status Pengembangan

### Transport Authentication

**Status: Berhasil diuji**

Fitur yang telah berhasil diuji:

- Pairing transport key.
- Pertukaran challenge.
- Penandatanganan challenge menggunakan ECDSA.
- Verifikasi tanda tangan pada komputer Linux.
- Penolakan challenge yang telah digunakan kembali.
- Penanganan challenge kedaluwarsa.
- Session token dan polling status.

Pengujian ini membuktikan mekanisme komunikasi dan verifikasi kriptografi pada jalur pengujian. Hal tersebut belum membuktikan integrasi autentikasi sudo telah selesai.

### Biometric Authentication

**Status: Belum selesai**

Komponen yang telah menjadi bagian dari desain:

- Android BiometricPrompt.
- `DroidSudoDeviceKey` dengan perlindungan autentikasi biometrik.
- Penggunaan Android Keystore.
- Penandatanganan challenge menggunakan ECDSA.

Pengujian end-to-end dari permintaan autentikasi sudo hingga persetujuan biometrik Android belum berhasil dibuktikan.

### Linux PAM Integration

**Status: Eksperimental**

Pengembangan dan pengujian diagnostik telah dilakukan pada:

- PAM context probe.
- Pengambilan informasi konteks proses.
- Pembuatan request fingerprint.
- Pengujian perilaku PAM secara terisolasi.

Modul diagnostik tersebut belum menjadi mekanisme autentikasi produksi dan belum terintegrasi dengan persetujuan biometrik Android.

### Sudo Approval Plugin

**Status: Eksperimental**

Sebuah approval plugin diagnostik telah dibuat untuk mempelajari antarmuka approval plugin sudo.

Pengujian mencakup pengambilan informasi pengguna dan metadata perintah.

Plugin diagnostik tersebut bukan mekanisme autentikasi biometrik dan tidak boleh dianggap sebagai pengamanan sudo yang siap digunakan.

### Local Daemon

**Status: Eksperimental**

Local daemon telah dikembangkan untuk mempelajari komunikasi lokal melalui Unix domain socket.

Pengembangan mencakup:

- Pemeriksaan identitas proses melalui `SO_PEERCRED`.
- Pembatasan akses socket.
- Pemeriksaan kepemilikan direktori dan socket.
- Validasi metadata socket.
- Penanganan koneksi lokal.

Jalur komunikasi ini belum terhubung dengan alur persetujuan biometrik yang lengkap.

## 5. Keamanan

Keamanan merupakan bagian penting dari rancangan DroidSudo.

Beberapa prinsip yang digunakan:

- Kunci privat tidak dikirim melalui jaringan.
- Kunci autentikasi biometrik disimpan menggunakan Android Keystore.
- Komunikasi perangkat menggunakan TLS.
- Challenge digunakan untuk mengurangi risiko replay attack.
- Tanda tangan digital diverifikasi di sisi komputer.
- Akses ke Unix domain socket dibatasi.
- Password fallback tetap dipertahankan.

Implementasi keamanan tersebut masih membutuhkan pengujian integrasi dan audit sebelum dapat digunakan sebagai mekanisme autentikasi sudo sehari-hari.

## 6. Struktur Proyek

Struktur utama repository:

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

Keterangan:

- `app/` — kode aplikasi Android.
- `linux/approval/` — eksperimen sudo approval plugin.
- `linux/config/` — konfigurasi dan material sertifikat server.
- `linux/daemon/` — implementasi daemon Linux.
- `linux/pam/` — modul PAM dan komponen diagnostik.
- `protocol/` — dokumentasi dan rancangan protokol komunikasi.
- `backup/` — direktori backup pengembangan.

## Build Android Application

### Persyaratan

- Android Studio
- Android SDK
- JDK yang kompatibel dengan konfigurasi Gradle proyek

Clone repository:

```bash
git clone https://github.com/nanikore-araiwa/DroidSudo.git
cd DroidSudo
```

Build APK debug:

```bash
./gradlew assembleDebug
```

APK hasil build biasanya tersedia di:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 7. Roadmap

Tahapan pengembangan berikutnya:

1. Menyelesaikan protokol autentikasi biometrik yang terhubung dengan permintaan PAM.
2. Mengirim challenge autentikasi dari komputer Linux ke Android.
3. Menampilkan BiometricPrompt ketika ada permintaan autentikasi.
4. Menandatangani challenge menggunakan `DroidSudoDeviceKey`.
5. Memverifikasi tanda tangan biometrik di komputer Linux.
6. Menghubungkan hasil verifikasi dengan proses autentikasi PAM secara aman.
7. Mengembangkan mekanisme komunikasi antara PAM, local daemon, dan server.
8. Menguji penolakan biometrik, kegagalan jaringan, timeout, challenge kedaluwarsa, dan replay attack.
9. Melakukan pengujian keamanan dan integrasi secara terisolasi.
10. Menguji integrasi sudo dengan tetap mempertahankan password fallback.

**Catatan:** Integrasi dengan `/etc/pam.d/sudo` tidak boleh diaktifkan sebelum seluruh jalur autentikasi dan mekanisme pemulihannya telah diuji.

## 8. Status Konfigurasi Pengembangan

Pengujian Linux sebelumnya telah dihentikan dan konfigurasi sistem dikembalikan ke kondisi normal.

Kondisi terakhir:

- Tidak ada daemon pengujian DroidSudo yang berjalan.
- Socket pengujian telah dihapus.
- Aturan firewall khusus pengujian port `47832` telah dihapus.
- Konfigurasi `/etc/pam.d/sudo` tidak diubah.
- Konfigurasi `/etc/sudo.conf` telah dikembalikan ke konfigurasi bawaan.
- Password authentication tetap menjadi mekanisme sudo yang digunakan.

Source code hasil pengembangan tetap tersimpan dalam repository.

## 9. Disclaimer

DroidSudo merupakan proyek eksperimental dan belum ditujukan untuk penggunaan produksi.

Jangan mengaktifkan integrasi PAM atau sudo sebelum mekanisme autentikasi, validasi tanda tangan, penanganan kegagalan, dan pemulihan akses telah diuji secara menyeluruh.

Pengguna harus tetap memiliki akses autentikasi alternatif agar tidak kehilangan akses administratif ke sistem Linux.

## 10. Repository

GitHub:

[https://github.com/nanikore-araiwa/DroidSudo](https://github.com/nanikore-araiwa/DroidSudo)

---

*DroidSudo — Experimental Android Biometric Authorization for Linux sudo.*

## Lisensi

Repository ini belum menetapkan lisensi perangkat lunak. Hak penggunaan, modifikasi, dan distribusi kode belum diberikan melalui lisensi open-source. Ketentuan tersebut perlu ditetapkan secara resmi oleh pemegang hak cipta.
