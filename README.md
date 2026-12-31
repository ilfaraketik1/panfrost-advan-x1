# AX1 DRIVER (`com.driver.ax1`)

Aplikasi **Web (Node.js + Express + React)** dan **Android APK (Kotlin + Jetpack Compose)** serba-lengkap untuk memodifikasi image partisi **Advan X1** (MediaTek MT6789H / Mali-G57 MC2 `r0p1`, `arm64-v8a`) dengan **5 alat terintegrasi** dalam satu aplikasi:

1. **Mesa Panfrost & PanVK (`#mesa`)** — menyisipkan 5 library Mesa OpenGL ES & Vulkan dari [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1) (`advan-x1-latest`) ke `vendor.img`.
2. **Mali-G57 r54p1 Patcher (`#r54`)** — upgrade stack grafis Mali `r38p1 → r54p1` (paket delta **6 library `arm64-v8a`**: 4 baru + 2 diubah, + 12 YUV bucket EGL + aturan SELinux `file_contexts.add`) dari [`ilfaraketik1/advan-x1-payload-r54`](https://github.com/ilfaraketik1/advan-x1-payload-r54), lengkap dengan opsi **GPU spoof** (`Mali-G57 MC2 (Default)`, `Mali-G720 MC8`, `Mali-G925-Immortalis MC12`).
3. **OC Panel (Hz) (`#refresh`)** — patch refresh rate panel ICNL9922 (BOE678) pada `vendor_boot.img` v4 (mode 3/4/5 slot, 5–165 Hz).
4. **Boot Logo Editor (`#logo`)** — inspect, ganti gambar, ekspor PNG, dan rebuild `logo.img` MediaTek (magic `0x58881688`), diintegrasikan dari [`Anomali1304/The_Logo`](https://github.com/Anomali1304/The_Logo).
5. **DTB Editor (`#dtb`)** — edit topologi cluster CPU, slot CSRAM, kapasitas EAS, dan DTS pada `vendor_boot.img` v3/v4 MT6789, diintegrasikan dari [`Anomali1304/DTB_Editor`](https://github.com/Anomali1304/DTB_Editor).

Tool ini **tidak** mem-flash otomatis ke perangkat — seluruh hasil patch diunduh/disimpan lalu di-flash manual melalui **fastboot** atau **recovery**.

## Unduhan APK

Build terbaru **AX1 DRIVER** (`com.driver.ax1`, `arm64-v8a`) dipublikasikan ke **GitHub Releases** melalui workflow publikasi terpisah:

- **Download APK**: [`AX1-DRIVER.apk`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest/download/AX1-DRIVER.apk)
- **Checksum SHA-256**: [`SHA256SUMS.txt`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest/download/SHA256SUMS.txt)
- **Halaman Releases**: [`github.com/ilfaraketik1/panfrost-advan-x1/releases/latest`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest)

> **Catatan APK:** Versi Android mendukung input **`vendor.img` raw `EROFS` maupun raw `ext4`** (deteksi otomatis lewat `PartitionDetector`, dengan biner statis arm64 `e2fsck`/`resize2fs`/`tune2fs` dan opsi shrink `ext4` mode `none`/`compact`). Jika file Anda masih berformat `sparse`, konversi dulu ke raw atau gunakan versi web.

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
| Partisi `/vendor` | `erofs` / `ext4` raw (`415024K / 415024K` pada stok EROFS) |
| Loader stok | `ro.hardware.egl=meow`, `ro.hardware.vulkan=mali`, `ro.opengles.version=196610` |
| SELinux Policy (r54p1) | `202504` (`genfs_labels_version: 202504`) |
| Konteks SELinux HAL | `u:object_r:same_process_hal_file:s0` |

## Detail Alat Terintegrasi

### 1. Mesa Panfrost & PanVK (`#mesa`)

Diambil dari rilis [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1/releases/tag/advan-x1-latest) (`advan-x1-latest`) dan diverifikasi ketat terhadap entri `mesa-advan-x1.zip` di `SHA256SUMS.txt`:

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

Opsi GPU spoof (`libGLES_mali.so` r54p1):

| Opsi | Keterangan |
|---|---|
| **Mali-G57 MC2 (Default)** | Tanpa spoof — memakai nama GPU bawaan Mali-G57 MC2. |
| **Mali-G720 MC8** | Patch signature & nama renderer menjadi `Mali-G720 MC8` dengan verifikasi SHA-256 pasca-patch. |
| **Mali-G925-Immortalis MC12** | Patch signature & nama renderer menjadi `Mali-G925-Immortalis MC12` dengan verifikasi SHA-256 pasca-patch. |

Opsi patch tambahan r54p1:
- Tambahkan 12 YUV bucket EGL (24 properti `ro.vendor.arm.egl.configs.*`) ke `vendor/build.prop`
- Tambahkan 3 aturan SELinux dari `file_contexts.add`
- Verifikasi SHA-256 seluruh 6 library delta sebelum menyalin
- Pastikan properti loader stok Mali (`ro.hardware.egl=meow`, `ro.hardware.vulkan=mali`, `ro.hardware.gralloc=common`) — opsional

### 3. OC Panel (Hz) (`#refresh`)

Patch refresh rate panel **ICNL9922 (BOE678)** langsung di dalam `vendor_boot.img` v4 (baik di browser maupun di Android APK):
- Mendukung mode **3, 4, atau 5 slot** dengan preset siap pakai (termasuk `60 / 120 / 165 Hz` dan `30 / 60 / 90 / 120 / 165 Hz`).
- Pemilihan refresh rate boot default (`auto` atau slot spesifik).

### 4. Boot Logo Editor (`#logo`)

Diintegrasikan dari [`Anomali1304/The_Logo`](https://github.com/Anomali1304/The_Logo) (kredit: **@Anomali1304 (Iya, ada apa?)**):
- Membaca, mem-preview, mengekspor PNG, mengganti gambar, dan mem-build ulang `logo.img` MediaTek (`0x58881688`).
- Versi Web berjalan penuh di client-side (`src/logoCodec.ts` memakai `CompressionStream`/`DecompressionStream("deflate")`, decode/encode BGRA/BGR/RGB565_LE + verifikasi SHA-256 pasca-rebuild).
- Versi Android memakai modul Kotlin/Compose `com.splash.logo` yang terintegrasi langsung ke shell tab **AX1 DRIVER**.

### 5. DTB Editor (`#dtb`)

Diintegrasikan dari [`Anomali1304/DTB_Editor`](https://github.com/Anomali1304/DTB_Editor) (kredit: **@Anomali1304 (Iya, ada apa?)**):
- Parsing dan repack `vendor_boot.img` v3/v4, Android DT Table, dan binary FDT/DTS pada platform MT6789.
- Pengaturan topologi cluster CPU (`6+2`, `4+4`, `4+2+2`, `1+2+5`, quad), slot CSRAM, serta auto-tune kapasitas EAS.
- Versi Web berjalan penuh di client-side (`src/dtbEngine.ts`), versi Android memakai modul Kotlin/Compose `com.dtb.editor`.

## Fitur Utama

- **5 halaman terpisah** dengan navigasi tab horizontal yang dapat di-scroll (**Mesa Panfrost**, **Mali r54p1**, **OC Panel (Hz)**, **Boot Logo**, **DTB Editor**; hash URL `#mesa`, `#r54`, `#refresh`, `#logo`, `#dtb`).
- **Deteksi otomatis format `vendor.img`** (`sparse`, raw `EROFS`, raw `ext4`) di Web maupun APK (`PartitionDetector.kt`).
- **Repack EROFS & ext4 lengkap**:
  - Web: toolchain statis Linux `x86_64` di `bin/Linux/x86_64/` (`simg2img`, `extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) + `debugfs` sistem untuk input `ext4`.
  - Android APK: toolchain `arm64-v8a` (`extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) + biner statis musl `e2fsck`, `resize2fs`, dan `tune2fs` untuk pipeline `ext4` (`none` / `compact`).
- **Opsi repack EROFS lanjutan**: kompresi (`lz4`, `lz4hc`, `lzma`, `deflate`, `zstd`), level `0–9`, dan fixed UTC timestamp.
- **Inspektor payload & sync**: pencarian/filter `Semua / Baru / Diubah` pada 6 library delta r54p1, daftar 24 properti EGL YUV, serta tombol **Sync dari GitHub**.
- **Tema Dark / Light**, streaming log real-time (`application/x-ndjson`), dan tautan unduh langsung.

## Cara Flashing

> **PERINGATAN:** Memodifikasi partisi `vendor`, `vendor_boot`, atau `logo` dapat menyebabkan bootloop atau brick. Selalu simpan backup **`vendor.img`**, **`vendor_boot.img`**, **`logo.img`**, dan **`vbmeta.img`** stok sebelum flashing.

Pastikan **bootloader terbuka (unlocked)** dan verity/verification pada `vbmeta` dinonaktifkan terlebih dahulu. Nonaktifkan juga modul GPU yang bentrok (misalnya `mali_panfrost_vk13`) sebelum boot dengan Mali `r54p1`.

### Via Fastboot

```bash
fastboot flash vbmeta --disable-verity --disable-verification vbmeta.img

# Flash sesuai tool yang digunakan:
fastboot flash vendor <vendor_hasil_patch>.img
fastboot flash vendor_boot <vendor_boot_hasil_patch>.img
fastboot flash logo <logo_hasil_edit>.img

fastboot reboot
```

### Via Recovery

Pilih image hasil patch (`vendor.img`, `vendor_boot.img`, atau `logo.img`), lalu **centang partisi tujuan yang sesuai** sebelum melakukan flash/swipe.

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

## Build APK & Publikasi Release via GitHub Actions

Alur CI dipisah menjadi **dua workflow**:

### 1. Build APK — [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml)

Khusus membangun APK dan mengunggah artifact (permission `contents: read`, **tidak** membuat GitHub Release):

- Berjalan otomatis saat `push` ke `main` (perubahan pada `apk/**`, manifest payload, atau workflow), pada `pull_request`, atau manual lewat **Actions → Android APK (AX1 DRIVER) → Run workflow**.
- Tahapan otomatis:
  1. Mengunduh & memverifikasi SHA-256 `mesa-advan-x1.zip` dari `https://github.com/ilfaraketik1/mesa-advan-x1/releases/download/advan-x1-latest` (URL dipatok langsung ke tag `advan-x1-latest` dan difilter hanya ke entri `mesa-advan-x1.zip`).
  2. Mengunduh & memverifikasi SHA-256 arsip serta 6 checksum library delta dari `ilfaraketik1/advan-x1-payload-r54` (input opsional: `r54_payload_tag`, default `r54p1-latest`).
  3. Menyiapkan biner `arm64-v8a` (`extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) serta mengompilasi (dengan cache) biner statis `e2fsck`, `resize2fs`, dan `tune2fs` memakai cross-compiler Bootlin `aarch64-musl`.
  4. Menjalankan `gradle --no-daemon assembleRelease` (JDK 17, Android SDK 35, Gradle 8.9).
  5. Menandatangani APK memakai secret **`SIGNING_KEY`** (Base64 keystore), **`KEY_STORE_PASSWORD`**, **`KEY_ALIAS`** (opsional), dan **`KEY_PASSWORD`** (opsional); jika `SIGNING_KEY` kosong, fallback ke debug keystore.
  6. Mengunggah artifact **`AX1-DRIVER-APK`** (`AX1-DRIVER.apk` + `SHA256SUMS.txt`).

### 2. Publish Public Release — [`.github/workflows/release-public.yml`](.github/workflows/release-public.yml)

Satu-satunya workflow yang menerbitkan **GitHub Release publik** (permission `contents: write`, `actions: read`):

- Berjalan otomatis saat `push` tag `v*` atau manual lewat **Actions → Publish Public Release (AX1 DRIVER) → Run workflow**.
- Mengunduh artifact `AX1-DRIVER-APK` dari run sukses terbaru `android-apk.yml` (atau `run_id` tertentu), memverifikasi `SHA256SUMS.txt`, dan memeriksa sertifikat APK jika `apksigner` tersedia.
- Menggunakan `fetch-depth: 0` dan membuat **deskripsi rilis otomatis** (`release-notes.md`) yang berisi:
  - Link unduhan langsung `AX1-DRIVER.apk` (beserta ukuran file) dan `SHA256SUMS.txt`.
  - Daftar lengkap **5 alat terintegrasi**.
  - **Changelog otomatis** dari riwayat commit sejak tag sebelumnya (atau 15 commit terbaru bila belum ada tag pembanding).
  - Detail build (target perangkat, SELinux, nomor run sumber, short commit SHA, SHA-256 APK).
  - **Catatan rilis tambahan** opsional dari input `notes`.
  - Kredit lengkap (termasuk `@Anomali1304`) dan catatan backup/verifikasi checksum.

Input manual pada `release-public.yml`: `release_tag` (default `latest`), `release_title` (default `AX1 DRIVER (Advan X1)`), `run_id` (opsional), `prerelease` (`false`), `make_latest` (`true`), dan `notes` (opsional).

## Endpoint API

| Method | Endpoint | Fungsi |
|---|---|---|
| `GET` | `/api/status` | Status manifest Mesa, daftar 5 library, checksum SHA-256, dan toolchain. |
| `POST` | `/api/payload/sync` | Unduh ulang `mesa-advan-x1.zip` (`advan-x1-latest`), verifikasi SHA-256, ekstrak ke `payload/vendor/`. |
| `POST` | `/api/patch` | Upload `vendor.img` (`multipart/form-data`) untuk patch Mesa, streaming log (`application/x-ndjson`). |
| `GET` | `/api/r54/status` | Status manifest delta `r54p1`, daftar 6 library, 24 properti EGL YUV, aturan `file_contexts.add`, dan toolchain. |
| `POST` | `/api/r54/payload/sync` | Unduh ulang `advan-x1-payload-r54p1-packaged.zip` (`r54p1-latest`), verifikasi SHA-256 arsip + 6 file delta, ekstrak ke `payload_r54/vendor/`. |
| `POST` | `/api/r54/patch` | Upload `vendor.img` (`multipart/form-data`) untuk patch Mali `r54p1` (+ opsi GPU spoof), streaming log (`application/x-ndjson`). |
| `GET` | `/api/download/:jobId` | Unduh file `vendor.img` hasil patch (Mesa maupun `r54p1`). |

> Catatan: **OC Panel (Hz)**, **Boot Logo Editor**, dan **DTB Editor** versi web diproses langsung di browser (client-side) tanpa mengunggah image ke server.

## Struktur Direktori

```text
.
├── .github/workflows/
│   ├── android-apk.yml              # Build APK + upload artifact AX1-DRIVER-APK
│   └── release-public.yml           # Publikasi GitHub Release + auto description/changelog
├── apk/                             # Proyek Android Kotlin + Jetpack Compose (com.driver.ax1)
│   └── app/src/main/java/com/
│       ├── driver/ax1/
│       │   ├── MainActivity.kt      # Shell 5-tab (Mesa, r54p1, OC Panel, Boot Logo, DTB)
│       │   └── core/
│       │       ├── Patcher.kt           # Pipeline patch Mesa (assets/vendor/)
│       │       ├── R54Patcher.kt        # Pipeline patch Mali r54p1 (assets/r54/vendor/)
│       │       ├── RefreshPatcher.kt    # Patcher refresh rate panel vendor_boot.img v4
│       │       ├── Ext4Support.kt       # Pipeline ext4 raw/compact (e2fsck, resize2fs, tune2fs)
│       │       └── PartitionDetector.kt # Deteksi otomatis header EROFS / ext4 / sparse
│       ├── splash/logo/             # Modul Boot Logo Editor (dari Anomali1304/The_Logo)
│       └── dtb/editor/              # Modul DTB Editor (dari Anomali1304/DTB_Editor)
├── bin/Linux/x86_64/                # Toolchain statis Linux x86_64 (erofs-utils & android-tools)
├── payload/                         # Payload Mesa Panfrost & PanVK (5 lib64)
├── payload_r54/                     # Payload delta Mali-G57 r54p1 (6 lib64 + manifest + prop + SELinux)
├── server/
│   ├── patcher.ts                   # Pipeline patch Mesa & helper EROFS/ext4 bersama
│   └── r54Patcher.ts                # Sync, verifikasi SHA-256 delta, GPU spoof, & patch r54p1
├── server.ts                        # Server Express + Vite middleware
└── src/
    ├── App.tsx                      # Shell AX1 DRIVER, navigasi 5-tab (#mesa/#r54/#refresh/#logo/#dtb)
    ├── R54PatcherPage.tsx           # Halaman Mali r54p1 Patcher + opsi GPU spoof
    ├── RefreshPatcherPage.tsx       # Halaman OC Panel (Hz)
    ├── refreshPatcher.ts            # Engine patch vendor_boot.img v4 (ICNL9922)
    ├── LogoEditorPage.tsx           # Halaman Boot Logo Editor (Web)
    ├── logoCodec.ts                 # Codec MTK logo.img (client-side zlib/BGRA/BGR/RGB565)
    ├── DtbEditorPage.tsx            # Halaman DTB Editor (Web)
    ├── dtbEngine.ts                 # Parser/repacker vendor_boot v3/v4, DT Table, FDT/DTS
    ├── shared.ts                    # Helper format & deteksi header vendor.img bersama
    ├── index.css
    └── main.tsx
```

## Kredit & Lisensi

**Special thanks:**
- **@jesterface12** (jester)
- **@ImNotFatherDwag** (Langit)
- **@Anomali1304** (Iya, ada apa?) — Tool Boot Logo & DTB Cluster

**Repositori & Komponen:**
- **Repository AX1 DRIVER**: [`ilfaraketik1/panfrost-advan-x1`](https://github.com/ilfaraketik1/panfrost-advan-x1) (berbasis MaliVK13Patcher)
- **Payload Mesa Panfrost & PanVK (Advan X1)**: [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1)
- **Payload Mali-G57 r54p1 (Advan X1)**: [`ilfaraketik1/advan-x1-payload-r54`](https://github.com/ilfaraketik1/advan-x1-payload-r54)
- **Tool Boot Logo (`logo.img`)**: [`Anomali1304/The_Logo`](https://github.com/Anomali1304/The_Logo)
- **Tool DTB Editor (`vendor_boot.img` / CPU Cluster)**: [`Anomali1304/DTB_Editor`](https://github.com/Anomali1304/DTB_Editor)
- **`extract.erofs`, `mkfs.erofs`**: [`sekaiacg/erofs-utils`](https://github.com/sekaiacg/erofs-utils) (GPL-2.0)
- **`simg2img`, `img2simg`, `mke2fs`, `e2fsdroid`**: [`nmeum/android-tools`](https://github.com/nmeum/android-tools) & e2fsprogs (GPL-2.0 / Apache-2.0)
- **Biner toolchain**: [`ColdWindScholar/MIO-KITCHEN-SOURCE`](https://github.com/ColdWindScholar/MIO-KITCHEN-SOURCE) (AGPL-3.0)

Lisensi proyek mengikuti [`LICENSE`](LICENSE) (AGPL-3.0).
