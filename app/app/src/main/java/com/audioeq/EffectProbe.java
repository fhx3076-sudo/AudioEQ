package com.audioeq;

import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Virtualizer;

/**
 * 诊断入口：以 root 身份（app_process）尝试在全局输出会话 0 上创建效果器。
 * 用于判断「root 守护进程」方案是否可行，不参与 UI。
 */
public class EffectProbe {

    public static void main(String[] args) {
        String tag = "PROBE";
        System.out.println(tag + " uid=" + android.os.Process.myUid()
                + " sdk=" + android.os.Build.VERSION.SDK_INT);
        Equalizer eq = null;
        try {
            eq = new Equalizer(0, 0);
            eq.setEnabled(true);
            System.out.println(tag + " GLOBAL_EQ_OK bands=" + eq.getNumberOfBands()
                    + " range=" + eq.getBandLevelRange()[0] + ".." + eq.getBandLevelRange()[1]);
            StringBuilder sb = new StringBuilder(tag + " FREQS");
            for (short i = 0; i < eq.getNumberOfBands(); i++) {
                sb.append(" ").append(eq.getCenterFreq(i) / 1000);
            }
            System.out.println(sb.toString());
        } catch (Throwable t) {
            System.out.println(tag + " GLOBAL_EQ_FAIL " + t);
        }
        try {
            BassBoost b = new BassBoost(0, 0);
            b.setEnabled(true);
            b.setStrength((short) 600);
            System.out.println(tag + " GLOBAL_BASS_OK");
        } catch (Throwable t) {
            System.out.println(tag + " GLOBAL_BASS_FAIL " + t);
        }
        try {
            Virtualizer v = new Virtualizer(0, 0);
            v.setEnabled(true);
            System.out.println(tag + " GLOBAL_VIRT_OK");
        } catch (Throwable t) {
            System.out.println(tag + " GLOBAL_VIRT_FAIL " + t);
        }
        try {
            LoudnessEnhancer l = new LoudnessEnhancer(0);
            l.setEnabled(true);
            l.setTargetGain(300);
            System.out.println(tag + " GLOBAL_LOUD_OK");
        } catch (Throwable t) {
            System.out.println(tag + " GLOBAL_LOUD_FAIL " + t);
        }
        System.out.println(tag + " DONE");
        System.out.flush();
        try { Thread.sleep(300); } catch (Throwable ignored) { }
        System.exit(0);
    }
}
