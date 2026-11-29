package com.schedule.hdu.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 参考图是低饱和、白底、浅灰分隔线；这里固定浅色，不做动态取色，避免色块被系统主题带偏。 */
private val TimetableColors = lightColorScheme(
    primary = Color(0xFF4E6E9E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4EDF8),
    onPrimaryContainer = Color(0xFF1E3554),
    secondary = Color(0xFF7E8FA3),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDF1F5),
    onSecondaryContainer = Color(0xFF3A4653),
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF20242A),
    surface = Color.White,
    surfaceVariant = Color(0xFFF2F3F5),
    surfaceTint = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    onSurface = Color(0xFF20242A),
    onSurfaceVariant = Color(0xFF5D6673),
    outline = Color(0xFFE1E4E8),
    error = Color(0xFFB3261E)
)

@Composable
fun TimetableTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TimetableColors,
        typography = Typography,
        content = content
    )
}
