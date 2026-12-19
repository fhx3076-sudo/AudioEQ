package com.audioeq;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * App 与 root 守护进程（com.audioeq.EqDaemon）之间的配置交换。
 *
 * 设计要点：两个文件都放在 App 自己的私有目录里 ——
 *   App 写 eq.conf 不需要任何权限（自己的目录），
 *   root 守护进程读得到（root 不受 SELinux 应用沙箱限制）。
 * 因此用户在界面上拖动滑块时，App 不需要反复调用 su，也不会卡顿。
 */
public final class AudioEqService {

    public static final String CONF_NAME = "eq.conf";
    public static final String STATUS_NAME = "daemon.status";

    /** 状态超过这个时间没刷新，就认为守护进程没在跑 */
    private static final long STALE_MS = 6000;

    private AudioEqService() {}

    public static File confFile(Context ctx) {
        return new File(ctx.getFilesDir(), CONF_NAME);
    }

    public static File statusFile(Context ctx) {
        return new File(ctx.getFilesDir(), STATUS_NAME);
    }

    /**
     * 写入配置，守护进程会在 300ms 内读到并应用到全局音频输出。
     *
     * @param bandsDb 各段增益，单位 dB，范围 -15..+15；当前为 10 段
     *                （31 / 62 / 125 / 250 / 500 / 1K / 2K / 4K / 8K / 16K）
     */
    public static void writeConfig(Context ctx, boolean enabled, int[] bandsDb,
                                   int bass, int virtual, int loud) {
        StringBuilder sb = new StringBuilder();
        sb.append("# AudioEQ 全局配置\n");
        sb.append("enabled=").append(enabled ? 1 : 0).append('\n');
        int n = bandsDb == null ? 0 : bandsDb.length;
        if (n == 0) {
            sb.append("b0=0\n");
        } else {
            for (int i = 0; i < n; i++) {
                sb.append('b').append(i).append('=').append(bandsDb[i]).append('\n');
            }
        }
        sb.append("bass=").append(bass).append('\n');
        sb.append("virt=").append(virtual).append('\n');
        sb.append("loud=").append(loud).append('\n');

        FileOutputStream out = null;
        try {
            File f = confFile(ctx);
            File tmp = new File(ctx.getFilesDir(), CONF_NAME + ".tmp");
            out = new FileOutputStream(tmp);
            out.write(sb.toString().getBytes("UTF-8"));
            out.close();
            out = null;
            // 原子替换，避免守护进程读到半截文件
            if (!tmp.renameTo(f)) {
                FileOutputStream direct = new FileOutputStream(f);
                direct.write(sb.toString().getBytes("UTF-8"));
                direct.close();
            }
            f.setReadable(true, false);
        } catch (Throwable ignored) {
            try { if (out != null) out.close(); } catch (IOException ignored2) { }
        }
    }

    /** 守护进程是否存活（读它每 2 秒刷新的状态文件） */
    public static boolean daemonAlive(Context ctx) {
        return daemonInfo(ctx) != null;
    }

    /** 返回 "pid=.. uid=.. eq=.." 之类的状态摘要，未运行则返回 null */
    public static String daemonInfo(Context ctx) {
        File f = statusFile(ctx);
        if (!f.exists()) return null;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] buf = new byte[512];
            int n = in.read(buf);
            if (n <= 0) return null;
            String s = new String(buf, 0, n, "UTF-8").trim();
            int idx = s.indexOf("time=");
            if (idx < 0) return null;
            long t = Long.parseLong(s.substring(idx + 5).trim());
            if (System.currentTimeMillis() - t > STALE_MS) return null;
            return s;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (IOException ignored) { }
        }
    }
}
