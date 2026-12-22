# AX1 DRIVER (`com.driver.ax1`)

Aplikasi **Web (Node.js + Express + React)** dan **Android APK (Kotlin + Jetpack Compose)** untuk mem-patch **`vendor.img` stok Advan X1** (MediaTek MT6789H / Mali-G57 MC2 `r0p1`, `arm64-v8a`) dengan dua mode patcher terpisah:

1. **Mesa Panfrost & PanVK** — menyisipkan 5 library Mesa OpenGL ES & Vulkan dari [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1).
2. **Mali-G57 r54p1 Patcher** — upgrade stack grafis Mali `r38p1 → r54p1` (paket delta **6 library `arm64-v8a`**: 4 baru + 2 diubah, + 12 YUV bucket EGL + aturan SELinux `file_contexts.add`) dari [`ilfaraketik1/advan-x1-payload-r54`](https://github.com/ilfaraketik1/advan-x1-payload-r54).

Tool ini membongkar `vendor.img`, menyisipkan library payload beserta entri `fs_config` dan label SELinux `u:object_r:same_process_hal_file:s0`, lalu melakukan repack kembali ke image baru. Tool ini **tidak** mem-flash otomatis ke perangkat — hasil patch di-flash manual melalui **fastboot** atau **recovery**.

## Unduhan APK

Build terbaru **AX1 DRIVER** (`com.driver.ax1`, `arm64-v8a`) dipublikasikan otomatis ke **GitHub Releases**:

- **Download APK**: [`AX1-DRIVER.apk`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest/download/AX1-DRIVER.apk)
- **Checksum SHA-256**: [`SHA256SUMS.txt`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest/download/SHA256SUMS.txt)
- **Halaman Releases**: [`github.com/ilfaraketik1/panfrost-advan-x1/releases/latest`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest)

> **Catatan APK:** Versi Android hanya mendukung input **`vendor.img` EROFS raw** (tanpa biner `simg2img`/`debugfs` arm64). Jika file Anda masih sparse atau ext4, konversi dulu ke raw EROFS di PC atau gunakan versi web ini.

## Spesifikasi Perangkat Target (Advan X1)

| Properti | Nilai |
|---|---|
| Perangkat | Advan X1 (`ADVAN/ADVAN_X1/ADVAN_X1:14/UP1A.231005.007/1751475349:user/release-keys`) |
| SoC | MediaTek MT6789H (Helio G99/G100 / `mt6789`) |
| GPU | Mali-G57 2 cores `r0p1` (`0x9093`) |
| Mali KBASE DDK | `r32p1-01eac0 (UK version 11.38)` |
| OS / Vendor API | Android 16 (API 36) / Vendor API 31 |
| ABI aktif | `arm64-v8a` (`lib64/`) |
| Graphics Mapper | HIDL Mapper 4.0 (`ro.hardware.gralloc=common`) |
| Partisi `/vendor` | `erofs` read-only (`415024K / 415024K`, 0 KB kosong) |
| Loader stok | `ro.hardware.egl=meow`, `ro.hardware.vulkan=mali`, `ro.opengles.version=196610` |
| SELinux Policy (r54p1) | `202504` (`genfs_labels_version: 202504`) |
| Konteks SELinux HAL | `u:object_r:same_process_hal_file:s0` |

## Dua Sumber Payload

### 1. Mesa Panfrost & PanVK (`#mesa`)

Diambil dari rilis [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1/releases/tag/advan-x1-latest) (`advan-x1-latest`) dan diverifikasi dengan `SHA256SUMS.txt`:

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

Mode loader grafis (`vendor/build.prop`):

| Mode | Perubahan di `vendor/build.prop` | Keterangan |
|---|---|---|
| **Side-by-side (Aman)** *(default)* | Tidak mengubah properti loader stok | Hanya menyalin 5 library Mesa + `fs_config` + label SELinux. `ro.hardware.egl=meow` dan `ro.hardware.vulkan=mali` tetap utuh. |
| **Aktifkan PanVK (Vulkan)** | `ro.hardware.vulkan=panvk`<br>`ro.hwui.use_vulkan=true` | Mengaktifkan Vulkan PanVK sambil mempertahankan GLES stok (`meow`). |
| **Panfrost + PanVK (Full Mesa)** | `ro.hardware.egl=mesa`<br>`ro.hardware.vulkan=panvk`<br>`ro.opengles.version=196610` | Mengaktifkan Mesa penuh untuk OpenGL ES dan Vulkan. |

### 2. Mali-G57 r54p1 Patcher (`#r54`)

Diambil dari rilis [`ilfaraketik1/advan-x1-payload-r54`](https://github.com/ilfaraketik1/advan-x1-payload-r54/releases/tag/r54p1-latest) (`r54p1-latest`, mode **delta-only**) berisi **6 library `arm64-v8a`** yang berbeda dari baseline `r38p1` (verifikasi SHA-256 arsip **dan** seluruh 6 file terhadap `advan-x1-manifest-r54p1-delta.txt`):

- **Ditambahkan (4)**: `android.hardware.graphics.common-V6-ndk.so`, `libmtk_mali_user.so`, `libr54shim.so`, `vendor.mediatek.hardware.graphics-V1-ndk.so`
- **Diubah (2)**: `egl/mt6789/libGLES_mali.so`, `libgpud.so`
- **Dihapus (0)**: `lib64/libladder.so` tetap dipertahankan seperti di vendor `r54p1` asli
- **Identik (65)**: dilewati (tetap memakai library stok `r38p1` di `vendor.img`)
- **EGL YUV (`system.prop` / `egl-yuv-buckets.prop`)**: 12 YUV bucket (24 properti `ro.vendor.arm.egl.configs.*`) untuk pipeline kamera & recording pada `r54p1`.
- **SELinux (`file_contexts.add`)**: menambahkan 3 aturan `u:object_r:same_process_hal_file:s0` untuk `libmtk_mali_user.so`, `libr54shim.so`, dan `vendor.mediatek.hardware.graphics-V1-ndk.so`.

Opsi patch r54p1:
- Tambahkan 12 YUV bucket EGL (24 properti `ro.vendor.arm.egl.configs.*`) ke `vendor/build.prop`
- Tambahkan 3 aturan SELinux dari `file_contexts.add`
- Verifikasi SHA-256 seluruh 6 library delta sebelum menyalin
- Pastikan properti loader stok Mali (`ro.hardware.egl=meow`, `ro.hardware.vulkan=mali`, `ro.hardware.gralloc=common`) — opsional

## Fitur Utama

- **Dua halaman terpisah** (navigasi tab **Mesa Panfrost & PanVK** dan **Mali r54p1 Patcher**, mendukung hash URL `#mesa` / `#r54`).
- **Tampilan Android dapat di-scroll penuh** dengan panel log berukuran tetap (`260.dp`) agar tidak terpotong saat opsi lanjutan dibuka.
- Deteksi otomatis header `vendor.img` (`sparse`, raw `EROFS`, raw `ext4`).
- Repack menggunakan toolchain Linux `x86_64` bawaan di `bin/Linux/x86_64/` (`simg2img`, `extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) serta `debugfs` sistem untuk input `ext4`.
- Penambahan otomatis entri `vendor_fs_config` dan `vendor_file_contexts`.
- Opsi repack EROFS lanjutan: kompresi (`lz4`, `lz4hc`, `lzma`, `deflate`, `zstd`), level `0–9`, dan fixed UTC timestamp.
- Inspektor payload lengkap (pencarian & filter `Semua / Baru / Diubah` pada 6 library delta r54p1 + daftar 24 properti EGL YUV) + tombol **Sync dari GitHub** di kedua halaman.
- Streaming log real-time, tema **Dark / Light**, serta tautan unduh langsung hasil patch.

## Cara Flashing

> **PERINGATAN:** Memodifikasi partisi `vendor` dapat menyebabkan bootloop atau brick. Selalu simpan backup `vendor.img` dan `vbmeta.img` stok sebelum flashing.

Pastikan **bootloader terbuka (unlocked)** dan verity/verification pada `vbmeta` dinonaktifkan terlebih dahulu.

### Via Fastboot

```bash
fastboot flash vbmeta --disable-verity --disable-verification vbmeta.img
fastboot flash vendor <nama_file_hasil_patch>.img
fastboot reboot
```

Contoh nama file output: `vendor_advan_x1_mesa.img` atau `vendor_advan_x1_r54p1.img`.

### Via Recovery

Pilih file `vendor` hasil patch (`<nama_file_hasil_patch>.img`), lalu **centang bagian `vendor img`** sebelum melakukan flash/swipe.

## Menjalankan Versi Web

```bash
# Install dependensi
npm install

# Jalankan server development (port 3000)
npm run dev

# Cek TypeScript
npm run lint

# Build frontend & jalankan produksi
npm run build
npm start
```

Pastikan biner di `bin/Linux/x86_64/` memiliki izin eksekusi (`chmod +x bin/Linux/x86_64/*`).

## Build APK Android via GitHub Actions

Proyek Android (`apk/`, Kotlin + Jetpack Compose, package `com.driver.ax1`) dibangun otomatis oleh [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml):

1. Pastikan **Settings → Actions → General → Workflow permissions** pada repositori diset ke **Read and write permissions**.
2. Workflow berjalan otomatis setiap `push` ke `main` (pada perubahan `apk/**`, manifest payload, atau workflow) maupun manual melalui **Actions → Android APK (AX1 DRIVER) → Run workflow**.
3. Tahapan otomatis:
   - Mengunduh & memverifikasi SHA-256 `mesa-advan-x1.zip` dari `ilfaraketik1/mesa-advan-x1` (`advan-x1-latest`).
   - Mengunduh & memverifikasi SHA-256 arsip serta 6 checksum library delta `advan-x1-payload-r54p1-packaged.zip` dari `ilfaraketik1/advan-x1-payload-r54` (`r54p1-latest`).
   - Menyiapkan biner native `arm64-v8a` (`extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`).
   - Menjalankan `gradle --no-daemon assembleRelease` (JDK 17, Android SDK 35, Gradle 8.9) dengan aset r54p1 terpisah di `assets/r54/`.
   - Mengunggah artifact **`AX1-DRIVER-APK`** (`AX1-DRIVER.apk` + `SHA256SUMS.txt`).
   - Mempublikasikan otomatis ke **GitHub Releases** (tag default **`latest`**) agar siapa pun dapat mengunduh tanpa login GitHub.
4. Untuk release signing, workflow otomatis membaca secret **`SIGNING_KEY`** (Base64 keystore) bersama **`KEY_STORE_PASSWORD`**, **`KEY_ALIAS`** (opsional), dan **`KEY_PASSWORD`** (opsional). Jika `SIGNING_KEY` belum diset, build menggunakan debug keystore sebagai fallback.

Parameter opsional saat manual dispatch: `payload_tag` (default `advan-x1-latest`), `r54_payload_tag` (default `r54p1-latest`), `release_tag` (default `latest`), dan `prerelease` (`false`).

## Endpoint API

| Method | Endpoint | Fungsi |
|---|---|---|
| `GET` | `/api/status` | Status manifest Mesa, daftar 5 library, checksum SHA-256, dan toolchain. |
| `POST` | `/api/payload/sync` | Unduh ulang `mesa-advan-x1.zip` (`advan-x1-latest`), verifikasi SHA-256, ekstrak ke `payload/vendor/`. |
| `POST` | `/api/patch` | Upload `vendor.img` (`multipart/form-data`) untuk patch Mesa, streaming log (`application/x-ndjson`). |
| `GET` | `/api/r54/status` | Status manifest delta `r54p1`, daftar 6 library (filter `added`/`modified`), 24 properti EGL YUV, aturan `file_contexts.add`, dan toolchain. |
| `POST` | `/api/r54/payload/sync` | Unduh ulang `advan-x1-payload-r54p1-packaged.zip` (`r54p1-latest`), verifikasi SHA-256 arsip + 6 file delta, ekstrak ke `payload_r54/vendor/`. |
| `POST` | `/api/r54/patch` | Upload `vendor.img` (`multipart/form-data`) untuk patch Mali `r54p1`, streaming log (`application/x-ndjson`). |
| `GET` | `/api/download/:jobId` | Unduh file `vendor.img` hasil patch (Mesa maupun `r54p1`). |

## Struktur Direktori

```text
.
├── .github/workflows/
│   └── android-apk.yml          # CI build APK AX1 DRIVER + publikasi GitHub Release
├── apk/                         # Proyek Android Kotlin + Jetpack Compose (com.driver.ax1)
│   └── app/src/main/java/com/driver/ax1/
│       ├── MainActivity.kt      # UI dual-tab (Mesa Panfrost & Mali r54p1), scrollable
│       └── core/
│           ├── Patcher.kt       # Pipeline patch Mesa (assets/vendor/)
│           └── R54Patcher.kt    # Pipeline patch Mali r54p1 (assets/r54/vendor/)
├── bin/Linux/x86_64/            # Toolchain statis Linux x86_64 (erofs-utils & android-tools)
├── payload/                     # Payload Mesa Panfrost & PanVK (5 lib64)
├── payload_r54/                 # Payload delta Mali-G57 r54p1 (6 lib64 + manifest + system.prop + file_contexts.add)
├── server/
│   ├── patcher.ts               # Pipeline patch Mesa & helper EROFS/ext4 bersama
│   └── r54Patcher.ts            # Sync, verifikasi 6 SHA-256 delta, dan pipeline patch r54p1
├── server.ts                    # Server Express + Vite middleware
└── src/
    ├── App.tsx                  # Shell AX1 DRIVER, navigasi tab (#mesa / #r54), halaman Mesa
    ├── R54PatcherPage.tsx       # Halaman Mali r54p1 Patcher
    ├── shared.ts                # Helper format & deteksi header vendor.img bersama
    ├── index.css
    └── main.tsx
```

## Kredit & Lisensi

- **Payload Mesa Panfrost & PanVK (Advan X1)**: [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1)
- **Payload Mali-G57 r54p1 (Advan X1)**: [`ilfaraketik1/advan-x1-payload-r54`](https://github.com/ilfaraketik1/advan-x1-payload-r54)
- **Repository AX1 DRIVER**: [`ilfaraketik1/panfrost-advan-x1`](https://github.com/ilfaraketik1/panfrost-advan-x1) (berbasis MaliVK13Patcher)
- **`extract.erofs`, `mkfs.erofs`**: [`sekaiacg/erofs-utils`](https://github.com/sekaiacg/erofs-utils) (GPL-2.0)
- **`simg2img`, `img2simg`, `mke2fs`, `e2fsdroid`**: [`nmeum/android-tools`](https://github.com/nmeum/android-tools) & e2fsprogs (GPL-2.0 / Apache-2.0)
- **Biner toolchain**: [`ColdWindScholar/MIO-KITCHEN-SOURCE`](https://github.com/ColdWindScholar/MIO-KITCHEN-SOURCE) (AGPL-3.0)

Lisensi proyek mengikuti [`LICENSE`](LICENSE) (AGPL-3.0).
