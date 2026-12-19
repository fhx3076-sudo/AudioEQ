package com.audioeq

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiuixScreen(st: AppState) {
    val cs = MiuixTheme.colorScheme
    val ts = MiuixTheme.textStyles
    val ctx = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = "音质优化",
                largeTitle = "音质优化",
                subtitle = "全局音频引擎 · 10 段均衡",
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = { showMenu = true }) {
                        Text("\u22EE", fontSize = 20.sp, color = cs.onBackground)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
        ) {
            // ---------- 状态 ----------
            Card(
                insideMargin = CardInset,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(top = 6.dp)
                    .fillMaxWidth()
            ) {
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
                            color = cs.onBackground,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (st.daemonOn) "10 段均衡 · 低音 · 响度 · 所有应用生效"
                            else "未检测到守护进程，请确认模块已安装并重启",
                            fontSize = 12.sp,
                            color = cs.onBackgroundVariant,
                        )
                        if (!st.enabled) {
                            Spacer(Modifier.height(3.dp))
                            Text("音效已关闭", fontSize = 12.sp, color = cs.error)
                        }
                    }
                }
            }

            // ---------- 输出 ----------
            SmallTitle("输出")
            Card(Modifier.padding(horizontal = 12.dp).fillMaxWidth(), insideMargin = CardInset) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("音效总开关", fontSize = 16.sp, color = cs.onBackground)
                        Spacer(Modifier.height(3.dp))
                        Text("关闭后立即恢复原声", fontSize = 13.sp, color = cs.onBackgroundVariant)
                    }
                    Switch(checked = st.enabled, onCheckedChange = { st.updateEnabled(it) })
                }
            }

            // ---------- 音效增强 ----------
            SmallTitle("音效增强")
            Card(Modifier.padding(horizontal = 12.dp).fillMaxWidth(), insideMargin = CardInset) {
                MiuixSliderRow("低音增强", st.bass, st.enabled, { st.updateBass(it) }) { st.commit() }
                Spacer(Modifier.height(10.dp))
                MiuixSliderRow("响度补偿", st.loud, st.enabled, { st.updateLoud(it) }) { st.commit() }
                Spacer(Modifier.height(10.dp))
                MiuixSliderRow("防破音", st.virtual, st.enabled, { st.updateVirtual(it) }) { st.commit() }
            }

            // ---------- 均衡器 ----------
            SmallTitle("均衡器")
            Card(Modifier.padding(horizontal = 12.dp).fillMaxWidth(), insideMargin = CardInset) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "均衡曲线",
                        Modifier.weight(1f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = cs.onBackground,
                    )
                    Text(
                        st.sceneText(),
                        fontSize = 12.sp,
                        color = if (st.preset < 0) cs.primary else cs.onBackgroundVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                CurveBox(
                    st = st,
                    colors = CurveColors(
                        surfaceContainer = cs.surfaceContainer,
                        onSurfaceVariant = cs.onBackgroundVariant,
                        primary = cs.primary,
                        onSurface = cs.onBackground,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ---------- 预设 ----------
            SmallTitle("音效预设")
            val listState = rememberLazyListState()
            LaunchedEffect(st.preset) {
                if (st.preset >= 0) listState.animateScrollToItem(st.preset)
            }
            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Presets.size) { i ->
                    MiuixChip(
                        text = Presets.names[i],
                        selected = st.preset == i,
                        onClick = { st.applyPreset(i) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "点一下套用参数，按住曲线上的频点可上下微调",
                Modifier.padding(horizontal = 16.dp),
                fontSize = 12.sp,
                color = cs.onBackgroundVariant.copy(alpha = if (st.enabled) 1f else 0.4f),
            )

            // ---------- 底部动作 ----------
            Row(
                Modifier.padding(horizontal = 12.dp).padding(top = 18.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                    modifier = Modifier.weight(1f),
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        if (st.playing) "停止试听" else "试听音乐",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = { st.applyPreset(0) },
                    modifier = Modifier.weight(1f),
                    minHeight = 44.dp,
                    colors = ButtonDefaults.buttonColors(),
                ) {
                    Text("重置为原声", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // ---------- 菜单 ----------
        MoreMenu(
            expanded = showMenu,
            bg = cs.surfaceContainerHighest,
            text = cs.onBackground,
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

        // ---------- 外观 ----------
        OverlayDialog(
            show = showAppearance,
            title = "外观",
            onDismissRequest = { showAppearance = false },
            content = {
                Column {
                    DialogBody {
                    GroupLabel("明暗")
                    // 三档并成一个分段行：横屏下对话框只有 2/3 屏高，竖排三行会把风格项挤出可视区
                    Row(
                        Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiuixChip("跟随系统", st.themeMode == Ui.MODE_SYSTEM) {
                            st.updateThemeMode(Ui.MODE_SYSTEM)
                        }
                        MiuixChip("浅色", st.themeMode == Ui.MODE_LIGHT) {
                            st.updateThemeMode(Ui.MODE_LIGHT)
                        }
                        MiuixChip("深色", st.themeMode == Ui.MODE_DARK) {
                            st.updateThemeMode(Ui.MODE_DARK)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    GroupLabel("界面风格")
                    MiuixOption("Material You", "跟随壁纸动态取色", st.style == Ui.STYLE_M3) {
                        st.updateStyle(Ui.STYLE_M3)
                        showAppearance = false
                    }
                    MiuixOption("MIUIX", "HyperOS 风格 · MIUI 蓝", st.style == Ui.STYLE_MIUIX) {
                        st.updateStyle(Ui.STYLE_MIUIX)
                        showAppearance = false
                    }
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { showAppearance = false },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 42.dp,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text("关闭", fontSize = 15.sp)
                    }
                }
            },
        )

        // ---------- 关于 ----------
        OverlayDialog(
            show = showAbout,
            title = "关于本应用",
            summary = "AudioEQ 音质优化  v" + appVersion(ctx),
            onDismissRequest = { showAbout = false },
            content = {
                Column {
                    DialogBody {
                    Text(
                        "通过系统的 DynamicsProcessing 做 10 段均衡，另带低音增强、响度补偿与防破音。\n\n"
                                + "· root 守护进程把效果器挂在全局音频输出（session 0）上，所有应用的声音都会经过处理\n"
                                + "· 需要安装配套 Magisk 模块并重启，否则不生效\n"
                                + "· 按住曲线上的频点上下拖动即可调整 10 段增益，点预设一键套用\n"
                                + "· 界面提供两套风格：Material You 跟随壁纸取色，MIUIX 为 HyperOS 风格",
                        fontSize = 13.sp,
                        color = cs.onBackground,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "作者：97数码 →",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = cs.primary,
                        modifier = Modifier.clickable {
                            openUrl(ctx, AUTHOR_HOME)
                        },
                    )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { showAbout = false },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 42.dp,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text("确定", fontSize = 15.sp)
                    }
                }
            },
        )

        // ---------- 环境检测 ----------
        val report = env
        OverlayDialog(
            show = report != null,
            title = report?.title ?: "环境",
            onDismissRequest = { env = null },
            content = {
                Column {
                    DialogBody {
                    Text(report?.body ?: "", fontSize = 13.sp, color = cs.onBackground)
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { env = null },
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 42.dp,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        Text("知道了", fontSize = 15.sp)
                    }
                }
            },
        )

        // ---------- 试听列表 ----------
        OverlayDialog(
            show = showTracks,
            title = "选择试听音乐",
            summary = if (noPerm) "未授权读取本地音乐，暂时只能试听内置曲目" else null,
            onDismissRequest = { showTracks = false },
            content = {
                Column {
                    DialogBody {
                    TrackRows(tracks, cs.onBackground, cs.onBackgroundVariant) { t ->
                        st.playTrack(t.uri, t.name)
                        showTracks = false
                        scope.launch {
                            delay(700)
                            st.refresh()
                        }
                    }
                    }
                }
            },
        )
    }
}

/**
 * 对话框正文：miuix 在大屏下把对话框压到窗口 2/3 高，内容超出会被直接裁掉，
 * 所以正文自己变成可滚动区域，按钮固定在底部。
 */
@Composable
private fun ColumnScope.DialogBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        content = content,
    )
}

@Composable
private fun MiuixSliderRow(
    label: String,
    value: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    onFinished: () -> Unit,
) {
    val cs = MiuixTheme.colorScheme
    val a = if (enabled) 1f else 0.4f
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f),
                fontSize = 15.sp,
                color = cs.onBackground.copy(alpha = a),
            )
            Text("$value%", fontSize = 14.sp, color = cs.onBackgroundVariant.copy(alpha = a))
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            onValueChangeFinished = onFinished,
            enabled = enabled,
            valueRange = 0f..100f,
            steps = 99,
        )
    }
}

@Composable
private fun MiuixChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MiuixTheme.colorScheme
    Row(
        Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) cs.primary else cs.secondary)
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Text("\u2713", fontSize = 13.sp, color = cs.onPrimary)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) cs.onPrimary else cs.onBackground,
        )
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        Modifier.padding(start = 4.dp, top = 4.dp, bottom = 6.dp),
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
    )
}

@Composable
private fun MiuixOption(
    title: String,
    summary: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cs = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = cs.onBackground)
            if (summary != null) {
                Spacer(Modifier.height(2.dp))
                Text(summary, fontSize = 12.sp, color = cs.onBackgroundVariant)
            }
        }
        if (selected) {
            Text("\u2713", fontSize = 16.sp, color = cs.primary)
        } else {
            Spacer(Modifier.size(16.dp))
        }
    }
}/** miuix Card 默认 insideMargin 为 0，必须自己给，否则文字贴边、卡片被压扁 */
private val CardInset = PaddingValues(horizontal = 16.dp, vertical = 14.dp)


