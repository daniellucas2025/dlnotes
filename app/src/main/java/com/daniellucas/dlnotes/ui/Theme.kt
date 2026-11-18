package com.daniellucas.dlnotes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Paleta inspirada no visual One UI (azul suave, fundos neutros, cantos bem arredondados)
private val OneBlue = Color(0xFF3E91FF)
private val OneBlueDark = Color(0xFF7DB2FF)

private val OneUiShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(34.dp),
)

@Composable
fun DLTheme(themeMode: String = "SYSTEM", themePalette: String = "BLUE", content: @Composable () -> Unit) {
    val sysDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> sysDark
    }
    val pal = when (themePalette) {
        "PURPLE" -> listOf(
            Color(0xFF7C3AED), Color(0xFFA78BFA),
            Color(0xFFEDE9FE), Color(0xFF3B2475),
            Color(0xFF2E1065), Color(0xFFEDE9FE)
        )
        "GREEN" -> listOf(
            Color(0xFF059669), Color(0xFF34D399),
            Color(0xFFD1FAE5), Color(0xFF064E3B),
            Color(0xFF022C22), Color(0xFFD1FAE5)
        )
        "GRAPHITE" -> listOf(
            Color(0xFF334155), Color(0xFF94A3B8),
            Color(0xFFE2E8F0), Color(0xFF1E293B),
            Color(0xFF0F172A), Color(0xFFE2E8F0)
        )
        else -> listOf(
            OneBlue, OneBlueDark,
            Color(0xFFD9E8FF), Color(0xFF1E3A5F),
            Color(0xFF0B2A52), Color(0xFFD6E6FF)
        )
    }
    val pLight = pal[0]; val pDark = pal[1]
    val pcLight = pal[2]; val pcDark = pal[3]
    val opcLight = pal[4]; val opcDark = pal[5]
    val scheme = if (dark) darkColorScheme(
        primary = pDark, onPrimary = Color(0xFF0A111A),
        primaryContainer = pcDark, onPrimaryContainer = opcDark,
        secondary = pDark.copy(alpha = 0.85f), background = Color(0xFF000000), onBackground = Color(0xFFEDEDED),
        surface = Color(0xFF121212), onSurface = Color(0xFFEDEDED),
        surfaceVariant = Color(0xFF242424), onSurfaceVariant = Color(0xFFB8B8B8),
        surfaceContainer = Color(0xFF1A1A1A), surfaceContainerHigh = Color(0xFF242424),
        secondaryContainer = pcDark.copy(alpha = 0.7f), onSecondaryContainer = opcDark,
    ) else lightColorScheme(
        primary = pLight, onPrimary = Color.White,
        primaryContainer = pcLight, onPrimaryContainer = opcLight,
        secondary = pLight.copy(alpha = 0.8f), background = Color(0xFFF6F6F6), onBackground = Color(0xFF1A1A1A),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFFEDEDED), onSurfaceVariant = Color(0xFF5E5E5E),
        surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFF0F0F0),
        secondaryContainer = pcLight.copy(alpha = 0.75f), onSecondaryContainer = opcLight,
    )
    MaterialTheme(colorScheme = scheme, shapes = OneUiShapes, content = content)
}

/** Paleta de cores de nota (0 = padrão do tema). */
val NoteColors = listOf(
    Color.Unspecified, Color(0xFFFFF59D), Color(0xFFA5D6A7), Color(0xFF90CAF9),
    Color(0xFFF48FB1), Color(0xFFFFCC80), Color(0xFFCE93D8),
)

/** Paleta de cores de pasta (0 = padrão do tema). */
val FolderColors = listOf(
    Color.Unspecified, Color(0xFF2563EB), Color(0xFF14B8A6), Color(0xFF16A34A),
    Color(0xFFEAB308), Color(0xFFF97316), Color(0xFFDC2626), Color(0xFF9333EA), Color(0xFFEC4899),
)

data class NoteCoverStyle(val name: String, val top: Color, val bottom: Color, val spine: Color)

/** Capas de caderno estilo Samsung Notes (0 = sem capa). */
val NoteCovers = listOf(
    NoteCoverStyle("Sem capa", Color.Unspecified, Color.Unspecified, Color.Unspecified),
    NoteCoverStyle("Índigo", Color(0xFF4338CA), Color(0xFF312E81), Color(0xFF1E1B4B)),
    NoteCoverStyle("Esmeralda", Color(0xFF10B981), Color(0xFF047857), Color(0xFF064E3B)),
    NoteCoverStyle("Terracota", Color(0xFFF97316), Color(0xFFC2410C), Color(0xFF7C2D12)),
    NoteCoverStyle("Grafite", Color(0xFF475569), Color(0xFF1E293B), Color(0xFF0F172A)),
    NoteCoverStyle("Lavanda", Color(0xFFA855F7), Color(0xFF7E22CE), Color(0xFF4C1D95)),
    NoteCoverStyle("Dourado", Color(0xFFEAB308), Color(0xFFB45309), Color(0xFF78350F)),
    NoteCoverStyle("Oceano", Color(0xFF0EA5E9), Color(0xFF0369A1), Color(0xFF0C4A6E)),
    NoteCoverStyle("Vinho", Color(0xFFE11D48), Color(0xFF9F1239), Color(0xFF4C0519)),
)
