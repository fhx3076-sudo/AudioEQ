package com.audioeq;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;

/**
 * 闭环实验：把系统输出用 REMOTE_SUBMIX 抓下来，做增益/均衡后从另一个音量通道重新播放，
 * 同时用麦克风录回来测音量。
 *
 * 目的：验证「抓取→处理→输出」这条全局音频处理链路在这台设备上是否成立。
 * 成立的话，守护进程就能在 App 关闭时持续处理所有应用的声音。
 *
 * 用法：com.audioeq.LoopProbe [秒数] [输出通道 alarm|accessibility|music] [增益dB]
 */
public class LoopProbe {

    private static final int SR = 44100;

    public static void main(String[] args) {
        int secs = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        String route = args.length > 1 ? args[1] : "alarm";
        float gainDb = args.length > 2 ? Float.parseFloat(args[2]) : 0f;
        float gain = (float) Math.pow(10, gainDb / 20.0);

        System.out.println("LOOP start secs=" + secs + " route=" + route + " gainDb=" + gainDb);

        AudioRecord sub = null, mic = null;
        AudioTrack out = null, tone = null;
        try {
            // 1) 抓系统输出
            int minSub = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT);
            sub = new AudioRecord(MediaRecorder.AudioSource.REMOTE_SUBMIX, SR,
                    AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minSub, SR));
            if (sub.getState() != AudioRecord.STATE_INITIALIZED) {
                System.out.println("LOOP SUBMIX_INIT_FAIL state=" + sub.getState());
                return;
            }

            // 2) 输出到指定音量通道
            AudioAttributes attrs;
            if ("music".equals(route)) {
                attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
            } else if ("accessibility".equals(route)) {
                attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            } else {
                attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            }
            int minOut = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT);
            out = new AudioTrack(attrs,
                    new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build(),
                    Math.max(minOut, SR), AudioTrack.MODE_STREAM, 0);
            out.play();

            // 3) 源信号：往 STREAM_MUSIC 放 1kHz 测试音（该通道音量已被外部设为 0，本身听不到）
            short[] src = new short[SR * secs];
            for (int i = 0; i < src.length; i++) {
                src[i] = (short) (Math.sin(2 * Math.PI * 1000 * i / (double) SR) * 12000);
            }
            AudioAttributes musicAttrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
            tone = new AudioTrack(musicAttrs,
                    new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build(),
                    src.length * 2, AudioTrack.MODE_STATIC, 0);
            short[] stereo = new short[src.length * 2];
            for (int i = 0; i < src.length; i++) {
                stereo[i * 2] = src[i];
                stereo[i * 2 + 1] = src[i];
            }
            tone.write(stereo, 0, stereo.length);

            // 4) 麦克风测量
            int minMic = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.MIC, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minMic, SR));

            sub.startRecording();
            mic.startRecording();
            tone.play();

            // 转发线程
            final AudioRecord fsub = sub;
            final AudioTrack fout = out;
            final float fgain = gain;
            Thread fwd = new Thread(new Runnable() {
                public void run() {
                    short[] buf = new short[2048];
                    while (true) {
                        int n;
                        try {
                            n = fsub.read(buf, 0, buf.length);
                        } catch (Throwable t) { break; }
                        if (n <= 0) break;
                        for (int i = 0; i < n; i++) {
                            float v = buf[i] * fgain;
                            if (v > 32767) v = 32767;
                            if (v < -32768) v = -32768;
                            buf[i] = (short) v;
                        }
                        try { fout.write(buf, 0, n); } catch (Throwable t) { break; }
                    }
                }
            });
            fwd.setDaemon(true);
            fwd.start();

            short[] mbuf = new short[SR];
            double sum = 0;
            long total = 0;
            long end = System.currentTimeMillis() + secs * 1000L - 300;
            while (System.currentTimeMillis() < end) {
                int n = mic.read(mbuf, 0, mbuf.length);
                if (n > 0) {
                    for (int i = 0; i < n; i++) sum += (double) mbuf[i] * mbuf[i];
                    total += n;
                }
            }
            double rms = total > 0 ? Math.sqrt(sum / total) : 0;
            System.out.println("LOOP mic_rms=" + Math.round(rms));
            System.out.println("LOOP DONE");
        } catch (Throwable t) {
            System.out.println("LOOP ERROR " + t);
        } finally {
            try { if (tone != null) { tone.stop(); tone.release(); } } catch (Throwable ignored) { }
            try { if (out != null) { out.stop(); out.release(); } } catch (Throwable ignored) { }
            try { if (sub != null) { sub.stop(); sub.release(); } } catch (Throwable ignored) { }
            try { if (mic != null) { mic.stop(); mic.release(); } } catch (Throwable ignored) { }
        }
        System.out.flush();
        try { Thread.sleep(200); } catch (Throwable ignored) { }
        System.exit(0);
    }
}
