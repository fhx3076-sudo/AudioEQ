package com.audioeq;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;

/**
 * 客观测量工具：以 root 播放一段 1kHz 测试音，同时用麦克风录回来算音量(RMS)。
 *
 * 用法：app_process /system/bin com.audioeq.AudioProbe [秒数]
 * 这样可以在「均衡器关闭」和「均衡器全频段 -15dB」两种状态下各测一次，
 * 通过 RMS 差异判断效果器是否真的在处理音频，而不是收下参数不干活。
 */
public class AudioProbe {

    private static final int SR = 44100;
    private static final int FREQ = 1000;

    public static void main(String[] args) {
        int secs = args.length > 0 ? Integer.parseInt(args[0]) : 3;
        String src = args.length > 1 ? args[1] : "mic";
        String mode = args.length > 2 ? args[2] : "none";
        int source = "submix".equals(src)
                ? MediaRecorder.AudioSource.REMOTE_SUBMIX
                : MediaRecorder.AudioSource.MIC;
        System.out.println("PROBE2 start secs=" + secs + " source=" + src + " mode=" + mode);

        AudioRecord rec = null;
        AudioTrack track = null;
        android.media.audiofx.AudioEffect fxOut = null;
        try {
            int minBuf = AudioRecord.getMinBufferSize(SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf, SR * 2);
            rec = new AudioRecord(source, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize * 2);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                System.out.println("PROBE2 REC_INIT_FAIL state=" + rec.getState());
                System.out.flush();
                return;
            }

            final short[] tone = new short[SR * secs];
            for (int i = 0; i < tone.length; i++) {
                tone[i] = (short) (Math.sin(2 * Math.PI * FREQ * i / (double) SR) * 16000);
            }

            track = new AudioTrack(AudioManager.STREAM_MUSIC, SR,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    tone.length * 2, AudioTrack.MODE_STATIC);
            track.write(tone, 0, tone.length);
            track.setVolume(1.0f);

            android.media.audiofx.AudioEffect fx = null;
            try {
                if ("eqmin".equals(mode)) {
                    android.media.audiofx.Equalizer eq = new android.media.audiofx.Equalizer(0, 0);
                    eq.setEnabled(true);
                    for (short i = 0; i < eq.getNumberOfBands(); i++) eq.setBandLevel(i, eq.getBandLevelRange()[0]);
                    fx = eq; fxOut = eq;
                    System.out.println("PROBE2 fx=eqmin bands=" + eq.getNumberOfBands());
                } else if ("eqmax".equals(mode)) {
                    android.media.audiofx.Equalizer eq = new android.media.audiofx.Equalizer(0, 0);
                    eq.setEnabled(true);
                    for (short i = 0; i < eq.getNumberOfBands(); i++) eq.setBandLevel(i, eq.getBandLevelRange()[1]);
                    fx = eq; fxOut = eq;
                    System.out.println("PROBE2 fx=eqmax");
                } else if ("le".equals(mode)) {
                    android.media.audiofx.LoudnessEnhancer le = new android.media.audiofx.LoudnessEnhancer(0);
                    le.setEnabled(true);
                    le.setTargetGain(1500);
                    fx = le; fxOut = le;
                    System.out.println("PROBE2 fx=loudness+1500mB");
                } else {
                    System.out.println("PROBE2 fx=none");
                }
            } catch (Throwable t) {
                System.out.println("PROBE2 fx ERROR " + t);
            }

            rec.startRecording();
            // 先录 300ms 环境底噪
            short[] noise = new short[SR / 3];
            int nGot = rec.read(noise, 0, noise.length);
            System.out.println("PROBE2 noise_rms=" + rms(noise, nGot));

            track.play();

            short[] buf = new short[SR];
            double sum = 0;
            int total = 0;
            long end = System.currentTimeMillis() + secs * 1000L - 200;
            while (System.currentTimeMillis() < end) {
                int n = rec.read(buf, 0, buf.length);
                if (n > 0) {
                    sum += sumSq(buf, n);
                    total += n;
                }
            }
            double rms = total > 0 ? Math.sqrt(sum / total) : 0;
            System.out.println("PROBE2 tone_rms=" + Math.round(rms) + " samples=" + total);
            System.out.println("PROBE2 DONE");
        } catch (Throwable t) {
            System.out.println("PROBE2 ERROR " + t);
        } finally {
            try { if (track != null) { track.stop(); track.release(); } } catch (Throwable ignored) { }
            try { if (rec != null) { rec.stop(); rec.release(); } } catch (Throwable ignored) { }
            try { if (fxOut != null) fxOut.release(); } catch (Throwable ignored) { }
        }
        System.out.flush();
        try { Thread.sleep(200); } catch (Throwable ignored) { }
        System.exit(0);
    }

    private static double sumSq(short[] b, int n) {
        double s = 0;
        for (int i = 0; i < n; i++) s += (double) b[i] * b[i];
        return s;
    }

    private static long rms(short[] b, int n) {
        if (n <= 0) return 0;
        return Math.round(Math.sqrt(sumSq(b, n) / n));
    }
}
