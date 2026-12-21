# Advan X1 — Mesa Panfrost & PanVK `vendor.img` Patcher

Aplikasi web (**Node.js + Express + React**) untuk mem-patch **`vendor.img` stok Advan X1** dengan payload **Mesa Panfrost** (OpenGL ES) dan **PanVK** (Vulkan) `arm64-v8a` dari [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1).

Tool ini membongkar `vendor.img`, menyisipkan 5 library Mesa `lib64/`, menambahkan entri `fs_config` serta konteks SELinux `u:object_r:same_process_hal_file:s0` di `vendor_file_contexts`, mengatur opsi loader di `vendor/build.prop`, lalu melakukan repack kembali ke image baru (EROFS atau ext4, raw atau sparse). Tool ini **tidak** mem-flash ke perangkat — hasil unduhan di-flash sendiri lewat `fastboot`.

## Spesifikasi Perangkat Target (Advan X1)

| Properti | Nilai |
|---|---|
| Perangkat | Advan X1 (`ADVAN/ADVAN_X1/ADVAN_X1:14/UP1A.231005.007/1751475349:user/release-keys`) |
| SoC | MediaTek MT6789H (Helio G100 / `mt6789`) |
| GPU | Mali-G57 2 cores `r0p1` (`0x9093`) |
| Mali KBASE DDK | `r32p1-01eac0 (UK version 11.38)` |
| OS / Vendor API | Android 16 (API 36) / Vendor API 31 |
| ABI aktif | `arm64-v8a` saja (`lib64/`) |
| Graphics Mapper | HIDL Mapper 4.0 (`ro.hardware.gralloc=common`) |
| Partisi `/vendor` | `erofs` read-only (`415024K / 415024K`, 0 KB kosong) |
| Loader stok | `ro.hardware.egl=meow`, `ro.hardware.vulkan=mali`, `ro.opengles.version=196610` |
| Konteks SELinux HAL | `u:object_r:same_process_hal_file:s0` |

## Sumber Payload

Payload diambil dari rilis GitHub [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1/releases/tag/advan-x1-latest) (`advan-x1-latest`) dan diverifikasi dengan `SHA256SUMS.txt`.

Daftar library yang disisipkan ke `vendor/`:

```text
vendor/lib64/
├── egl/
│   ├── libEGL_mesa.so
│   ├── libGLESv1_CM_mesa.so
│   ├── libGLESv2_mesa.so
│   └── libgallium_dri.so
└── hw/
    └── vulkan.panvk.so
```

Di antarmuka web tersedia tombol **Sync dari GitHub** untuk mengunduh ulang rilis `advan-x1-latest`, memverifikasi checksum SHA-256, dan memperbarui isi `payload/vendor/`.

## Mode Loader Grafis (`vendor/build.prop`)

| Mode | Perubahan di `vendor/build.prop` | Keterangan |
|---|---|---|
| **Side-by-side (Aman)** *(default)* | Tidak mengubah properti loader stok | Hanya menyalin 5 library Mesa + `fs_config` + label SELinux. `ro.hardware.egl=meow` dan `ro.hardware.vulkan=mali` tetap utuh. |
| **Aktifkan PanVK (Vulkan)** | `ro.hardware.vulkan=panvk`<br>`ro.hwui.use_vulkan=true` | Mengaktifkan Vulkan PanVK sambil mempertahankan GLES stok (`meow`). |
| **Panfrost + PanVK (Full Mesa)** | `ro.hardware.egl=mesa`<br>`ro.hardware.vulkan=panvk`<br>`ro.opengles.version=196610` | Mengaktifkan Mesa penuh untuk OpenGL ES dan Vulkan. |

## Fitur Utama

- Deteksi otomatis header `vendor.img` di browser dan server (`sparse`, raw `EROFS`, raw `ext4`).
- Repack penuh menggunakan toolchain Linux `x86_64` bawaan di `bin/Linux/x86_64/` (`simg2img`, `extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) serta `debugfs` sistem untuk input `ext4`.
- Penambahan otomatis entri `vendor_fs_config` dan `vendor_file_contexts` (`u:object_r:same_process_hal_file:s0`) untuk seluruh library Mesa baru.
- Opsi repack EROFS lanjutan: pilihan kompresi (`lz4`, `lz4hc`, `lzma`, `deflate`, `zstd`), level `0–9`, dan fixed UTC timestamp.
- Streaming log proses secara real-time, tema **Dark / Light**, inspektor payload & toolchain, dan tautan unduh hasil patch.

## Prasyarat Flashing

> **PERINGATAN:** Memodifikasi partisi `vendor` dapat menyebabkan bootloop atau brick. Selalu simpan backup `vendor.img` dan `vbmeta.img` stok sebelum flashing.

Pastikan:
1. **Bootloader terbuka (unlocked).**
2. Anda memiliki **`vendor.img` stok** dan **`vbmeta.img` stok** yang sesuai dengan build firmware Advan X1 Anda.
3. Anda menonaktifkan verity/verification pada `vbmeta` sebelum mem-flash `vendor` hasil patch:

```bash
fastboot flash vbmeta --disable-verity --disable-verification vbmeta.img
fastboot flash vendor vendor_advan_x1_mesa.img
fastboot reboot
```

## Menjalankan Aplikasi

```bash
# Install dependensi
npm install

# Jalankan server development (port 3000)
npm run dev

# Build frontend & jalankan produksi
npm run build
npm start
```

Pastikan biner di `bin/Linux/x86_64/` memiliki izin eksekusi (`chmod +x bin/Linux/x86_64/*`).

## Build Aplikasi Android (APK) via GitHub Actions

Proyek Android (`apk/`, Kotlin + Jetpack Compose) dibangun otomatis melalui workflow [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml):

1. Buka tab **Actions** → pilih **Android APK (AX1 DRIVER)** → **Run workflow**.
2. Workflow akan otomatis:
   - Mengunduh dan memverifikasi SHA-256 `mesa-advan-x1.zip` dari `ilfaraketik1/mesa-advan-x1` (`advan-x1-latest`).
   - Mengunduh dan memverifikasi SHA-256 arsip serta 41 checksum library `advan-x1-payload-r54p1-packaged.zip` dari `ilfaraketik1/advan-x1-payload-r54` (`r54p1-latest`).
   - Menyiapkan biner native `arm64-v8a` (`extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`).
   - Menjalankan `gradle --no-daemon assembleRelease` untuk **`com.driver.ax1`** (JDK 17, Android SDK 35, Gradle 8.9).
   - Mengunggah artifact **`AX1-DRIVER-APK`** (`AX1-DRIVER.apk` + `SHA256SUMS.txt`).
3. Setiap push ke `main` maupun manual dispatch otomatis mempublikasikan APK ke **GitHub Releases** (tag default **`latest`**) agar siapa pun dapat mengunduh langsung tanpa login GitHub:
   - `https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest/download/AX1-DRIVER.apk`
4. Untuk release signing, workflow otomatis membaca secret **`SIGNING_KEY`** (Base64 keystore) bersama **`KEY_STORE_PASSWORD`**, **`KEY_ALIAS`** (opsional jika hanya 1 private key entry), dan **`KEY_PASSWORD`** (opsional jika sama dengan store password). Jika `SIGNING_KEY` belum diset (mis. di pull request), build memakai debug keystore sebagai fallback.

> **Catatan APK:** Versi Android hanya mendukung input **`vendor.img` EROFS raw** (tanpa `simg2img`/`debugfs` arm64). Jika file Anda masih sparse, konversi dulu ke raw di PC atau gunakan versi web ini.

## Endpoint API

| Method | Endpoint | Fungsi |
|---|---|---|
| `GET` | `/api/status` | Informasi manifest Advan X1, daftar file payload, checksum SHA-256, dan status toolchain. |
| `POST` | `/api/payload/sync` | Unduh ulang `mesa-advan-x1.zip` dari rilis `advan-x1-latest`, verifikasi SHA-256, dan ekstrak ke `payload/vendor/`. |
| `POST` | `/api/patch` | Upload `vendor.img` (`multipart/form-data`) dan streaming progress/log (`application/x-ndjson`). |
| `GET` | `/api/download/:jobId` | Unduh file `vendor.img` hasil patch. |

## Struktur Direktori

```text
.
├── bin/Linux/x86_64/        # Toolchain statis Linux x86_64 (erofs-utils & android-tools)
├── payload/
│   ├── payload_manifest.json
│   ├── payload-metadata.json
│   ├── SHA256SUMS.txt
│   ├── system.prop
│   └── vendor/lib64/        # 5 library Mesa Panfrost & PanVK (arm64-v8a)
├── server/
│   └── patcher.ts           # Pipeline unpack, overlay, SELinux labeling, build.prop, repack
├── server.ts                # Server Express + Vite middleware
└── src/
    ├── App.tsx              # Antarmuka web Advan X1 Patcher
    ├── index.css
    └── main.tsx
```

## Kredit & Lisensi

- **Payload Mesa Panfrost & PanVK (Advan X1)**: [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1)
- **Asal repository patcher**: [`ilfaraketik1/panfrost-advan-x1`](https://github.com/ilfaraketik1/panfrost-advan-x1) (berbasis MaliVK13Patcher)
- **`extract.erofs`, `mkfs.erofs`**: [`sekaiacg/erofs-utils`](https://github.com/sekaiacg/erofs-utils) (GPL-2.0)
- **`simg2img`, `img2simg`, `mke2fs`, `e2fsdroid`**: [`nmeum/android-tools`](https://github.com/nmeum/android-tools) & e2fsprogs (GPL-2.0 / Apache-2.0)
- **Biner toolchain**: [`ColdWindScholar/MIO-KITCHEN-SOURCE`](https://github.com/ColdWindScholar/MIO-KITCHEN-SOURCE) (AGPL-3.0)

Lisensi proyek mengikuti [`LICENSE`](LICENSE) (AGPL-3.0).
