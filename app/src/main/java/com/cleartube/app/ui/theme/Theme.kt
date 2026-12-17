package com.cleartube.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cleartube.app.data.ThemeMode

val Brand = Color(0xFFE5383B)

private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    secondary = Color(0xFF5B5F66), tertiary = Color(0xFF2A7DE1),
    background = Color(0xFFFBFAFA), surface = Color(0xFFFBFAFA),
    surfaceContainer = Color(0xFFF1EFEF), surfaceContainerHigh = Color(0xFFEAE8E8),
)
private val Dark = darkColorScheme(
    primary = Brand, onPrimary = Color.White,
    secondary = Color(0xFFB8B8C0), tertiary = Color(0xFF8EC1FF),
    background = Color(0xFF0A0A0C), surface = Color(0xFF0A0A0C), onSurface = Color(0xFFF2F2F4),
    onSurfaceVariant = Color(0xFF9C9CA6),
    surfaceContainerLowest = Color(0xFF070708), surfaceContainerLow = Color(0xFF111114),
    surfaceContainer = Color(0xFF16161A), surfaceContainerHigh = Color(0xFF1F1F24), surfaceContainerHighest = Color(0xFF29292F),
    secondaryContainer = Color(0xFF2A2A30), onSecondaryContainer = Color.White,
)

@Composable
fun ClearTubeTheme(mode: ThemeMode, dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val ctx = LocalContext.current
    var scheme = when {
        dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    if (mode == ThemeMode.AMOLED) {
        scheme = scheme.copy(background = Color.Black, surface = Color.Black, surfaceContainer = Color(0xFF121212))
    }
    val base = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = base.copy(
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineHeight = 21.sp),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
        ),
        content = content,
    )
}
