#!/usr/bin/env bash
# 打包 Magisk 模块（把守护进程 APK 一并塞进 zip）
#
# 用法:
#   ./build_module.sh <AudioEQ apk 路径> [输出 zip 路径]
# 示例:
#   ./build_module.sh ../app/app/build/outputs/apk/release/app-release.apk dist/AudioEQ-Magisk-v2.6.zip
#
# 说明: 守护进程类 com.audioeq.EqDaemon 就编译在客户端 APK 里，
#       所以直接把客户端 APK 重命名成 AudioEQ-daemon-vN.apk 放进模块即可。
set -e

HERE="$(cd "$(dirname "$0")" && pwd)"
APK="${1:?用法: $0 <AudioEQ apk 路径> [输出 zip 路径]}"
[ -f "$APK" ] || { echo "找不到 APK: $APK" >&2; exit 1; }

VER="$(sed -n 's/^version=//p' "$HERE/magisk/module.prop")"
OUT="${2:-$HERE/dist/AudioEQ-Magisk-${VER}.zip}"
DAEMON_NAME="AudioEQ-daemon-v5.apk"

STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT

mkdir -p "$STAGE/META-INF/com/google/android"
cp "$HERE/magisk/module.prop" "$HERE/magisk"/*.sh "$STAGE/"
cp "$APK" "$STAGE/$DAEMON_NAME"
chmod 755 "$STAGE"/*.sh

# Magisk 模块安装脚本
cat > "$STAGE/META-INF/com/google/android/update-binary" <<'EOS'
#!/sbin/sh
umask 022
OUTFD=$2
ZIPFILE=$3
mount /data 2>/dev/null
. /data/adb/magisk/util_functions.sh
install_module
exit 0
EOS
printf '#MAGISK\n' > "$STAGE/META-INF/com/google/android/updater-script"
chmod 755 "$STAGE/META-INF/com/google/android/update-binary"

mkdir -p "$(dirname "$OUT")"
python - "$STAGE" "$OUT" <<'PY'
import os, sys, zipfile

src, out = sys.argv[1], sys.argv[2]
if os.path.exists(out):
    os.remove(out)
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(src):
        for f in sorted(files):
            full = os.path.join(base, f)
            z.write(full, os.path.relpath(full, src))
print("模块 zip 已生成:", out)
PY
ls -lh "$OUT"
