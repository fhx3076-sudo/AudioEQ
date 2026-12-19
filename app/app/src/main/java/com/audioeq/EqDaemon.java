package com.audioeq;

import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.LoudnessEnhancer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * 全局音频处理守护进程（v2），由 Magisk 模块开机拉起（root 身份）：
 *
 *   CLASSPATH=<module>/AudioEQ.apk app_process /system/bin com.audioeq.EqDaemon <配置目录>
 *
 * 核心是 DynamicsProcessing：这是系统原装的效果库（libdynproc.so），注册在
 * /vendor/etc/audio_effects.xml 里，且不做 headroom 补偿，所以正负增益都真实生效。
 * 相比之下系统自带的 Equalizer / BassBoost（libbundlewrapper2.so）实测要么提升被完全
 * 抵消、要么一启用就静音，无法使用。
 *
 * 以 uid 0 运行时 audioserver 允许在 session 0（全局输出混音）上挂效果器，
 * 因此处理会对所有应用的声音生效，而不是只对某一个播放会话。
 *
 * 配置文件：<配置目录>/eq.conf，由 App 写入。
 * 状态文件：<配置目录>/daemon.status，每 2 秒刷新，App 据此判断守护进程是否存活。
 */
public class EqDaemon {

    /** 10 段均衡的分频点（Hz），与 DynamicsProcessing 的 preEq band 一一对应，
     *  与 ColorOS 那套 31Hz..16kHz 的刻度一一对齐，参数可以直接照抄 */
    private static final float[] CUTS = {
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
    };

    private static final int BAND_COUNT = CUTS.length;
    private static final int CHANNELS = 2;

    private static File confFile;
    private static File statusFile;
    private static File logFile;

    private static DynamicsProcessing dp;
    private static LoudnessEnhancer loud;

    private static long lastConfStamp = -1;
    private static long lastStatusAt = 0;
    private static String lastError = "";
    private static String appliedDesc = "";

    public static void main(String[] args) {
        String dir = args.length > 0 ? args[0] : "/data/data/com.audioeq/files";
        File d = new File(dir);
        if (!d.exists()) d.mkdirs();
        confFile = new File(d, "eq.conf");
        statusFile = new File(d, "daemon.status");
        logFile = new File("/data/adb/audioeq/daemon.log");

        log("start uid=" + android.os.Process.myUid() + " conf=" + confFile.getAbsolutePath());
        createEngine();

        while (true) {
            try {
                long stamp = confFile.exists() ? confFile.lastModified() * 1000 + confFile.length() : -1;
                if (stamp != lastConfStamp) {
                    lastConfStamp = stamp;
                    apply(readConf());
                }
                long now = System.currentTimeMillis();
                if (now - lastStatusAt > 2000) {
                    lastStatusAt = now;
                    writeStatus();
                }
                // audioserver 重启或设备切换会让效果器失效，定期重建
                if (dp == null) {
                    createEngine();
                    lastConfStamp = -1;
                }
            } catch (Throwable t) {
                log("loop error: " + t);
            }
            try { Thread.sleep(300); } catch (InterruptedException ignored) { }
        }
    }

    private static void createEngine() {
        release();
        try {
            DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    CHANNELS,
                    true, BAND_COUNT,   // preEq 启用，10 段
                    false, 1,           // 不使用多段压缩
                    false, 1,           // 不使用 postEq
                    true                // 启用限幅器，避免大增益时破音
            ).build();

            for (int ch = 0; ch < CHANNELS; ch++) {
                DynamicsProcessing.Eq eq = cfg.getChannelByChannelIndex(ch).getPreEq();
                eq.setEnabled(true);
                for (int i = 0; i < BAND_COUNT && i < eq.getBandCount(); i++) {
                    eq.setBand(i, new DynamicsProcessing.EqBand(true, CUTS[i], 0f));
                }
            }

            dp = new DynamicsProcessing(0, 0, cfg);
            dp.setEnabled(true);
            lastError = "";
            log("DynamicsProcessing ready, preEq bands=" + BAND_COUNT);
        } catch (Throwable t) {
            dp = null;
            lastError = "DP:" + t;
            log("DynamicsProcessing FAILED: " + t);
        }
        try {
            loud = new LoudnessEnhancer(0);
            loud.setEnabled(true);
            loud.setTargetGain(0);
            log("LoudnessEnhancer ready");
        } catch (Throwable t) {
            loud = null;
            log("LoudnessEnhancer FAILED: " + t);
        }
    }

    private static void release() {
        try { if (dp != null) dp.release(); } catch (Throwable ignored) { }
        try { if (loud != null) loud.release(); } catch (Throwable ignored) { }
        dp = null;
        loud = null;
    }

    /** 配置：enabled / b0..b9（dB，-15..15）/ bass / virt / loud（0..100） */
    private static void apply(String[] lines) {
        boolean enabled = true;
        int[] bands = new int[BAND_COUNT];
        int bassV = 40, virtV = 20, loudV = 30;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int p = line.indexOf('=');
            if (p <= 0) continue;
            String k = line.substring(0, p).trim();
            String v = line.substring(p + 1).trim();
            try {
                if (k.equals("enabled")) {
                    enabled = !(v.equals("0") || v.equalsIgnoreCase("false"));
                } else if (k.length() == 2 && k.charAt(0) == 'b' && Character.isDigit(k.charAt(1))) {
                    int idx = k.charAt(1) - '0';
                    if (idx >= 0 && idx < BAND_COUNT) bands[idx] = Integer.parseInt(v);
                } else if (k.equals("bass")) {
                    bassV = Integer.parseInt(v);
                } else if (k.equals("virt")) {
                    virtV = Integer.parseInt(v);
                } else if (k.equals("loud")) {
                    loudV = Integer.parseInt(v);
                }
            } catch (NumberFormatException ignored) { }
        }

        if (dp == null) { log("apply skipped: engine not ready"); return; }

        // 10 段一一对应，低音增强再额外叠到最下面两段。
        // 总开关关闭时增益一律归零 —— 即使外部 setEnabled(false) 没生效，
        // 全 0 增益也等于原声，保证关掉开关一定能恢复。
        float[] gain = new float[BAND_COUNT];
        if (enabled) {
            for (int i = 0; i < BAND_COUNT; i++) gain[i] = clamp(bands[i], -15, 15);
            float bassExtra = clamp(bassV, 0, 100) / 100f * 9f;
            gain[0] = clamp(gain[0] + bassExtra, -15, 15);
            gain[1] = clamp(gain[1] + bassExtra, -15, 15);
        }

        try {
            for (int i = 0; i < BAND_COUNT; i++) {
                DynamicsProcessing.EqBand band = dp.getPreEqBandByChannelIndex(0, i);
                if (band == null) band = new DynamicsProcessing.EqBand(true, CUTS[i], gain[i]);
                band.setEnabled(true);
                band.setGain(gain[i]);
                dp.setPreEqBandAllChannelsTo(i, band);
            }
            dp.setEnabled(true);
        } catch (Throwable t) {
            log("eq apply error: " + t);
            dp = null;
            return;
        }

        try {
            if (loud != null) {
                // 响度只做轻微补偿，避免叠加过多导致削波
                loud.setTargetGain(enabled ? Math.round(clamp(loudV, 0, 100) / 100f * 1000f) : 0);
                loud.setEnabled(enabled);
            }
        } catch (Throwable t) { log("loud apply error: " + t); }

        // virt 滑块改为「防破音」强度：越大，限幅门限越低，越不容易破音
        try {
            if (dp != null) {
                float thr = -(clamp(virtV, 0, 100) / 100f * 6f);
                dp.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(
                        true, enabled && virtV > 0, 1, 5f, 100f, 4f, thr, 0f));
            }
        } catch (Throwable t) { log("limiter apply error: " + t); }

        StringBuilder sb = new StringBuilder();
        sb.append("enabled=").append(enabled).append(" g=");
        for (int i = 0; i < BAND_COUNT; i++) {
            if (i > 0) sb.append('/');
            sb.append(Math.round(gain[i]));
        }
        sb.append(" bass=").append(bassV).append(" virt=").append(virtV)
                .append(" loud=").append(loudV);
        appliedDesc = sb.toString();
        log("applied " + appliedDesc);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static String[] readConf() {
        if (!confFile.exists()) return new String[0];
        FileInputStream in = null;
        try {
            in = new FileInputStream(confFile);
            byte[] buf = new byte[(int) Math.min(confFile.length(), 4096)];
            int read = in.read(buf);
            if (read <= 0) return new String[0];
            return new String(buf, 0, read, "UTF-8").split("\n");
        } catch (IOException e) {
            log("read conf error: " + e);
            return new String[0];
        } finally {
            try { if (in != null) in.close(); } catch (IOException ignored) { }
        }
    }

    private static void writeStatus() {
        try {
            String s = "running pid=" + android.os.Process.myPid()
                    + " uid=" + android.os.Process.myUid()
                    + " engine=" + (dp != null ? "dp" : "none")
                    + " loud=" + (loud != null ? "ok" : "none")
                    + " bands=" + BAND_COUNT
                    + " applied=" + appliedDesc
                    + " err=" + lastError
                    + " time=" + System.currentTimeMillis() + "\n";
            FileOutputStream out = new FileOutputStream(statusFile);
            out.write(s.getBytes("UTF-8"));
            out.close();
            statusFile.setReadable(true, false);
        } catch (Throwable ignored) { }
    }

    private static void log(String msg) {
        String line = System.currentTimeMillis() + " " + msg + "\n";
        try {
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            RandomAccessFile raf = new RandomAccessFile(logFile, "rw");
            if (raf.length() > 64 * 1024) raf.setLength(0);
            raf.seek(raf.length());
            raf.write(line.getBytes("UTF-8"));
            raf.close();
        } catch (Throwable ignored) { }
    }
}
