#!/system/bin/sh
# Advan X1 Mali-G57 r56p0-19eac0 (donor Samsung SM-A076B, base vc31)
# Supports upgrading from baseline r38p1 (stock) or r54p1 (overlay).

BASE_REV="r38p1"
AUTO_DISABLE_R54="false"

ui_print "- Advan X1 Mali-G57 r56p0-19eac0 (MT6789H, base vc31)"
ui_print "- Jalur upgrade: ${BASE_REV} -> r56p0-19eac0"
ui_print "- Donor: Samsung SM-A076B | Kernel target: 5.10.276 / kbase r32p1"
ui_print "- Boot-guard aktif: boot gagal 1x = modul otomatis nonaktif"

[ "$BOOTMODE" = true ] || abort "! Install dari aplikasi Magisk/KernelSU, bukan recovery"

PLATFORM="$(getprop ro.board.platform)"
[ "$PLATFORM" = "mt6789" ] || abort "! Perangkat tidak cocok: ro.board.platform=$PLATFORM (butuh mt6789)"

PRODUCT="$(getprop ro.product.vendor.name)"
if [ "$PRODUCT" != "ADVAN_X1" ] && [ -n "$PRODUCT" ]; then
  ui_print "! Catatan: ro.product.vendor.name=$PRODUCT (profil dioptimalkan untuk ADVAN_X1)"
fi

# Handle conflicting r54p1 / other GPU driver modules
for MOD_CONFLICT in advan_x1_mali_r54p1 rs4-mali-r54p1 rs4-mali-r56p0 mali_panfrost_vk13; do
  MOD_PATH="/data/adb/modules/$MOD_CONFLICT"
  if [ -d "$MOD_PATH" ] && [ ! -f "$MOD_PATH/disable" ]; then
    if [ "$AUTO_DISABLE_R54" = "true" ] && { [ "$MOD_CONFLICT" = "advan_x1_mali_r54p1" ] || [ "$MOD_CONFLICT" = "rs4-mali-r54p1" ]; }; then
      touch "$MOD_PATH/disable"
      ui_print "- Modul $MOD_CONFLICT otomatis dinonaktifkan untuk upgrade ke r56p0."
    else
      abort "! Modul konflik aktif: $MOD_CONFLICT. Nonaktifkan/hapus dulu, reboot, lalu install ulang."
    fi
  fi
done

# Detect active baseline library state on device
if [ -f /vendor/lib64/libr54shim.so ]; then
  ui_print "- Terdeteksi libr54shim.so (baseline r54p1) pada /vendor."
  if [ "$BASE_REV" = "r38p1" ]; then
    ui_print "! Catatan: Paket ini bertarget r38p1 -> r56p0, namun r54p1 terdeteksi aktif."
  fi
else
  ui_print "- Tidak ada libr54shim.so (diasumsikan baseline stock r38p1)."
fi

# Verify all 25 core vc31 files exist in module
F="lib64/egl/mt6789/libGLES_mali.so lib64/hw/mt6789/vulkan.mali.so lib64/libgpud.so lib64/libged.so lib64/mt6789/libmtk_mali_user.so lib64/vendor.mediatek.hardware.graphics-V1-ndk.so lib64/libr56shim.so lib64/hw/mapper.mediatek.so lib64/hw/mapper.donor.so lib64/hw/mt6789/android.hardware.graphics.mapper@4.0-impl-mediatek.so lib64/hw/mt6789/android.hardware.graphics.mapper@4.0-impl-rom.so lib64/hw/android.hardware.graphics.allocator-V2-mediatek.so lib64/arm.graphics-V5-ndk.so bin/hw/android.hardware.graphics.allocator-V2-service-mediatek bin/hw/android.hardware.graphics.allocator@4.0-service-mediatek bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.mt6789 bin/hw/mt6789/android.hardware.graphics.allocator@4.0-service-mediatek.hidl.mt6789 etc/mali_platform.config etc/vintf/manifest/manifest_allocator.xml etc/vintf/manifest/mapper.mediatek.xml etc/gralloc/cam.xml etc/gralloc/dpu.xml etc/gralloc/dpu_aeu.xml etc/gralloc/gpu.xml etc/gralloc/vpu.xml"
for f in $F; do
  [ -f "$MODPATH/system/vendor/$f" ] || abort "! File modul hilang: $f"
done

# Pre-flight check: r56p0 libgpud/allocator-V2/mapper.donor require common-V7-ndk.so
if [ -f "$MODPATH/system/vendor/lib64/android.hardware.graphics.common-V7-ndk.so" ]; then
  ui_print "- Bundled android.hardware.graphics.common-V7-ndk.so siap dipasang (same_process_hal_file)."
elif [ ! -f /vendor/lib64/android.hardware.graphics.common-V7-ndk.so ] && \
     [ ! -f /system/lib64/android.hardware.graphics.common-V7-ndk.so ]; then
  ui_print "! PERINGATAN: android.hardware.graphics.common-V7-ndk.so tidak ditemukan di /vendor atau /system!"
  ui_print "! libgpud.so, allocator-V2, dan mapper.donor.so membutuhkan common-V7-ndk.so."
  ui_print "! Boot-guard akan menonaktifkan modul otomatis bila gagal boot."
fi

# Pre-flight check: libGLES_mali.so r56p0 (donor Android 16) membutuhkan simbol libc++ LLVM 19+/21
# _ZNSt3__113__hash_memoryEPKvm. Jika /vendor/lib64/libc++.so ROM masih versi lama (Android 14),
# libMEOW gagal dlopen dan surfaceflinger SIGSEGV saat boot.
if grep -a -q '_ZNSt3__113__hash_memoryEPKvm' "$MODPATH/system/vendor/lib64/egl/mt6789/libGLES_mali.so" 2>/dev/null; then
  CXX_OK=0
  if [ -f "$MODPATH/system/vendor/lib64/libc++.so" ] && grep -a -q '_ZNSt3__113__hash_memoryEPKvm' "$MODPATH/system/vendor/lib64/libc++.so" 2>/dev/null; then
    CXX_OK=1
    ui_print "- Bundled libc++.so menyediakan _ZNSt3__113__hash_memoryEPKvm."
  elif grep -a -q '_ZNSt3__113__hash_memoryEPKvm' /vendor/lib64/libc++.so 2>/dev/null; then
    CXX_OK=1
  else
    for vlib in /apex/com.android.vndk.*/lib64/libc++.so; do
      if [ -f "$vlib" ] && grep -a -q '_ZNSt3__113__hash_memoryEPKvm' "$vlib" 2>/dev/null; then
        CXX_OK=1
        break
      fi
    done
  fi
  if [ "$CXX_OK" != 1 ]; then
    ui_print "! PERINGATAN KRITIS: _ZNSt3__113__hash_memoryEPKvm TIDAK ditemukan di /vendor/lib64/libc++.so!"
    ui_print "! libMEOW akan gagal memuat libGLES_mali.so dan surfaceflinger akan SIGSEGV."
    ui_print "! Solusi: aktifkan INCLUDE_LIBCXX=true atau set LIBCXX_PATH saat repack."
    ui_print "! post-fs-data.sh akan membatalkan overlay otomatis (fail-soft) agar perangkat tetap boot."
  fi
fi

# Pre-flight check: allocator-V2-mediatek.so & mapper.donor.so membutuhkan _ZN15BufferAllocatorD1Ev
if [ -f "$MODPATH/system/vendor/lib64/libdmabufheap.so" ] && grep -a -q '_ZN15BufferAllocatorD1Ev' "$MODPATH/system/vendor/lib64/libdmabufheap.so" 2>/dev/null; then
  ui_print "- Bundled libdmabufheap.so menyediakan _ZN15BufferAllocatorD1Ev/D2Ev."
elif ! grep -a -q '_ZN15BufferAllocatorD1Ev' /vendor/lib64/libdmabufheap.so 2>/dev/null; then
  ui_print "! PERINGATAN: _ZN15BufferAllocatorD1Ev tidak ditemukan di /vendor/lib64/libdmabufheap.so!"
  ui_print "! Aktifkan INCLUDE_LIBDMABUFHEAP=true saat repack agar allocator-V2 bisa berjalan."
fi

# Cek apakah KernelSU/KSU Next aktif dan deteksi duplikasi vendor.gralloc-4-0
if [ -x /data/adb/ksud ] || [ -x /data/adb/ksu/bin/ksud ]; then
  ui_print "- Terdeteksi KernelSU/KSU Next: sepolicy.rule + ksud sepolicy patch akan digunakan."
fi
GRALLOC_RC_COUNT=$(grep -l '^service vendor\.gralloc-4-0' /vendor/etc/init/*.rc 2>/dev/null | wc -l)
if [ "${GRALLOC_RC_COUNT:-0}" -gt 1 ]; then
  ui_print "! Catatan: terdeteksi $GRALLOC_RC_COUNT definisi 'service vendor.gralloc-4-0' di /vendor/etc/init/."
fi

# Verify all 5 required symlinks and their exact targets
# (Without same_process_hal_file on symlinks, tmpfs overlay causes AVC denials & bootloop)
SYMLINKS="lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so|mt6789/android.hardware.graphics.mapper@4.0-impl-mediatek.so lib64/hw/mt6789/android.hardware.graphics.allocator-V2-mediatek.so|../android.hardware.graphics.allocator-V2-mediatek.so lib64/hw/mt6789/mapper.mediatek.so|../mapper.mediatek.so lib64/hw/vulkan.mali.so|mt6789/vulkan.mali.so lib64/libmtk_mali_user.so|mt6789/libmtk_mali_user.so"
for pair in $SYMLINKS; do
  p=${pair%%|*}
  t=${pair#*|}
  [ -L "$MODPATH/system/vendor/$p" ] || abort "! Symlink modul hilang: $p"
  [ "$(readlink "$MODPATH/system/vendor/$p")" = "$t" ] || abort "! Target symlink salah: $p -> $(readlink "$MODPATH/system/vendor/$p") (harap $t)"
done

# Verify SHA256SUMS if present
if [ -f "$MODPATH/SHA256SUMS" ]; then
  ui_print "- Memverifikasi integritas SHA-256..."
  (cd "$MODPATH/system" && sha256sum -c ../SHA256SUMS >/dev/null 2>&1) || abort "! Verifikasi SHA-256 gagal: arsip modul rusak"
fi

set_perm_recursive "$MODPATH/system" 0 0 0755 0644

# Mirror real directory SELinux contexts from /vendor so overlays never mask directory labels
for d in \
  system/vendor \
  system/vendor/lib64 \
  system/vendor/lib64/egl \
  system/vendor/lib64/egl/mt6789 \
  system/vendor/lib64/hw \
  system/vendor/lib64/hw/mt6789 \
  system/vendor/lib64/mt6789 \
  system/vendor/etc \
  system/vendor/etc/gralloc \
  system/vendor/etc/vintf \
  system/vendor/etc/vintf/manifest \
  system/vendor/bin \
  system/vendor/bin/hw \
  system/vendor/bin/hw/mt6789; do
  [ -d "$MODPATH/$d" ] || continue
  real="/${d#system/}"
  c=$(ls -Zd "$real" 2>/dev/null | awk '{print $1}')
  case "$c" in
    u:object_r:*) chcon "$c" "$MODPATH/$d" 2>/dev/null ;;
    *) chcon u:object_r:vendor_file:s0 "$MODPATH/$d" 2>/dev/null ;;
  esac
done

# Apply exact file labels for enforcing SELinux
if [ -d "$MODPATH/system/vendor/bin" ]; then
  find "$MODPATH/system/vendor/bin" -type f -exec chmod 0755 {} + -exec chcon u:object_r:hal_graphics_allocator_default_exec:s0 {} + 2>/dev/null || true
fi
if [ -d "$MODPATH/system/vendor/etc" ]; then
  find "$MODPATH/system/vendor/etc" -type f -exec chmod 0644 {} + -exec chcon u:object_r:vendor_configs_file:s0 {} + 2>/dev/null || true
fi
if [ -f "$MODPATH/system/vendor/etc/selinux/vendor_file_contexts" ]; then
  chcon u:object_r:file_contexts_file:s0 "$MODPATH/system/vendor/etc/selinux/vendor_file_contexts" 2>/dev/null || true
fi
if [ -d "$MODPATH/system/vendor/lib64" ]; then
  find "$MODPATH/system/vendor/lib64" -type f -name '*.so' -exec chmod 0644 {} + -exec chcon u:object_r:same_process_hal_file:s0 {} + 2>/dev/null || true
fi

# Label all 5 symlinks without following targets (chcon -h)
for pair in $SYMLINKS; do
  p=${pair%%|*}
  chcon -h u:object_r:same_process_hal_file:s0 "$MODPATH/system/vendor/$p" 2>/dev/null || true
done

# Keep ZygiskNext denylist policy as just_umount if installed
if [ -x /data/adb/modules/zygisksu/bin/zygiskd ]; then
  /data/adb/modules/zygisksu/bin/zygiskd enforce-denylist just_umount >/dev/null 2>&1 && \
    ui_print "- ZygiskNext denylist policy: just_umount (denylist default tetap)"
fi

ui_print "- Stack vc31: wrapper HIDL ROM + AIDL donor + shim mapper translasi handle + overlay vendor/lib64"
ui_print "- Selesai. Reboot untuk mengaktifkan Mali r56p0-19eac0."
ui_print "- Rollback manual: matikan/hapus modul ini di Magisk/KernelSU lalu reboot."
