#!/system/bin/sh
# 命令行手动设置（调试用）：
#   apply.sh "低音 中低 中 中高 高" 低音强度 环绕 响度
#   例: apply.sh "6 3 0 -2 0" 60 30 40
CONF=/data/data/com.audioeq/files/eq.conf
[ -n "$1" ] && set -- $1 $2 $3 $4
if [ -z "$1" ]; then
    echo "用法: apply.sh \"b0 b1 b2 b3 b4\" [bass] [virt] [loud]"
    echo "当前配置:"; cat "$CONF" 2>/dev/null
    exit 0
fi
{
echo "enabled=1"
echo "b0=$1"; echo "b1=$2"; echo "b2=$3"; echo "b3=$4"; echo "b4=$5"
echo "bass=${6:-40}"; echo "virt=${7:-20}"; echo "loud=${8:-30}"
} > "$CONF"
chmod 644 "$CONF"
echo "已写入 $CONF"
