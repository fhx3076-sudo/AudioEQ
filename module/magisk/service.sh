#!/system/bin/sh
# 开机 late_start 阶段：以 root 身份拉起全局音频效果守护进程
MODDIR=${0%/*}
[ -f "$MODDIR/disable" ] && exit 0

APK=$(ls "$MODDIR"/AudioEQ-daemon*.apk 2>/dev/null | head -n 1)
LOGDIR=/data/adb/audioeq
CONF_DIR=/data/data/com.audioeq/files
mkdir -p "$LOGDIR"

[ -n "$APK" ] && [ -f "$APK" ] || { echo "daemon apk 缺失" >> "$LOGDIR/service.log"; exit 1; }

# 等用户数据分区就绪（App 装过才会有这个目录）
n=0
while [ ! -d /data/data/com.audioeq ] && [ $n -lt 90 ]; do
    sleep 2
    n=$((n + 1))
done
mkdir -p "$CONF_DIR" 2>/dev/null
chmod 771 /data/data/com.audioeq 2>/dev/null

start_daemon() {
    pgrep -f com.audioeq.EqDaemon >/dev/null 2>&1 && pkill -f com.audioeq.EqDaemon
    sleep 1
    CLASSPATH="$APK" app_process /system/bin com.audioeq.EqDaemon "$CONF_DIR" >/dev/null 2>&1 &
    echo "$(date) started pid=$!" >> "$LOGDIR/service.log"
}

start_daemon
sleep 4
echo "$(date) daemon: $(pgrep -f com.audioeq.EqDaemon | tr '\n' ' ')" >> "$LOGDIR/service.log"

# 看门狗：进程意外退出时自动重启
while true; do
    sleep 30
    if ! pgrep -f com.audioeq.EqDaemon >/dev/null 2>&1; then
        echo "$(date) 守护进程消失，重启" >> "$LOGDIR/service.log"
        start_daemon
    fi
done
