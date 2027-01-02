# My X1 (`com.mine.AX1`)

Aplikasi **Web (Node.js + Express + React)** dan **Android APK (Kotlin + Jetpack Compose)** serba-lengkap untuk memodifikasi image partisi **Advan X1** (MediaTek MT6789H / Mali-G57 MC2 `r0p1`, `arm64-v8a`) dengan **5 alat terintegrasi** dalam satu aplikasi:

1. **Mesa Panfrost & PanVK (`#mesa`)** — menyisipkan 5 library Mesa OpenGL ES & Vulkan dari [`ilfaraketik1/mesa-advan-x1`](https://github.com/ilfaraketik1/mesa-advan-x1) (`advan-x1-latest`) ke `vendor.img`.
2. **Mali-G57 r56p0 Patcher (`#r54`)** — upgrade stack grafis Mali `r38p1 → r56p0-19eac0` **vc31** (donor `Samsung SM-A076B`: **28 file** — 24 baru + 4 diubah — **+ 5 symlink**, termasuk `libc++.so` & `libdmabufheap.so` patched, `etc/gralloc/cam.xml` patched `FORMAT_RGB16=WO`, 2 properti platform Mali + 12 YUV bucket EGL + 8 properti GPU profiler, aturan SELinux `file_contexts.add` & `sepolicy.rule`) dari [`ilfaraketik1/r56p0-payload`](https://github.com/ilfaraketik1/r56p0-payload) (`payload-r56p0-latest`).
3. **OC Panel (Hz) (`#refresh`)** — patch refresh rate panel ICNL9922 (BOE678) pada `vendor_boot.img` v4 dengan deteksi otomatis **kernel 5.10** (5–165 Hz) & **6.18** (1–240 Hz), mode 3/4/5 slot.
4. **Boot Logo Editor (`#logo`)** — inspect, ganti gambar, ekspor PNG, dan rebuild `logo.img` MediaTek (magic `0x58881688`), diintegrasikan dari [`Anomali1304/The_Logo`](https://github.com/Anomali1304/The_Logo).
5. **DTB Editor (`#dtb`)** — edit topologi cluster CPU, slot CSRAM, kapasitas EAS, dan DTS pada `vendor_boot.img` v3/v4 MT6789, diintegrasikan dari [`Anomali1304/DTB_Editor`](https://github.com/Anomali1304/DTB_Editor).

Tool ini **tidak** mem-flash otomatis ke perangkat — seluruh hasil patch diunduh/disimpan lalu di-flash manual melalui **fastboot** atau **recovery**.

## Unduhan APK

Build terbaru **My X1** (`com.mine.AX1`, `arm64-v8a`) dipublikasikan ke **GitHub Releases** melalui workflow publikasi terpisah:

- **Download APK**: [`my-X1.apk`](https://github.com/ilfaraketik1/panfrost-advan-x1/releases/latest/download/my-X1.apk)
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
| SELinux Policy (r56p0) | `202504` (`genfs_labels_version: 202504`) |
| Konteks SELinux HAL / Exec / Config | `same_process_hal_file:s0`, `hal_graphics_allocator_default_exec:s0`, `vendor_configs_file:s0` |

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

### 2. Mali-G57 r56p0 Patcher (`#r54`)

Diambil dari rilis [`ilfaraketik1/r56p0-payload`](https://github.com/ilfaraketik1/r56p0-payload/releases/tag/payload-r56p0-latest) (`payload-r56p0-latest`, `r56p0-19eac0` **vc31** dari donor `Samsung SM-A076B`) berisi **28 file regular + 5 symlink** (`arm64-v8a`), diverifikasi SHA-256 arsip `advan-x1-payload-r38-to-r56p0-packaged.zip` **dan** seluruh 28 file terhadap `advan-x1-manifest-r56p0.txt`:

- **Ditambahkan (24)**: `libr56shim.so`, `libged.so`, `mt6789/libmtk_mali_user.so`, `vendor.mediatek.hardware.graphics-V1-ndk.so`, `arm.graphics-V5-ndk.so`, `android.hardware.graphics.common-V7-ndk.so`, `libc++.so` *(patched `_ZNSt3__113__hash_memoryEPKvm`)*, `libdmabufheap.so` *(patched `_ZN15BufferAllocatorD1Ev/D2Ev`)*, `hw/android.hardware.graphics.allocator-V2-mediatek.so`, `hw/mapper.donor.so`, `hw/mapper.mediatek.so`, `hw/mt6789/android.hardware.graphics.mapper@4.0-impl-rom.so`, 4 binary `bin/hw/*` (`0755`, termasuk wrapper `allocator@4.0-service-mediatek.hidl.mt6789`), serta 8 file `etc/` (`mali_platform.config`, `vintf/manifest/*`, `gralloc/*.xml`).
- **Diubah (4)**: `lib64/egl/mt6789/libGLES_mali.so` (52.03 MB), `lib64/hw/mt6789/vulkan.mali.so`, `lib64/libgpud.so`, `lib64/hw/mt6789/android.hardware.graphics.mapper@4.0-impl-mediatek.so`.
- **Symlink (5)**: `lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so`, `lib64/hw/mt6789/android.hardware.graphics.allocator-V2-mediatek.so`, `lib64/hw/mt6789/mapper.mediatek.so`, `lib64/hw/vulkan.mali.so`, `lib64/libmtk_mali_user.so`.
- **Properti sistem (`system.prop` / `egl-yuv-buckets.prop`)**: 2 properti platform Mali + 12 YUV bucket EGL (24 properti `ro.vendor.arm.egl.configs.*`) + 8 properti GPU profiler (`graphics.gpu.profiler.*`) = **34 properti**.
- **SELinux (`file_contexts.add` + `sepolicy.rule`)**: menambahkan aturan `u:object_r:same_process_hal_file:s0` (`lib64/`), `u:object_r:hal_graphics_allocator_default_exec:s0` (`bin/hw/`), dan `u:object_r:vendor_configs_file:s0` (`etc/`).
- **Mode Spoof GPU (`libGLES_mali.so` r56p0)**: mendukung 3 mode — **Mali-G57 MC2 (Default)**, **Mali-G720 MC8** (`g720`), dan **Mali-G925-Immortalis MC12** (`g925`) — melalui patch biner in-place terverifikasi SHA-256 (hanya mengubah string nama GPU dan metadata header ELF).

Opsi patch tambahan r56p0:
- Tambahkan 34 properti platform Mali, 12 YUV bucket EGL & GPU profiler ke `vendor/build.prop`
- Tambahkan aturan SELinux `file_contexts.add` & pastikan izin eksekusi `0755` pada `bin/hw/*`
- Verifikasi SHA-256 seluruh 28 file payload sebelum menyalin
- Pastikan properti loader stok Mali (`ro.hardware.egl=meow`, `ro.hardware.vulkan=mali`, `ro.hardware.gralloc=common`) — opsional

### 3. OC Panel (Hz) (`#refresh`)

Patch refresh rate panel **ICNL9922 (BOE678)** langsung di dalam `vendor_boot.img` v4 (baik di browser maupun di Android APK):
- Deteksi otomatis **kernel 5.10** (`237904` byte, 5–165 Hz) dan **kernel 6.18** (`230032` byte, 1–240 Hz).
- Mendukung mode **3, 4, atau 5 slot** dengan preset siap pakai (termasuk `60 / 120 / 165 Hz` dan `30 / 60 / 90 / 120 / 165 Hz`).
- Pemilihan refresh rate boot default (`auto` atau slot spesifik).

### 4. Boot Logo Editor (`#logo`)

Diintegrasikan dari [`Anomali1304/The_Logo`](https://github.com/Anomali1304/The_Logo) (kredit: **@Anomali1304 (Iya, ada apa?)**):
- Membaca, mem-preview, mengekspor PNG, mengganti gambar, dan mem-build ulang `logo.img` MediaTek (`0x58881688`).
- Versi Web berjalan penuh di client-side (`src/logoCodec.ts` memakai `CompressionStream`/`DecompressionStream("deflate")`, decode/encode BGRA/BGR/RGB565_LE + verifikasi SHA-256 pasca-rebuild).
- Versi Android memakai modul Kotlin/Compose `com.splash.logo` yang terintegrasi langsung ke shell tab **My X1**.

### 5. DTB Editor (`#dtb`)

Diintegrasikan dari [`Anomali1304/DTB_Editor`](https://github.com/Anomali1304/DTB_Editor) (kredit: **@Anomali1304 (Iya, ada apa?)**):
- Parsing dan repack `vendor_boot.img` v3/v4, Android DT Table, dan binary FDT/DTS pada platform MT6789.
- Pengaturan topologi cluster CPU (`6+2`, `4+4`, `4+2+2`, `1+2+5`, quad), slot CSRAM, serta auto-tune kapasitas EAS.
- Versi Web berjalan penuh di client-side (`src/dtbEngine.ts`), versi Android memakai modul Kotlin/Compose `com.dtb.editor`.

## Fitur Utama

- **5 halaman terpisah** dengan navigasi tab horizontal yang dapat di-scroll (**Mesa Panfrost**, **Mali r56p0**, **OC Panel (Hz)**, **Boot Logo**, **DTB Editor**; hash URL `#mesa`, `#r54`, `#refresh`, `#logo`, `#dtb`).
- **Deteksi otomatis format `vendor.img`** (`sparse`, raw `EROFS`, raw `ext4`) di Web maupun APK (`PartitionDetector.kt`).
- **Repack EROFS & ext4 lengkap**:
  - Web: toolchain statis Linux `x86_64` di `bin/Linux/x86_64/` (`simg2img`, `extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) + `debugfs` sistem untuk input `ext4`.
  - Android APK: toolchain `arm64-v8a` (`extract.erofs`, `mkfs.erofs`, `mke2fs`, `e2fsdroid`, `img2simg`) + biner statis musl `e2fsck`, `resize2fs`, dan `tune2fs` untuk pipeline `ext4` (`none` / `compact`).
- **Opsi repack EROFS lanjutan**: kompresi (`lz4`, `lz4hc`, `lzma`, `deflate`, `zstd`), level `0–9`, dan fixed UTC timestamp.
- **Inspektor payload & sync**: pencarian/filter `Semua / Baru / Diubah` pada 28 file payload `r56p0` vc31, daftar 34 properti platform, EGL YUV & GPU profiler, serta tombol **Sync dari GitHub**.
- **Tema Material 3 / Dark / Light**, streaming log real-time (`application/x-ndjson`), dan tautan unduh langsung.

## Cara Flashing

> **PERINGATAN:** Memodifikasi partisi `vendor`, `vendor_boot`, atau `logo` dapat menyebabkan bootloop atau brick. Selalu simpan backup **`vendor.img`**, **`vendor_boot.img`**, **`logo.img`**, dan **`vbmeta.img`** stok sebelum flashing.

Pastikan **bootloader terbuka (unlocked)** dan verity/verification pada `vbmeta` dinonaktifkan terlebih dahulu. Nonaktifkan juga modul GPU yang bentrok (misalnya `mali_panfrost_vk13`) sebelum boot dengan Mali `r56p0`.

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

## Endpoint API

| Method | Endpoint | Fungsi |
|---|---|---|
| `GET` | `/api/status` | Status manifest Mesa, daftar 5 library, checksum SHA-256, dan toolchain. |
| `POST` | `/api/payload/sync` | Unduh ulang `mesa-advan-x1.zip` (`advan-x1-latest`), verifikasi SHA-256, ekstrak ke `payload/vendor/`. |
| `POST` | `/api/patch` | Upload `vendor.img` (`multipart/form-data`) untuk patch Mesa, streaming log (`application/x-ndjson`). |
| `GET` | `/api/r54/status` | Status manifest `r56p0` vc31, daftar 28 file + 5 symlink, 34 properti platform/EGL YUV/profiler, aturan `file_contexts.add`, dan toolchain. |
| `POST` | `/api/r54/payload/sync` | Unduh ulang `advan-x1-payload-r38-to-r56p0-packaged.zip` (`payload-r56p0-latest`), verifikasi SHA-256 arsip + 28 file, ekstrak ke `payload_r54/vendor/`. |
| `POST` | `/api/r54/patch` | Upload `vendor.img` (`multipart/form-data`) untuk patch Mali `r56p0` vc31, streaming log (`application/x-ndjson`). |
| `GET` | `/api/download/:jobId` | Unduh file `vendor.img` hasil patch (Mesa maupun `r56p0`). |

> Catatan: **OC Panel (Hz)**, **Boot Logo Editor**, dan **DTB Editor** versi web diproses langsung di browser (client-side) tanpa mengunggah image ke server.

## Struktur Direktori

```text
.
├── .github/workflows/
│   ├── android-apk.yml              # Build APK + upload artifact my-X1-APK
│   └── release-public.yml           # Publikasi GitHub Release + auto description/changelog
├── apk/                             # Proyek Android Kotlin + Jetpack Compose (applicationId: com.mine.AX1)
│   └── app/src/main/java/com/
│       ├── driver/ax1/
│       │   ├── MainActivity.kt      # Shell 5-tab (Mesa, r56p0, OC Panel, Boot Logo, DTB)
│       │   └── core/
│       │       ├── Patcher.kt           # Pipeline patch Mesa (assets/vendor/)
│       │       ├── R54Patcher.kt        # Pipeline patch Mali r56p0 vc31 (assets/r54/vendor/)
│       │       ├── RefreshPatcher.kt    # Patcher refresh rate panel vendor_boot.img v4
│       │       ├── Ext4Support.kt       # Pipeline ext4 raw/compact (e2fsck, resize2fs, tune2fs)
│       │       └── PartitionDetector.kt # Deteksi otomatis header EROFS / ext4 / sparse
│       ├── splash/logo/             # Modul Boot Logo Editor (dari Anomali1304/The_Logo)
│       └── dtb/editor/              # Modul DTB Editor (dari Anomali1304/DTB_Editor)
├── bin/Linux/x86_64/                # Toolchain statis Linux x86_64 (erofs-utils & android-tools)
├── payload/                         # Payload Mesa Panfrost & PanVK (5 lib64)
├── payload_r54/                     # Payload Mali-G57 r56p0 vc31 (28 file + 5 symlink + manifest + prop + SELinux)
├── server/
│   ├── patcher.ts                   # Pipeline patch Mesa & helper EROFS/ext4 bersama
│   └── r54Patcher.ts                # Sync, verifikasi SHA-256 r56p0 vc31, & patch Mali r56p0
├── server.ts                        # Server Express + Vite middleware
└── src/
    ├── App.tsx                      # Shell AX1 DRIVER, navigasi 5-tab (#mesa/#r54/#refresh/#logo/#dtb)
    ├── R54PatcherPage.tsx           # Halaman Mali r56p0 vc31 Patcher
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
- **Payload Mali-G57 r56p0 (Advan X1)**: [`ilfaraketik1/r56p0-payload`](https://github.com/ilfaraketik1/r56p0-payload)
- **Tool Boot Logo (`logo.img`)**: [`Anomali1304/The_Logo`](https://github.com/Anomali1304/The_Logo)
- **Tool DTB Editor (`vendor_boot.img` / CPU Cluster)**: [`Anomali1304/DTB_Editor`](https://github.com/Anomali1304/DTB_Editor)
- **`extract.erofs`, `mkfs.erofs`**: [`sekaiacg/erofs-utils`](https://github.com/sekaiacg/erofs-utils) (GPL-2.0)
- **`simg2img`, `img2simg`, `mke2fs`, `e2fsdroid`**: [`nmeum/android-tools`](https://github.com/nmeum/android-tools) & e2fsprogs (GPL-2.0 / Apache-2.0)
- **Biner toolchain**: [`ColdWindScholar/MIO-KITCHEN-SOURCE`](https://github.com/ColdWindScholar/MIO-KITCHEN-SOURCE) (AGPL-3.0)

Lisensi proyek mengikuti [`LICENSE`](LICENSE) (AGPL-3.0).
