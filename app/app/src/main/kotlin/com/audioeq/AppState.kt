package com.audioeq

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 8 套预设：10 段，31Hz ~ 16kHz，单位 dB */
object Presets {
    val values = arrayOf(
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        intArrayOf(5, 4, 3, -2, -3, -4, -6, -3, -2, 6),
        intArrayOf(6, 5, 4, -1, -2, -3, -1, 2, -1, 4),
        intArrayOf(2, 1, 0, -1, -1, 0, 1, 2, 2, 3),
        intArrayOf(0, -1, -2, 1, 3, 4, 3, 2, 1, 0),
        intArrayOf(1, 1, 1, -1, -1, 1, 2, 2, 1, 2),
        intArrayOf(6, 5, 5, 3, 1, 0, 0, -2, 3, 4),
        intArrayOf(4, 5, 6, 6, -4, -4, -3, 1, 1, 0),
    )

    val names = arrayOf(
        "原声", "全景环绕重低音", "三分频高解析", "柔和久听均衡",
        "前置突出人声", "温润均衡人声", "杜比哈曼超清", "小众私藏音效",
    )

    val scenes = arrayOf(
        "未做任何调整", "电音 · 观影", "古典 · 交响", "通勤 · 久听",
        "独唱 · 播客", "民谣 · 慢歌", "网友配方 · 清亮", "网友配方 · 百搭",
    )

    val size get() = values.size
}

const val LEVEL_MAX = 15
private const val PREF = "audioeq_cfg"

/** 界面状态 + 读写 eq.conf 的唯一出口 */
class AppState(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    var enabled by mutableStateOf(prefs.getBoolean("enabled", true))
        private set

    var gains by mutableStateOf(loadGains())
        private set

    var bass by mutableStateOf(prefs.getInt("bass", 0).coerceIn(0, 100))
        private set
    var loud by mutableStateOf(prefs.getInt("loud", 30).coerceIn(0, 100))
        private set
    var virtual by mutableStateOf(prefs.getInt("virtual", 20).coerceIn(0, 100))
        private set

    /** -1 表示手动微调过，不归属任何预设 */
    var preset by mutableStateOf(prefs.getInt("preset", -1))
        private set

    var daemonOn by mutableStateOf(AudioEqService.daemonInfo(ctx) != null)
        private set
    var playing by mutableStateOf(AudioEqForegroundService.isPlaying())
        private set

    var themeMode by mutableStateOf(Ui.themeMode(ctx))
        private set
    var style by mutableStateOf(Ui.style(ctx))
        private set
    var dark by mutableStateOf(Ui.theme(ctx).dark)
        private set

    init {
        // 启动时先同步一次，守护进程按上次的配置继续跑
        apply()
    }

    private fun loadGains(): IntArray {
        val g = IntArray(EqCurveView.BANDS)
        if (prefs.contains("g0")) {
            for (i in g.indices) g[i] = prefs.getInt("g$i", 0)
        } else {
            // 旧版本只存 5 段，按「一段管两段」迁移
            for (i in 0 until 5) {
                val v = prefs.getInt("band$i", LEVEL_MAX) - LEVEL_MAX
                g[i * 2] = v
                g[i * 2 + 1] = v
            }
        }
        return g
    }

    fun updateEnabled(v: Boolean) {
        enabled = v
        prefs.edit().putBoolean("enabled", v).apply()
        apply()
    }

    fun updateBass(v: Int) {
        bass = v.coerceIn(0, 100)
    }

    fun updateLoud(v: Int) {
        loud = v.coerceIn(0, 100)
    }

    fun updateVirtual(v: Int) {
        virtual = v.coerceIn(0, 100)
    }

    /** 拖动结束才落盘，避免每帧写配置 */
    fun commit() {
        apply()
    }

    /** 曲线上的频点被拖动 */
    fun onGainChanged(index: Int, db: Int) {
        val g = gains.copyOf()
        g[index] = db.coerceIn(-LEVEL_MAX, LEVEL_MAX)
        gains = g
        if (preset != -1) preset = -1
        apply()
    }

    fun applyPreset(index: Int) {
        if (index < 0 || index >= Presets.size) return
        gains = Presets.values[index].copyOf()
        bass = 0
        if (index == 0) {
            loud = 0
            virtual = 20
        } else if (virtual < 20) {
            virtual = 20
        }
        preset = index
        apply()
    }

    fun updateThemeMode(mode: Int) {
        Ui.setThemeMode(ctx, mode)
        themeMode = mode
        dark = Ui.theme(ctx).dark
    }

    fun updateStyle(s: Int) {
        Ui.setStyle(ctx, s)
        style = s
        dark = Ui.theme(ctx).dark
    }

    fun refresh() {
        daemonOn = AudioEqService.daemonInfo(ctx) != null
        playing = AudioEqForegroundService.isPlaying()
    }

    /** 写 prefs + 推给 root 守护进程 */
    private fun apply() {
        val e = prefs.edit()
            .putBoolean("enabled", enabled)
            .putInt("preset", preset)
            .putInt("bass", bass)
            .putInt("loud", loud)
            .putInt("virtual", virtual)
        for (i in gains.indices) e.putInt("g$i", gains[i])
        e.apply()
        AudioEqService.writeConfig(ctx, enabled, gains, bass, virtual, loud)
    }

    fun sceneText(): String =
        if (preset in 0 until Presets.size) Presets.scenes[preset] else "手动微调"

    // ---------- 试听 ----------

    fun playTrack(uri: String, title: String) {
        val i = Intent(ctx, AudioEqForegroundService::class.java)
            .setAction(AudioEqForegroundService.ACTION_PLAY)
            .putExtra(AudioEqForegroundService.EXTRA_URI, uri)
            .putExtra(AudioEqForegroundService.EXTRA_TITLE, title)
        startSvc(i)
    }

    fun stopTrack() {
        startSvc(Intent(ctx, AudioEqForegroundService::class.java)
            .setAction(AudioEqForegroundService.ACTION_STOP))
    }

    private fun startSvc(i: Intent) {
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        } catch (_: Throwable) {
        }
    }
}
