package com.audioeq

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLight

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            val st = remember { AppState(this) }
            val dark = st.dark

            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView)
                    .isAppearanceLightStatusBars = !dark
                WindowCompat.getInsetsController(window, window.decorView)
                    .isAppearanceLightNavigationBars = !dark
                window.decorView.setBackgroundColor(
                    if (st.style == Ui.STYLE_MIUIX) {
                        (if (dark) miuixDark().surface else miuixLight().surface).toArgb()
                    } else {
                        Ui.theme(this).surface
                    }
                )
            }

            if (st.style == Ui.STYLE_MIUIX) {
                MiuixTheme(colors = if (dark) miuixDark() else miuixLight()) {
                    MiuixScreen(st)
                }
            } else {
                MaterialTheme(colorScheme = m3Colors(dark)) {
                    M3Screen(st)
                }
            }
        }
    }
}

/** 把原来 Ui 里算好的 M3 取色结果映射成 material3 的 ColorScheme */
@Composable
private fun m3Colors(dark: Boolean): androidx.compose.material3.ColorScheme {
    val ctx = LocalContext.current
    val t = remember(dark, ctx) { Ui.theme(ctx) }
    fun c(v: Int) = Color(v)
    return if (dark) {
        darkColorScheme(
            primary = c(t.primary), onPrimary = c(t.onPrimary),
            primaryContainer = c(t.primaryContainer), onPrimaryContainer = c(t.onPrimaryContainer),
            secondary = c(t.secondary), onSecondary = c(t.onSecondary),
            secondaryContainer = c(t.secondaryContainer), onSecondaryContainer = c(t.onSecondaryContainer),
            tertiary = c(t.tertiary), onTertiary = c(t.onTertiary),
            tertiaryContainer = c(t.tertiaryContainer), onTertiaryContainer = c(t.onTertiaryContainer),
            background = c(t.surface), onBackground = c(t.onSurface),
            surface = c(t.surface), onSurface = c(t.onSurface),
            surfaceVariant = c(t.surfaceContainerHighest), onSurfaceVariant = c(t.onSurfaceVariant),
            surfaceContainerLowest = c(t.surfaceContainerLowest),
            surfaceContainerLow = c(t.surfaceContainerLow),
            surfaceContainer = c(t.surfaceContainer),
            surfaceContainerHigh = c(t.surfaceContainerHigh),
            surfaceContainerHighest = c(t.surfaceContainerHighest),
            outline = c(t.outline), outlineVariant = c(t.outlineVariant),
            error = c(t.error), onError = c(t.onError),
            errorContainer = c(t.errorContainer), onErrorContainer = c(t.onErrorContainer),
            inverseSurface = c(t.inverseSurface), inverseOnSurface = c(t.inverseOnSurface),
            inversePrimary = c(t.inversePrimary),
        )
    } else {
        lightColorScheme(
            primary = c(t.primary), onPrimary = c(t.onPrimary),
            primaryContainer = c(t.primaryContainer), onPrimaryContainer = c(t.onPrimaryContainer),
            secondary = c(t.secondary), onSecondary = c(t.onSecondary),
            secondaryContainer = c(t.secondaryContainer), onSecondaryContainer = c(t.onSecondaryContainer),
            tertiary = c(t.tertiary), onTertiary = c(t.onTertiary),
            tertiaryContainer = c(t.tertiaryContainer), onTertiaryContainer = c(t.onTertiaryContainer),
            background = c(t.surface), onBackground = c(t.onSurface),
            surface = c(t.surface), onSurface = c(t.onSurface),
            surfaceVariant = c(t.surfaceContainerHighest), onSurfaceVariant = c(t.onSurfaceVariant),
            surfaceContainerLowest = c(t.surfaceContainerLowest),
            surfaceContainerLow = c(t.surfaceContainerLow),
            surfaceContainer = c(t.surfaceContainer),
            surfaceContainerHigh = c(t.surfaceContainerHigh),
            surfaceContainerHighest = c(t.surfaceContainerHighest),
            outline = c(t.outline), outlineVariant = c(t.outlineVariant),
            error = c(t.error), onError = c(t.onError),
            errorContainer = c(t.errorContainer), onErrorContainer = c(t.onErrorContainer),
            inverseSurface = c(t.inverseSurface), inverseOnSurface = c(t.inverseOnSurface),
            inversePrimary = c(t.inversePrimary),
        )
    }
}
