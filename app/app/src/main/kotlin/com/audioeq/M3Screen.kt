package com.audioeq

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun M3Screen(st: AppState) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    var showMenu by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var env by remember { mutableStateOf<EnvReport?>(null) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var noPerm by remember { mutableStateOf(false) }

    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        noPerm = !granted
        tracks = loadTracks(ctx, granted)
        showTracks = true
    }

    LaunchedEffect(Unit) {
        st.refresh()
        delay(1200)
        st.refresh()
    }

    val barPx = with(LocalDensity.current) { 56.dp.toPx() }
    val barAlpha = (scroll.value / barPx).coerceIn(0f, 1f)

    Box(Modifier.fillMaxSize().background(cs.surface)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Column(Modifier.padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "音质优化",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Normal,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "全局音频引擎 · 10 段均衡",
                    fontSize = 14.sp,
                    color = cs.onSurfaceVariant,
                    letterSpacing = 0.2.sp,
                )

                Spacer(Modifier.height(16.dp))
                M3Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "\u25CF",
                            fontSize = 15.sp,
                            color = if (st.daemonOn) cs.primary else cs.error,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                if (st.daemonOn) "全局引擎运行中" else "全局引擎未运行",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = cs.onSurface,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (st.daemonOn) "10 段均衡 · 低音 · 响度 · 所有应用生效"
                                else "未检测到守护进程，请确认模块已安装并重启",
                                fontSize = 12.sp,
                                color = cs.onSurfaceVariant,
                            )
                            if (!st.enabled) {
                                Spacer(Modifier.height(3.dp))
                                Text("音效已关闭", fontSize = 12.sp, color = cs.error)
                            }
                        }
                    }
                }

                M3Section("输出")
                M3Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("音效总开关", fontSize = 16.sp, color = cs.onSurface)
                            Spacer(Modifier.height(3.dp))
                            Text("关闭后立即恢复原声", fontSize = 13.sp, color = cs.onSurfaceVariant)
                        }
                        Switch(checked = st.enabled, onCheckedChange = { st.updateEnabled(it) })
                    }
                }

                M3Section("音效增强")
                M3Card {
                    M3SliderRow("低音增强", st.bass, st.enabled, { st.updateBass(it) }) { st.commit() }
                    Spacer(Modifier.height(6.dp))
                    M3SliderRow("响度补偿", st.loud, st.enabled, { st.updateLoud(it) }) { st.commit() }
                    Spacer(Modifier.height(6.dp))
                    M3SliderRow("防破音", st.virtual, st.enabled, { st.updateVirtual(it) }) { st.commit() }
                }

                M3Section("均衡器")
                M3Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "均衡曲线",
                            Modifier.weight(1f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = cs.onSurface,
                        )
                        Text(
                            st.sceneText(),
                            fontSize = 12.sp,
                            color = if (st.preset < 0) cs.primary else cs.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    CurveBox(
                        st = st,
                        colors = CurveColors(
                            surfaceContainer = cs.surfaceContainer,
                            onSurfaceVariant = cs.onSurfaceVariant,
                            primary = cs.primary,
                            onSurface = cs.onSurface,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                M3Section("音效预设")
            }

            val listState = rememberLazyListState()
            LaunchedEffect(st.preset) {
                if (st.preset >= 0) listState.animateScrollToItem(st.preset)
            }
            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Presets.size) { i ->
                    M3Chip(
                        text = Presets.names[i],
                        selected = st.preset == i,
                        onClick = { st.applyPreset(i) },
                    )
                }
            }

            Column(Modifier.padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "点一下套用参数，按住曲线上的频点可上下微调",
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.alpha(if (st.enabled) 1f else 0.4f),
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            if (AudioEqForegroundService.isPlaying()) {
                                st.stopTrack()
                                scope.launch {
                                    delay(350)
                                    st.refresh()
                                }
                            } else {
                                val granted = ctx.checkSelfPermission(perm) ==
                                        android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    noPerm = false
                                    tracks = loadTracks(ctx, true)
                                    showTracks = true
                                } else {
                                    launcher.launch(perm)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(24.dp),
                    ) {
                        Text(if (st.playing) "停止试听" else "试听音乐", fontSize = 14.sp)
                    }
                    OutlinedButton(
                        onClick = { st.applyPreset(0) },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, cs.outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
                    ) {
                        Text("重置为原声", fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
                // 底部手势条安全区：不加这段，最后一行按钮会被导航条压住
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }

        // ---------- 收缩后的小顶栏 ----------
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(cs.surface.copy(alpha = barAlpha))
        ) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    "音质优化",
                    Modifier.padding(start = 16.dp),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = cs.onSurface.copy(alpha = barAlpha),
                )
            }
        }

        // ---------- 右上角菜单 ----------
        Box(
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Box(
                Modifier
                    .padding(8.dp)
                    .size(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { showMenu = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("\u22EE", fontSize = 20.sp, color = cs.onSurfaceVariant)
            }
        }

        MoreMenu(
            expanded = showMenu,
            bg = cs.surfaceContainerHighest,
            text = cs.onSurface,
            onDismiss = { showMenu = false },
            items = listOf(
                "外观 · " + Ui.themeModeName(ctx) to { showAppearance = true },
                "重新检测环境" to {
                    scope.launch {
                        env = checkEnv(ctx)
                        st.refresh()
                    }
                },
                "关于本应用" to { showAbout = true },
            ),
        )
    }

    // ---------- 外观 ----------
    if (showAppearance) {
        AlertDialog(
            onDismissRequest = { showAppearance = false },
            title = { Text("外观", fontSize = 22.sp) },
            text = {
                Column {
                    Text("明暗", fontSize = 12.sp, color = cs.primary)
                    M3RadioRow("跟随系统", st.themeMode == Ui.MODE_SYSTEM, "随系统切换深色 / 浅色") {
                        st.updateThemeMode(Ui.MODE_SYSTEM)
                    }
                    M3RadioRow("浅色", st.themeMode == Ui.MODE_LIGHT, null) {
                        st.updateThemeMode(Ui.MODE_LIGHT)
                    }
                    M3RadioRow("深色", st.themeMode == Ui.MODE_DARK, null) {
                        st.updateThemeMode(Ui.MODE_DARK)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("界面风格", fontSize = 12.sp, color = cs.primary)
                    M3RadioRow("Material You", st.style == Ui.STYLE_M3, "跟随壁纸动态取色") {
                        st.updateStyle(Ui.STYLE_M3)
                        showAppearance = false
                    }
                    M3RadioRow("MIUIX", st.style == Ui.STYLE_MIUIX, "HyperOS 风格 · MIUI 蓝") {
                        st.updateStyle(Ui.STYLE_MIUIX)
                        showAppearance = false
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppearance = false }) { Text("关闭") }
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = cs.surfaceContainerHigh,
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("关于本应用", fontSize = 22.sp) },
            text = {
                Column {
                    Text("AudioEQ 音质优化  v" + appVersion(ctx), fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "通过系统的 DynamicsProcessing 做 10 段均衡，另带低音增强、响度补偿与防破音。\n\n"
                                + "· root 守护进程把效果器挂在全局音频输出（session 0）上\n"
                                + "· 需要安装配套 Magisk 模块并重启，否则不生效\n"
                                + "· 按住曲线上的频点上下拖动即可调整 10 段增益",
                        fontSize = 13.sp,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "作者：97数码 →",
                        fontSize = 14.sp,
                        color = cs.primary,
                        modifier = Modifier.clickable { openUrl(ctx, AUTHOR_HOME) },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("确定") }
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = cs.surfaceContainerHigh,
        )
    }

    val report = env
    if (report != null) {
        AlertDialog(
            onDismissRequest = { env = null },
            title = { Text(report.title, fontSize = 22.sp) },
            text = { Text(report.body, fontSize = 13.sp, color = cs.onSurfaceVariant) },
            confirmButton = {
                TextButton(onClick = { env = null }) { Text("知道了") }
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = cs.surfaceContainerHigh,
        )
    }

    if (showTracks) {
        AlertDialog(
            onDismissRequest = { showTracks = false },
            title = { Text("选择试听音乐", fontSize = 20.sp) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (noPerm) {
                        Text(
                            "未授权读取本地音乐，暂时只能试听内置曲目",
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    TrackRows(tracks, cs.onSurface, cs.onSurfaceVariant) { t ->
                        st.playTrack(t.uri, t.name)
                        showTracks = false
                        scope.launch {
                            delay(700)
                            st.refresh()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTracks = false }) { Text("取消") }
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = cs.surfaceContainerHigh,
        )
    }
}

@Composable
private fun M3Card(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun M3Section(text: String) {
    Text(
        text,
        Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun M3SliderRow(
    label: String,
    value: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    onFinished: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val a = if (enabled) 1f else 0.4f
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 15.sp, color = cs.onSurface.copy(alpha = a))
            Text("$value%", fontSize = 14.sp, color = cs.onSurfaceVariant.copy(alpha = a))
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            onValueChangeFinished = onFinished,
            enabled = enabled,
            valueRange = 0f..100f,
            // 不能给 steps：M3 会沿轨道画 100 个刻度点，看起来像一条虚线
        )
    }
}

@Composable
private fun M3Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) cs.secondaryContainer else Color.Transparent,
        border = if (selected) null else BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(
            Modifier.height(40.dp).padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (selected) {
                Text("\u2713", fontSize = 13.sp, color = cs.onSecondaryContainer)
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun M3RadioRow(
    title: String,
    selected: Boolean,
    summary: String?,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title, fontSize = 15.sp, color = cs.onSurface)
            if (summary != null) {
                Text(summary, fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
    }
}
