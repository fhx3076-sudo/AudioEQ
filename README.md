# 音质优化 AudioEQ

基于 **Magisk + Android `DynamicsProcessing`** 的系统级 10 段均衡器。  
由一个 Android 客户端（Kotlin / Jetpack Compose）和一个 Magisk 模块（root 守护进程）组成。

> 客户端 **v4.1**（versionCode 41） · Magisk 模块 **v2.6**（versionCode 8） · 作者：97数码

![MIUIX 深色](docs/screenshots/01-miuix-dark.png)

## 它是怎么工作的

```
┌─────────────────────────────┐        ┌──────────────────────────────────────────┐
│  Android 客户端 (Compose)     │        │  Magisk 模块（开机 late_start 拉起）        │
│  开关 / 滑块 / 10 段曲线       │        │  root 守护进程 com.audioeq.EqDaemon        │
│  预设 / 外观 / 试听           │        │  DynamicsProcessing(session 0)           │
│         │ 写 eq.conf         │        │  LoundnessEnhancer                       │
└─────────┼───────────────────┘        └────────────────▲─────────────────────────┘
          ▼                                              │ 每 300ms 读一次
   /data/data/com.audioeq/files/eq.conf ────────────────┘
   （App 私有目录，写自己的文件不需要权限；root 进程直接读，无需反复 su）
```

- **DynamicsProcessing** 是系统自带的效果库（`libdynproc.so`），注册在 `/vendor/etc/audio_effects.xml`，不做 headroom 补偿，正负增益都真实生效。
- 守护进程以 root（uid 0）在 **session 0（全局输出混音）** 上挂效果器，因此对所有应用的声音生效，而不是只对某一个播放会话。
- 普通应用拿不到 session 0，所以全局生效需要 **root + Magisk 模块**；没装模块时界面仍可正常使用（环境检测会提示缺少模块/root）。
- 守护进程每 2 秒刷新 `/data/data/com.audioeq/files/daemon.status`，App 靠它判断守护进程是否存活；看门狗每 30 秒检查一次，掉线自动拉起。

## 功能

### 均衡器
- **10 段均衡**：31 / 62 / 125 / 250 / 500 / 1K / 2K / 4K / 8K / 16K Hz，范围 **±15 dB**，与 ColorOS 那套刻度对齐。
- **曲线编辑器**：10 个频点可直接拖动，实时数值反馈、平滑贝塞尔曲线；只有按在频点附近才拦截触摸，其余区域正常滚动页面。
- **8 套预设**（原声 + 7 套）：

  | 预设 | 场景 | 10 段增益（dB，31Hz→16KHz） |
  |---|---|---|
  | 原声 | 未做任何调整 | 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 |
  | 全景环绕重低音 | 电音 · 观影 | 5, 4, 3, -2, -3, -4, -6, -3, -2, 6 |
  | 三分频高解析 | 古典 · 交响 | 6, 5, 4, -1, -2, -3, -1, 2, -1, 4 |
  | 柔和久听均衡 | 通勤 · 久听 | 2, 1, 0, -1, -1, 0, 1, 2, 2, 3 |
  | 前置突出人声 | 独唱 · 播客 | 0, -1, -2, 1, 3, 4, 3, 2, 1, 0 |
  | 温润均衡人声 | 民谣 · 慢歌 | 1, 1, 1, -1, -1, 1, 2, 2, 1, 2 |
  | 杜比哈曼超清 | 网友配方 · 清亮 | 6, 5, 5, 3, 1, 0, 0, -2, 3, 4 |
  | 小众私藏音效 | 网友配方 · 百搭 | 4, 5, 6, 6, -4, -4, -3, 1, 1, 0 |

### 音效增强（0–100）
- **低音增强**：叠加在 31Hz / 62Hz 两段的低频提升。
- **响度补偿**：通过 `LoudnessEnhancer` 提升整体响度。
- **防破音**：对提升过的信号做余量限制，避免削波。

### 界面
- **两套界面风格**，可在外观设置中切换：
  - **Material You**：Material 3，动态取色（优先跟随系统壁纸主色，取不到时从内置图取色），浅/深/跟随系统。
  - **MIUIX**：使用官方 [`top.yukonga.miuix.kmp:miuix-ui`](https://github.com/compose-miuix-ui/miuix) 组件库（超大圆角超椭圆卡片、49×28 开关、28dp 胶囊滑块、`TopAppBar(expandable)` 大标题自动收缩、`SmallTitle` 分组标题、`OverlayDialog` 等），同样支持浅/深/跟随系统。
- **外观设置对话框**：明暗三档（跟随系统 / 浅色 / 深色）+ 风格两档（Material You / MIUIX）。
- **右上角菜单**：外观设置 / 重新检测环境 / 关于本应用（弹簧弹出动效，锚定右上角）。
- **环境检测**：判断 root 是否授权、模块是否安装、守护进程是否运行，并给出对应处理建议。
- **试听**：读取本机音乐列表（MediaStore）选歌播放；没有权限或没有本地音乐时退回内置试听曲。

### Magisk 模块
- 开机自动拉起守护进程（`service.sh`），看门狗 30 秒巡检；
- 提供 `apply.sh` 命令行调试脚本，可不经界面直接改 eq.conf；
- 卸载时清理守护进程与 `/data/adb/audioeq`。

## 截图

| MIUIX 深色首屏 | MIUIX 浅色首屏 | MIUIX 菜单 |
|---|---|---|
| ![](docs/screenshots/01-miuix-dark.png) | ![](docs/screenshots/02-miuix-light.png) | ![](docs/screenshots/03-miuix-menu.png) |

| MIUIX 深色外观 | Material 3 浅色首屏 | Material 3 深色曲线 |
|---|---|---|
| ![](docs/screenshots/04-miuix-dark-appearance.png) | ![](docs/screenshots/05-m3-light.png) | ![](docs/screenshots/06-m3-dark-eq.png) |

| Material 3 深色外观 | Material 3 浅色试听列表 |
|---|---|
| ![](docs/screenshots/07-m3-dark-appearance.png) | ![](docs/screenshots/08-m3-light-tracks.png) |

## 安装

1. 安装客户端 APK（任选其一）：
   - 下载本仓库 [Releases](https://github.com/fhx3076-sudo/AudioEQ/releases/tag/v4.1) 里的 `AudioEQ-v4.1.apk`；
   - 或自行构建（见下文）。
2. 在 Magisk 中刷入 `AudioEQ-Magisk-v2.6.zip`（Magisk → 模块 → 从本地安装）。
3. 重启设备。
4. 打开 App，右上角菜单 →「重新检测环境」，看到「环境检测通过」即说明全局引擎已在运行。

> 发行版使用 `keystore/debug.keystore`（CN=AudioEQ）签名，方便直接覆盖升级；这是公开的调试证书，仅用于自用/升级兼容。

## 构建

### 客户端（Gradle）

环境要求：

| 项 | 版本 |
|---|---|
| JDK | 21 |
| Gradle | 9.x（仓库未带 wrapper，用本机 Gradle 即可） |
| Android SDK Platform | **android-37.2**（`compileSdk = 37` + `compileSdkMinor = 2`） |
| Android Build-Tools | 37.0.0 |
| AGP | 9.5.3（内置 Kotlin，**不要**再应用 `org.jetbrains.kotlin.android`） |
| Compose 编译器插件 | 2.5.0 |
| 主要依赖 | `androidx.compose.material3:1.5.0`、`androidx.activity:activity-compose:1.13.0`、`top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06`（及 squircle / icons-symbol） |

```bash
cd app
gradle :app:assembleRelease
# 产物: app/app/build/outputs/apk/release/app-release.apk
```

`local.properties` 里的 `sdk.dir` 按自己机器改。

### Magisk 模块

模块里带的守护进程 APK 就是客户端 APK 本身（`com.audioeq.EqDaemon` 编译在里面），所以直接用上一步的 APK：

```bash
cd module
./build_module.sh ../app/app/build/outputs/apk/release/app-release.apk dist/AudioEQ-Magisk-v2.6.zip
```

## 目录结构

```
AudioEQ/
├── app/                          # 客户端 Gradle 工程
│   ├── settings.gradle.kts
│   ├── build.gradle.kts
│   └── app/
│       ├── build.gradle.kts
│       └── src/main/
│           ├── AndroidManifest.xml
│           ├── java/com/audioeq/   # 音频引擎与服务（Java）
│           │   ├── EqDaemon.java            # 守护进程：DynamicsProcessing / LoudnessEnhancer
│           │   ├── AudioEqService.java      # 读写 eq.conf / daemon.status
│           │   ├── AudioEqForegroundService.java  # 试听前台服务
│           │   ├── EnvCheck.java            # root / 模块 / 守护进程检测
│           │   ├── EqCurveView.java         # 10 段曲线编辑器 View
│           │   └── Ui.java                  # Material You 取色引擎（OKLab / Monet）
│           ├── kotlin/com/audioeq/ # 界面（Compose）
│           │   ├── MainActivity.kt
│           │   ├── AppState.kt              # 状态、预置、偏好读写
│           │   ├── MiuixScreen.kt           # MIUIX 风格界面
│           │   ├── M3Screen.kt              # Material You 风格界面
│           │   └── Common.kt                # 共用组件（曲线容器、菜单、环境检测等）
│           ├── res/                         # 图标与主题
│           └── assets/                      # 内置试听曲 test.flac、取色兜底图 bg.jpg
├── module/                       # Magisk 模块源码
│   ├── magisk/
│   │   ├── module.prop
│   │   ├── service.sh            # 开机拉起守护进程 + 看门狗
│   │   ├── post-fs-data.sh
│   │   ├── uninstall.sh
│   │   └── apply.sh              # 命令行调试脚本
│   └── build_module.sh           # 打包模块 zip
├── keystore/debug.keystore       # 发行版签名证书（公开调试证书）
└── docs/screenshots/             # 截图
```

## 注意事项 / 已知限制

- 全局生效必须 **Magisk root + 模块且重启**；仅安装 APK 时设置会保存但不会影响其他应用。
- 守护进程只读写 `/data/data/com.audioeq/files/` 下的 `eq.conf`、`daemon.status`，日志在 `/data/adb/audioeq/`。
- 仅支持 Android 7.0+（minSdk 24）；`DynamicsProcessing` 建议 Android 9+ 才稳定。
- 外观对话框在大屏横屏下受 miuix `DialogContentLayout` 限制（高度为窗口 2/3），内容较多时可滚动。

## 致谢

- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) — MIUIX 风格组件库。
- Jetpack Compose / Material 3、Android `DynamicsProcessing`。

---

作者：97数码 · 如果它让你的设备听起来更舒服，欢迎点个 Star。
