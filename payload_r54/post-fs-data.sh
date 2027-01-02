#!/system/bin/sh
MODDIR="${0%/*}"
LOG="$MODDIR/boot-guard.log"

log_bg() {
  echo "[$(date '+%F %T' 2>/dev/null || echo boot)] $*" >> "$LOG" 2>/dev/null || true
}

# Re-apply SELinux labels on module files & symlinks sebelum overlay/surfaceflinger aktif
if [ -d "$MODDIR/system/vendor" ]; then
  chown -R 0:0 "$MODDIR/system/vendor" 2>/dev/null || true
  find "$MODDIR/system/vendor" -type d -exec chmod 0755 {} + 2>/dev/null || true
  find "$MODDIR/system/vendor" -type f -name '*.so' -exec chmod 0644 {} + -exec chcon u:object_r:same_process_hal_file:s0 {} + 2>/dev/null || true
  find "$MODDIR/system/vendor" -type l -exec chcon -h u:object_r:same_process_hal_file:s0 {} + 2>/dev/null || true
  if [ -d "$MODDIR/system/vendor/bin" ]; then
    find "$MODDIR/system/vendor/bin" -type f -exec chmod 0755 {} + -exec chcon u:object_r:hal_graphics_allocator_default_exec:s0 {} + 2>/dev/null || true
  fi
  if [ -d "$MODDIR/system/vendor/etc" ]; then
    find "$MODDIR/system/vendor/etc" -type f -exec chmod 0644 {} + -exec chcon u:object_r:vendor_configs_file:s0 {} + 2>/dev/null || true
  fi
  if [ -f "$MODDIR/system/vendor/etc/selinux/vendor_file_contexts" ]; then
    chcon u:object_r:file_contexts_file:s0 "$MODDIR/system/vendor/etc/selinux/vendor_file_contexts" 2>/dev/null || true
  fi
fi

# Sepolicy live: dukung Magisk (magiskpolicy) DAN KernelSU/KSU Next (ksud) DAN APatch (apd)
# agar rule execute_no_trans aktif pada allocator-V2-service-mediatek dan allocator@4.0 hidl.
RULE="allow hal_graphics_allocator_default hal_graphics_allocator_default_exec file execute_no_trans"
apply_live_sepolicy() {
  MP=$(command -v magiskpolicy 2>/dev/null)
  if [ -z "$MP" ] && [ -x /data/adb/magisk/magiskpolicy ]; then
    MP=/data/adb/magisk/magiskpolicy
  fi
  if [ -n "$MP" ] && [ -x "$MP" ]; then
    "$MP" --live "$RULE" >/dev/null 2>&1 && { log_bg "sepolicy ok via magiskpolicy"; return 0; }
  fi
  for KSUD in "$(command -v ksud 2>/dev/null)" /data/adb/ksud /data/adb/ksu/bin/ksud; do
    if [ -n "$KSUD" ] && [ -x "$KSUD" ]; then
      "$KSUD" sepolicy patch "$RULE" >/dev/null 2>&1 && { log_bg "sepolicy ok via $KSUD"; return 0; }
    fi
  done
  if [ -x /data/adb/apd ]; then
    /data/adb/apd sepolicy patch "$RULE" >/dev/null 2>&1 && { log_bg "sepolicy ok via apd"; return 0; }
  fi
  log_bg "WARN: tidak menemukan magiskpolicy/ksud/apd untuk patch execute_no_trans"
  return 1
}
apply_live_sepolicy || true

# Pre-flight linker check: hindari SIGSEGV surfaceflinger akibat simbol hilang di vendor libc++.so
# (contoh log Advan X1: cannot locate symbol "_ZNSt3__113__hash_memoryEPKvm" di libGLES_mali.so)
has_symbol() {
  sym="$1"
  file="$2"
  [ -f "$file" ] && grep -a -q "$sym" "$file" 2>/dev/null
}

check_runtime_deps() {
  SYM="_ZNSt3__113__hash_memoryEPKvm"
  SYM_OK=0
  if has_symbol "$SYM" "$MODDIR/system/vendor/lib64/libc++.so"; then
    SYM_OK=1
  elif has_symbol "$SYM" /vendor/lib64/libc++.so; then
    SYM_OK=1
  else
    for vlib in /apex/com.android.vndk.*/lib64/libc++.so; do
      if has_symbol "$SYM" "$vlib"; then
        SYM_OK=1
        break
      fi
    done
  fi
  if [ "$SYM_OK" != 1 ]; then
    MALI_SO="$MODDIR/system/vendor/lib64/egl/mt6789/libGLES_mali.so"
    if [ -f "$MALI_SO" ] && has_symbol "$SYM" "$MALI_SO"; then
      log_bg "ABORT overlay: $SYM tidak ditemukan di vendor/module libc++.so (cegah surfaceflinger SIGSEGV)"
      return 1
    fi
  fi

  if [ ! -f "$MODDIR/system/vendor/lib64/android.hardware.graphics.common-V7-ndk.so" ] && \
     [ ! -f /vendor/lib64/android.hardware.graphics.common-V7-ndk.so ] && \
     [ ! -f /system/lib64/android.hardware.graphics.common-V7-ndk.so ]; then
    log_bg "ABORT overlay: android.hardware.graphics.common-V7-ndk.so hilang"
    return 1
  fi

  DTOR_SYM="_ZN15BufferAllocatorD1Ev"
  if ! has_symbol "$DTOR_SYM" "$MODDIR/system/vendor/lib64/libdmabufheap.so" && \
     ! has_symbol "$DTOR_SYM" /vendor/lib64/libdmabufheap.so; then
    log_bg "WARN: $DTOR_SYM tidak ditemukan di vendor/module libdmabufheap.so"
  fi
  return 0
}

# Overlay tmpfs read-only untuk /vendor/lib64 (vc31):
# Label direktori meniru /vendor/lib64 asli, seluruh file reguler DAN 5 symlink diberi
# label same_process_hal_file (chcon -h untuk symlink agar tidak tetap tmpfs lnk_file).
# Verifikasi readback sentinel sebelum & sesudah mount; gagal = rollback otomatis (fail-soft).
SP=u:object_r:same_process_hal_file:s0
label_of() { ls -Zd "$1" 2>/dev/null | awk '{print $1}'; }
check_label() {
  got=$(label_of "$1")
  [ "$got" = "$2" ]
}

overlay_lib64() {
  if ! check_runtime_deps; then
    return 1
  fi

  OV=/dev/r56ov
  mkdir -p "$OV" 2>/dev/null || return 1
  if ! mount -t tmpfs -o size=96m,mode=0755,nosuid,nodev tmpfs "$OV" 2>/dev/null; then
    log_bg "WARN: gagal mount tmpfs $OV"
    return 1
  fi
  mkdir -p "$OV/upper" "$OV/work"
  if ! cp -a "$MODDIR/system/vendor/lib64/." "$OV/upper/" 2>/dev/null; then
    umount "$OV" 2>/dev/null
    log_bg "WARN: gagal salin lib64 ke $OV/upper"
    return 1
  fi

  C_ROOT=""; C_HW=""; LAB_OK=1
  for d in . egl egl/mt6789 hw hw/mt6789 mt6789; do
    c=$(label_of "/vendor/lib64/$d")
    case "$d" in .) C_ROOT=$c ;; hw) C_HW=$c ;; esac
    case "$c" in
      u:object_r:*) chcon "$c" "$OV/upper/$d" 2>/dev/null || LAB_OK=0 ;;
      *) LAB_OK=0 ;;
    esac
  done

  find "$OV/upper" -type f -exec chcon "$SP" {} + 2>/dev/null
  find "$OV/upper" -type l -exec chcon -h "$SP" {} + 2>/dev/null
  chmod 0755 "$OV/upper" "$OV/work" 2>/dev/null

  # Readback sentinel sebelum mount
  [ -L "$OV/upper/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so" ] || LAB_OK=0
  [ -L "$OV/upper/hw/mt6789/android.hardware.graphics.allocator-V2-mediatek.so" ] || LAB_OK=0
  [ -L "$OV/upper/hw/mt6789/mapper.mediatek.so" ] || LAB_OK=0
  [ -L "$OV/upper/hw/vulkan.mali.so" ] || LAB_OK=0
  [ -L "$OV/upper/libmtk_mali_user.so" ] || LAB_OK=0
  check_label "$OV/upper" "$C_ROOT" || LAB_OK=0
  check_label "$OV/upper/hw" "$C_HW" || LAB_OK=0
  check_label "$OV/upper/hw/mapper.mediatek.so" "$SP" || LAB_OK=0
  check_label "$OV/upper/hw/mapper.donor.so" "$SP" || LAB_OK=0
  check_label "$OV/upper/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so" "$SP" || LAB_OK=0
  check_label "$OV/upper/libmtk_mali_user.so" "$SP" || LAB_OK=0
  check_label "$OV/upper/egl/mt6789/libGLES_mali.so" "$SP" || LAB_OK=0
  if [ -f "$OV/upper/libc++.so" ]; then
    check_label "$OV/upper/libc++.so" "$SP" || LAB_OK=0
  fi
  if [ -f "$OV/upper/libdmabufheap.so" ]; then
    check_label "$OV/upper/libdmabufheap.so" "$SP" || LAB_OK=0
  fi
  if [ "$LAB_OK" != 1 ]; then
    umount "$OV" 2>/dev/null
    log_bg "ABORT overlay: sentinel label/symlink sebelum mount gagal"
    return 1
  fi

  if ! mount -t overlay overlay -o "ro,nosuid,nodev,lowerdir=$OV/upper:/vendor/lib64" /vendor/lib64 2>/dev/null; then
    if ! mount -t overlay overlay -o "ro,nosuid,nodev,index=off,metacopy=off,redirect_dir=off,lowerdir=/vendor/lib64,upperdir=$OV/upper,workdir=$OV/work" /vendor/lib64 2>/dev/null; then
      umount "$OV" 2>/dev/null
      log_bg "ABORT overlay: gagal mount overlay /vendor/lib64"
      return 1
    fi
  fi

  # Verifikasi merged sesudah mount
  VER_OK=1
  [ -r /vendor/lib64/hw/mapper.mediatek.so ] || VER_OK=0
  [ -r /vendor/lib64/hw/mapper.donor.so ] || VER_OK=0
  if ! { [ -L /vendor/lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so ] && \
         [ -e /vendor/lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so ] && \
         [ -r /vendor/lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so ]; }; then
    VER_OK=0
  fi
  check_label /vendor/lib64 "$C_ROOT" || VER_OK=0
  check_label /vendor/lib64/hw "$C_HW" || VER_OK=0
  check_label /vendor/lib64/hw/mapper.mediatek.so "$SP" || VER_OK=0
  check_label /vendor/lib64/hw/mapper.donor.so "$SP" || VER_OK=0
  check_label /vendor/lib64/hw/android.hardware.graphics.mapper@4.0-impl-mediatek.so "$SP" || VER_OK=0
  check_label /vendor/lib64/libmtk_mali_user.so "$SP" || VER_OK=0
  check_label /vendor/lib64/egl/mt6789/libGLES_mali.so "$SP" || VER_OK=0
  if [ "$VER_OK" != 1 ]; then
    umount /vendor/lib64 2>/dev/null
    umount "$OV" 2>/dev/null
    log_bg "ABORT overlay: verifikasi sentinel sesudah mount gagal, rollback dilakukan"
    return 1
  fi
  log_bg "OK: overlay /vendor/lib64 aktif"
  return 0
}

# Boot-guard: marker dipasang SEBELUM overlay agar gagal boot akibat overlay
# tetap terdeteksi pada boot berikutnya dan modul dinonaktifkan otomatis.
if [ -f "$MODDIR/.boot-pending" ]; then
  log_bg "BOOT-GUARD: .boot-pending terdeteksi dari boot gagal sebelumnya -> modul dinonaktifkan"
  touch "$MODDIR/disable"
  rm -f "$MODDIR/.boot-pending"
  exit 0
fi

if touch "$MODDIR/.boot-pending" 2>/dev/null; then
  [ -f "$MODDIR/disable" ] || overlay_lib64 || true
fi
