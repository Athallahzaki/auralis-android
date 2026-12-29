package me.auralis.client.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

data class AccentPalette(val key: String, val label: String, val seed: Color)

val AccentPalettes = listOf(
    AccentPalette("indigo", "Indigo", Color(0xFF6366F1)),
    AccentPalette("emerald", "Emerald", Color(0xFF10B981)),
    AccentPalette("rose", "Rose", Color(0xFFF43F5E)),
    AccentPalette("amber", "Amber", Color(0xFFF59E0B)),
    AccentPalette("teal", "Teal", Color(0xFF14B8A6))
)

private fun customScheme(key: String, dark: Boolean): ColorScheme = when (key) {
    "emerald" -> if (dark) darkColorScheme(
        primary = Color(0xFF34D399), onPrimary = Color(0xFF003824),
        primaryContainer = Color(0xFF005136), onPrimaryContainer = Color(0xFFA7F3D0),
        secondary = Color(0xFF6EE7B7)
    ) else lightColorScheme(
        primary = Color(0xFF059669), onPrimary = Color.White,
        primaryContainer = Color(0xFFD1FAE5), onPrimaryContainer = Color(0xFF064E3B),
        secondary = Color(0xFF0D9488)
    )
    "rose" -> if (dark) darkColorScheme(
        primary = Color(0xFFFB7185), onPrimary = Color(0xFF4C0519),
        primaryContainer = Color(0xFF881337), onPrimaryContainer = Color(0xFFFFE4E6),
        secondary = Color(0xFFFDA4AF)
    ) else lightColorScheme(
        primary = Color(0xFFE11D48), onPrimary = Color.White,
        primaryContainer = Color(0xFFFFE4E6), onPrimaryContainer = Color(0xFF881337),
        secondary = Color(0xFFBE123C)
    )
    "amber" -> if (dark) darkColorScheme(
        primary = Color(0xFFFBBF24), onPrimary = Color(0xFF451A03),
        primaryContainer = Color(0xFF78350F), onPrimaryContainer = Color(0xFFFEF3C7),
        secondary = Color(0xFFFCD34D)
    ) else lightColorScheme(
        primary = Color(0xFFD97706), onPrimary = Color.White,
        primaryContainer = Color(0xFFFEF3C7), onPrimaryContainer = Color(0xFF78350F),
        secondary = Color(0xFFB45309)
    )
    "teal" -> if (dark) darkColorScheme(
        primary = Color(0xFF2DD4BF), onPrimary = Color(0xFF042F2E),
        primaryContainer = Color(0xFF115E59), onPrimaryContainer = Color(0xFFCCFBF1),
        secondary = Color(0xFF5EEAD4)
    ) else lightColorScheme(
        primary = Color(0xFF0D9488), onPrimary = Color.White,
        primaryContainer = Color(0xFFCCFBF1), onPrimaryContainer = Color(0xFF115E59),
        secondary = Color(0xFF0F766E)
    )
    else -> if (dark) darkColorScheme(
        primary = Color(0xFF818CF8), onPrimary = Color(0xFF1E1B4B),
        primaryContainer = Color(0xFF312E81), onPrimaryContainer = Color(0xFFE0E7FF),
        secondary = Color(0xFFA5B4FC)
    ) else lightColorScheme(
        primary = Color(0xFF4F46E5), onPrimary = Color.White,
        primaryContainer = Color(0xFFE0E7FF), onPrimaryContainer = Color(0xFF1E1B4B),
        secondary = Color(0xFF6366F1)
    )
}

@Composable
fun YtmTheme(
    themeMode: String = "system",
    colorSchemeKey: String = "dynamic",
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val ctx = LocalContext.current
    val scheme = when {
        colorSchemeKey == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        colorSchemeKey == "dynamic" -> if (dark) darkColorScheme() else lightColorScheme()
        else -> customScheme(colorSchemeKey, dark)
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
