package com.audioeq;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.IBinder;

/**
 * 前台服务：承载 App 内置的试听播放器。
 *
 * 放在服务里而不是 Activity 里，是为了「关掉界面音乐继续」——
 * Activity 被销毁时播放不会中断，只能通过通知栏或再次进入 App 停止。
 *
 * 重要：这里用系统标准的 MediaPlayer 播放，不再自己做 DSP 处理。
 * 音频走 STREAM_MUSIC，会经过 root 守护进程挂在全局输出（session 0）上的
 * DynamicsProcessing，所以试听听到的就是别的应用听到的效果，不会重复叠加。
 */
public class AudioEqForegroundService extends Service {

    public static final String ACTION_PLAY = "com.audioeq.PLAY";
    public static final String ACTION_STOP = "com.audioeq.STOP";
    public static final String ACTION_UPDATE = "com.audioeq.UPDATE";

    public static final String EXTRA_URI = "uri";      // 本地音乐 content:// 地址，空则放内置 test.flac
    public static final String EXTRA_TITLE = "title";

    public static final String EXTRA_BANDS = "bands";
    public static final String EXTRA_BASS = "bass";
    public static final String EXTRA_LOUD = "loud";

    private static final String CHANNEL = "audioeq_play";
    private static final int NOTI_ID = 1001;

    private static volatile boolean sPlaying = false;

    private MediaPlayer player;
    private AssetFileDescriptor afd;
    private String currentTitle = "";

    public static boolean isPlaying() { return sPlaying; }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(NOTI_ID, buildNotification("准备就绪"));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopPlayback();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_PLAY.equals(action)) {
            String uri = intent.getStringExtra(EXTRA_URI);
            String title = intent.getStringExtra(EXTRA_TITLE);
            startPlayback(uri, title);
        }
        // ACTION_UPDATE 只需刷新通知，音效参数由全局守护进程负责
        updateNotification(sPlaying
                ? (currentTitle.isEmpty() ? "正在播放" : currentTitle + " · 全局音效已生效")
                : "准备就绪");
        return START_STICKY;
    }

    private void startPlayback(String uri, String title) {
        if (sPlaying) return;
        try {
            releasePlayer();
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            if (uri != null && uri.length() > 0) {
                // 本地音乐：直接把这个 content:// 交给 MediaPlayer
                player.setDataSource(this, android.net.Uri.parse(uri));
                currentTitle = title != null ? title : "";
            } else {
                afd = getAssets().openFd("test.flac");
                // afd 必须保持打开，否则 MediaPlayer 读不到数据
                player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                currentTitle = "内置测试音乐";
            }
            player.setLooping(false);
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    sPlaying = false;
                    stopSelf();
                }
            });
            player.prepare();
            player.start();
            sPlaying = true;
        } catch (Throwable t) {
            sPlaying = false;
            releasePlayer();
            stopSelf();
        }
    }

    private void stopPlayback() {
        sPlaying = false;
        currentTitle = "";
        releasePlayer();
    }

    private void releasePlayer() {
        try { if (player != null) { player.stop(); player.release(); } } catch (Throwable ignored) { }
        player = null;
        try { if (afd != null) afd.close(); } catch (Throwable ignored) { }
        afd = null;
    }

    @Override
    public void onDestroy() {
        stopPlayback();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL,
                        "音质优化播放", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(String text) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent piOpen = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, AudioEqForegroundService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent piStop = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("音质优化")
                .setContentText(text)
                .setContentIntent(piOpen)
                .addAction(new Notification.Action.Builder(null, "停止", piStop).build())
                .setOngoing(true);
        return b.build();
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTI_ID, buildNotification(text));
    }
}
