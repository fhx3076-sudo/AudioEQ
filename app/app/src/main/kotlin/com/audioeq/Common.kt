package com.audioeq

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import java.util.Locale

/** 曲线视图需要的 4 个颜色（M3 与 MIUIX 各自算好后灌进去） */
data class CurveColors(
    val surfaceContainer: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onSurface: Color,
)

/**
 * EQ 曲线：沿用原来的 EqCurveView（Canvas 手绘 + 拖拽），
 * 用 AndroidView 包一层。只有外部改了增益（套预设）才回写，避免拖动被打断。
 */
@Composable
fun CurveBox(
    st: AppState,
    colors: CurveColors,
    modifier: Modifier = Modifier,
) {
    // 用哨兵值：首次组合时必须把已存的增益推给 View，否则启动后曲线全画成 0
    val lastApplied = remember { IntArray(EqCurveView.BANDS) { Int.MIN_VALUE } }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            EqCurveView(c).apply {
                setOnGainChangeListener { index, db ->
                    st.onGainChanged(index, db)
                    System.arraycopy(st.gains, 0, lastApplied, 0, EqCurveView.BANDS)
                }
            }
        },
        update = { v ->
            val t = Ui.Theme()
            t.surfaceContainer = colors.surfaceContainer.toArgb()
            t.onSurfaceVariant = colors.onSurfaceVariant.toArgb()
            t.primary = colors.primary.toArgb()
            t.onSurface = colors.onSurface.toArgb()
            v.setTheme(t)
            if (!lastApplied.contentEquals(st.gains)) {
                System.arraycopy(st.gains, 0, lastApplied, 0, EqCurveView.BANDS)
                v.setGains(st.gains.map { it.toFloat() }.toFloatArray())
            }
            v.alpha = if (st.enabled) 1f else 0.4f
            v.isEnabled = st.enabled
        },
    )
}

/** 右上角弹出的菜单（两个风格共用，只换颜色） */
@Composable
fun MoreMenu(
    expanded: Boolean,
    bg: Color,
    text: Color,
    onDismiss: () -> Unit,
    items: List<Pair<String, () -> Unit>>,
) {
    if (!expanded) return
    val density = LocalDensity.current
    // 顶栏高度 56dp，再让出 8dp 给阴影留白
    val top = WindowInsets.statusBars.getTop(density) + with(density) { 48.dp.roundToPx() }
    val state = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) { state.targetState = true }

    Popup(
        alignment = Alignment.TopEnd,
        // 留 8dp 给阴影，菜单右边缘仍保持在离屏幕边 8dp
        offset = IntOffset(0, top),
        properties = PopupProperties(focusable = true),
        onDismissRequest = onDismiss,
    ) {
        AnimatedVisibility(
            visibleState = state,
            enter = fadeIn() + scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                transformOrigin = TransformOrigin(1f, 0f),
            ),
        ) {
            Column(
                Modifier
                    .padding(8.dp)
                    .width(184.dp)
                    .shadow(10.dp, RoundedCornerShape(14.dp), clip = false)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bg)
                    .padding(4.dp)
            ) {
                items.forEach { (label, action) ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onDismiss()
                                action()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        androidx.compose.material3.Text(
                            text = label,
                            color = text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

data class Track(val name: String, val sub: String, val uri: String)

private fun fmtDuration(ms: Long): String {
    val total = ms / 1000
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

/** 内置测试曲 + 本地音乐，最多 200 条 */
fun loadTracks(ctx: Context, granted: Boolean): List<Track> {
    val out = ArrayList<Track>()
    out.add(Track("内置测试音乐", "无损 FLAC · 无需授权", ""))
    if (!granted) return out
    var c: android.database.Cursor? = null
    try {
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
        )
        c = ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
            MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
            MediaStore.Audio.Media.TITLE + " ASC",
        )
        if (c != null) {
            while (c.moveToNext() && out.size < 200) {
                val id = c.getLong(0)
                val title = c.getString(1)
                val artist = c.getString(2)
                val dur = c.getLong(3)
                if (dur in 1..19999) continue
                out.add(
                    Track(
                        if (title.isNullOrEmpty()) "未命名曲目" else title,
                        (if (artist.isNullOrEmpty() || artist == "<unknown>") "未知艺术家" else artist)
                                + " · " + fmtDuration(dur),
                        ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                            .toString(),
                    )
                )
            }
        }
    } catch (_: Throwable) {
    } finally {
        try {
            c?.close()
        } catch (_: Throwable) {
        }
    }
    return out
}

/** 让列表行也能在弹层里滚动：固定最大高度 */
@Composable
fun TrackRows(
    tracks: List<Track>,
    textColor: Color,
    subColor: Color,
    onPick: (Track) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyColumn(
        Modifier
            .fillMaxWidth()
            .height(340.dp)
    ) {
        items(tracks.size) { i ->
            val t = tracks[i]
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { onPick(t) }
                    .padding(horizontal = 4.dp, vertical = 10.dp)
            ) {
                androidx.compose.material3.Text(t.name, color = textColor, fontSize = 15.sp)
                androidx.compose.material3.Text(t.sub, color = subColor, fontSize = 12.sp)
            }
        }
    }
}

data class EnvReport(val title: String, val body: String)

/** 后台跑一次 EnvCheck，返回给弹窗用的文案 */
suspend fun checkEnv(ctx: Context): EnvReport = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    when (EnvCheck.check(ctx)) {
        EnvCheck.OK -> EnvReport(
            "环境检测通过",
            "root 已授权，模块已安装，全局音频服务正在运行。\n\n"
                    + "均衡器挂在系统全局输出上，所有应用的声音都会经过处理。\n\n"
                    + "提示：拖动滑块后立刻就能听出变化，无需重启。"
        )
        EnvCheck.NO_ROOT -> EnvReport(
            "未获得 root 权限",
            "音质优化的全局增强需要 root。\n\n"
                    + "· 这台设备上 Magisk 取消了弹窗授权，需要手动授权\n"
                    + "· 打开 Magisk → 侧栏「超级用户」→ 找到本应用，手动打开开关\n\n"
                    + "没授权时，调节只对本应用生效，不会影响其他应用的声音。"
        )
        EnvCheck.NO_MODULE -> EnvReport(
            "未安装配套模块",
            "检测到 root 可用，但没有找到 AudioEQ 的 Magisk 模块。\n\n"
                    + "· 没有模块时：均衡器只对「本应用」播放的音频生效\n"
                    + "· 刷入模块并重启后：均衡器挂在全局音频输出上，对所有应用生效"
        )
        else -> EnvReport(
            "模块已安装，但服务未运行",
            "找到了 AudioEQ 模块，但全局音频守护进程没有在运行。\n\n"
                    + "· 通常是刚刷完模块还没重启\n"
                    + "· 重启设备后会自动拉起；若仍不行，请在 Magisk 里确认模块已启用"
        )
    }
}

const val AUTHOR_HOME =
    "https://www.douyin.com/user/MS4wLjABAAAA0OWAhvAqKLDUDo2WBALY6xr_x1vDRPDQffWug5m3i0AP0xh-2Hdg0p-k32uhzbPK?from_tab_name=main"

fun appVersion(ctx: Context): String =
    try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (_: Throwable) {
        ""
    }

fun openUrl(ctx: Context, url: String) {
    try {
        val i = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse(url)
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    } catch (_: Throwable) {
    }
}
