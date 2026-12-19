package com.audioeq;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;

/**
 * 测试 DynamicsProcessing 的多段均衡是否支持真正的正增益（AOSP 的 Equalizer 会做 headroom
 * 补偿，导致所有提升都被抵消）。
 *
 * 用法：DPProbe <freqHz> <secs> <gainDb>
 */
public class DPProbe {

    private static final int SR = 44100;

    public static void main(String[] args) {
        int freq = args.length > 0 ? Integer.parseInt(args[0]) : 1000;
        int secs = args.length > 1 ? Integer.parseInt(args[1]) : 3;
        float gapDb = args.length > 2 ? Float.parseFloat(args[2]) : 0f;
        int maxBand = args.length > 3 ? Integer.parseInt(args[3]) : 10;

        AudioRecord rec = null;
        AudioTrack track = null;
        AudioEffect fx = null;
        StringBuilder sb = new StringBuilder("DP freq=" + freq + " gainDb=" + gapDb + " maxBand=" + maxBand);

        try {
            int minBuf = AudioRecord.getMinBufferSize(SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minBuf, SR) * 2);
            final short[] tone = new short[SR * secs];
            for (int i = 0; i < tone.length; i++) {
                tone[i] = (short) (Math.sin(2 * Math.PI * freq * i / (double) SR) * 16000);
            }
            track = new AudioTrack(AudioManager.STREAM_MUSIC, SR,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    tone.length * 2, AudioTrack.MODE_STATIC);
            track.write(tone, 0, tone.length);

            if (gapDb != 0f) {
                try {
                    DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                            2,      // channels
                            true,   // preEqInUse
                            10,     // preEqBandCount
                            false, 1,
                            false, 1,
                            false).build();

                    float[] cuts = {60f, 120f, 240f, 480f, 960f, 1920f, 3840f, 7680f, 12000f, 16000f};
                    for (int ch = 0; ch < 2; ch++) {
                        DynamicsProcessing.Eq eq = cfg.getChannelByChannelIndex(ch).getPreEq();
                        eq.setEnabled(true);
                        for (int b = 0; b < cuts.length && b < eq.getBandCount() && b < maxBand; b++) {
                            DynamicsProcessing.EqBand band = eq.getBand(b);
                            band.setCutoffFrequency(cuts[b]);
                            band.setGain(gapDb);
                            band.setEnabled(true);
                            eq.setBand(b, band);
                        }
                    }
                    DynamicsProcessing dp = new DynamicsProcessing(0, 0, cfg);
                    dp.setEnabled(true);
                    fx = dp;
                    sb.append(" bands=").append(cfg.getChannelByChannelIndex(0).getPreEq().getBandCount());
                } catch (Throwable t) {
                    sb.append(" FX_ERR=").append(t);
                }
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
            System.out.println("DP ERROR " + t);
        } finally {
            try { if (track != null) { track.stop(); track.release(); } } catch (Throwable ignored) { }
            try { if (rec != null) { rec.stop(); rec.release(); } } catch (Throwable ignored) { }
            try { if (fx != null) fx.release(); } catch (Throwable ignored) { }
        }
        System.out.flush();
        try { Thread.sleep(150); } catch (Throwable ignored) { }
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
