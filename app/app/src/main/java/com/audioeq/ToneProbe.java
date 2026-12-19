package com.audioeq;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;

/**
 * 参数化频响探测：播放指定频率的单音，用麦克风闭环测 RMS，
 * 同时在全局输出会话 0 上挂指定效果器，用来判断「某一段增益」是否真的改变声音。
 *
 * 用法：
 *   ToneProbe <freqHz> <secs> <effect>
 *   effect: none
 *           eqall:<mB>             所有频段统一设置
 *           eqband:<idx>:<mB>      只设置某一个频段
 *           bass:<strength>        低音增强 0..1000
 *           le:<mB>                响度增强
 */
public class ToneProbe {

    private static final int SR = 44100;

    public static void main(String[] args) {
        int freq = args.length > 0 ? Integer.parseInt(args[0]) : 1000;
        int secs = args.length > 1 ? Integer.parseInt(args[1]) : 3;
        String spec = args.length > 2 ? args[2] : "none";

        AudioRecord rec = null;
        AudioTrack track = null;
        AudioEffect fx = null;
        StringBuilder sb = new StringBuilder("TP freq=" + freq + " fx=" + spec);

        try {
            int minBuf = AudioRecord.getMinBufferSize(SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minBuf, SR) * 2);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                System.out.println("TP REC_FAIL " + rec.getState());
                return;
            }

            final short[] tone = new short[SR * secs];
            for (int i = 0; i < tone.length; i++) {
                tone[i] = (short) (Math.sin(2 * Math.PI * freq * i / (double) SR) * 16000);
            }
            track = new AudioTrack(AudioManager.STREAM_MUSIC, SR,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    tone.length * 2, AudioTrack.MODE_STATIC);
            track.write(tone, 0, tone.length);
            track.setVolume(1.0f);

            // 挂效果器
            String[] p = spec.split(":");
            try {
                if ("eqall".equals(p[0])) {
                    Equalizer eq = new Equalizer(0, 0);
                    eq.setEnabled(true);
                    short lv = Short.parseShort(p[1]);
                    for (short i = 0; i < eq.getNumberOfBands(); i++) {
                        eq.setBandLevel(i, clamp(lv, eq.getBandLevelRange()));
                    }
                    fx = eq;
                    sb.append(" bands=").append(eq.getNumberOfBands())
                            .append(" range=").append(eq.getBandLevelRange()[0])
                            .append("..").append(eq.getBandLevelRange()[1]);
                } else if ("eqband".equals(p[0])) {
                    Equalizer eq = new Equalizer(0, 0);
                    eq.setEnabled(true);
                    short idx = Short.parseShort(p[1]);
                    short lv = Short.parseShort(p[2]);
                    eq.setBandLevel(idx, clamp(lv, eq.getBandLevelRange()));
                    fx = eq;
                    sb.append(" setBand=").append(idx).append("/").append(lv)
                            .append(" applied=").append(eq.getBandLevel(idx))
                            .append(" cf=").append(eq.getCenterFreq(idx) / 1000).append("Hz");
                } else if ("bass".equals(p[0])) {
                    BassBoost b = new BassBoost(0, 0);
                    b.setEnabled(true);
                    b.setStrength(Short.parseShort(p[1]));
                    fx = b;
                    sb.append(" bassStrength=").append(b.getRoundedStrength())
                            .append(" supported=").append(b.getStrengthSupported());
                } else if ("le".equals(p[0])) {
                    LoudnessEnhancer le = new LoudnessEnhancer(0);
                    le.setEnabled(true);
                    le.setTargetGain(Integer.parseInt(p[1]));
                    fx = le;
                    sb.append(" leGain=").append(le.getTargetGain());
                }
            } catch (Throwable t) {
                sb.append(" FX_ERR=").append(t);
            }

            rec.startRecording();
            short[] noise = new short[SR / 3];
            int nGot = rec.read(noise, 0, noise.length);
            long noiseRms = rms(noise, nGot);

            track.play();
            short[] buf = new short[SR];
            double sum = 0;
            int total = 0;
            long end = System.currentTimeMillis() + secs * 1000L - 250;
            while (System.currentTimeMillis() < end) {
                int n = rec.read(buf, 0, buf.length);
                if (n > 0) {
                    sum += sumSq(buf, n);
                    total += n;
                }
            }
            long toneRms = total > 0 ? Math.round(Math.sqrt(sum / total)) : 0;
            sb.append(" noise=").append(noiseRms).append(" rms=").append(toneRms);
            System.out.println(sb.toString());
        } catch (Throwable t) {
            System.out.println("TP ERROR " + t);
        } finally {
            try { if (track != null) { track.stop(); track.release(); } } catch (Throwable ignored) { }
            try { if (rec != null) { rec.stop(); rec.release(); } } catch (Throwable ignored) { }
            try { if (fx != null) fx.release(); } catch (Throwable ignored) { }
        }
        System.out.flush();
        try { Thread.sleep(150); } catch (Throwable ignored) { }
        System.exit(0);
    }

    private static short clamp(short v, short[] range) {
        if (v < range[0]) return range[0];
        if (v > range[1]) return range[1];
        return v;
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
