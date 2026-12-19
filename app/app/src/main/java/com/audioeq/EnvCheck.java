package com.audioeq;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 启动自检：判断「模块是否安装」「root 是否已授权」「全局守护进程是否在跑」。
 *
 * 判定顺序（从便宜到贵）：
 *   1. 守护进程状态文件是新的  -> 一切正常，无需 root 调用
 *   2. 否则跑一次 su 探测模块文件 -> 区分「没 root」/「没模块」/「模块没跑起来」
 */
public final class EnvCheck {

    /** 一切正常 */
    public static final int OK = 0;
    /** su 不可用或未授权 */
    public static final int NO_ROOT = 1;
    /** 有 root，但模块没装 */
    public static final int NO_MODULE = 2;
    /** 模块装了，但守护进程没运行 */
    public static final int MODULE_NOT_RUNNING = 3;

    public static final String MODULE_PROP = "/data/adb/modules/audioeq/module.prop";

    private EnvCheck() {}

    public static int check(Context ctx) {
        if (AudioEqService.daemonAlive(ctx)) return OK;

        // 一次 su 调用同时拿到「是否 root」和「模块是否存在」
        // 模块判定：认目录，也认 id=audioeq 的 module.prop，避免路径变动时误判
        String cmd = "id -u; "
                + "if [ -f /data/adb/modules/audioeq/module.prop ] "
                + "|| [ -d /data/adb/modules/audioeq ] "
                + "|| grep -qs '^id=audioeq' /data/adb/modules/*/module.prop "
                + "|| grep -qs '^id=audioeq' /data/adb/modules_update/*/module.prop; "
                + "then echo MOD_YES; else echo MOD_NO; fi";

        String out = runSu(cmd, 10000);
        if (out == null) return NO_ROOT;

        String[] lines = out.split("\n");
        String uid = "";
        String mod = "";
        for (String l : lines) {
            String t = l.trim();
            if (t.length() == 0) continue;
            if (t.startsWith("MOD_")) { mod = t; continue; }
            if (uid.length() == 0) uid = t;
        }
        // su 没跑起来（没授权/没 root）时拿不到 uid
        if (!"0".equals(uid)) return NO_ROOT;
        return "MOD_YES".equals(mod) ? MODULE_NOT_RUNNING : NO_MODULE;
    }

    /** 在 root shell 里执行一条命令，返回合并后的输出；失败或超时返回 null */
    private static String runSu(String cmd, int timeoutMs) {
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", cmd);
            pb.redirectErrorStream(true);
            p = pb.start();

            final StringBuilder sb = new StringBuilder();
            final BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            Thread reader = new Thread(new Runnable() {
                public void run() {
                    try {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line).append('\n');
                    } catch (Throwable ignored) { }
                }
            });
            reader.setDaemon(true);
            reader.start();

            long end = System.currentTimeMillis() + timeoutMs;
            boolean finished = false;
            while (System.currentTimeMillis() < end) {
                try { p.exitValue(); finished = true; break; }
                catch (IllegalThreadStateException e) {
                    try { Thread.sleep(80); } catch (InterruptedException ignored) { }
                }
            }
            if (!finished) {
                try { p.destroy(); } catch (Throwable ignored) { }
                return null;
            }
            reader.join(600);
            String s = sb.toString();
            return s.length() == 0 ? null : s;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (p != null) p.destroy(); } catch (Throwable ignored) { }
        }
    }
}
