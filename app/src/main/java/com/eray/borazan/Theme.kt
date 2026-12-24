package com.eray.borazan

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val AvatarColors: List<Pair<Long, Long>> = listOf(
    0xFFFFC94A to 0xFFE0701A, 0xFFFF9A8B to 0xFFD8405F, 0xFF7BD3EA to 0xFF2F6FD0, 0xFF8BE3A9 to 0xFF1F8F6B, 0xFFC9A7FF to 0xFF6D45C9,
    0xFFFFB3D1 to 0xFFC43C8C, 0xFFB6E36A to 0xFF5E9420, 0xFF9FB4FF to 0xFF4450B8, 0xFFFFD6A0 to 0xFF9C5A2C, 0xFF9BE7E0 to 0xFF197F88,
)

/** Kişi adının yazı rengi: açık ve koyu zeminde okunaklı çiftler. */
private val nameLight = listOf(0xFF9A5200, 0xFFB3304C, 0xFF1F58B3, 0xFF14704F, 0xFF5B35B3, 0xFFA32870, 0xFF44700F, 0xFF38439E, 0xFF7E4520, 0xFF0F666E)
private val nameDark = listOf(0xFFFFC46B, 0xFFFF9C9C, 0xFF8CC8FF, 0xFF85E0B0, 0xFFCDB2FF, 0xFFFFABD3, 0xFFBDE57C, 0xFFAFBEFF, 0xFFF2C197, 0xFF90E3DC)

data class Accent(val name: String, val a: Color, val b: Color, val on: Color, val light: Color, val dark: Color)
val Accents = listOf(
    Accent("Pirinç", Color(0xFFFFC94A), Color(0xFFF0982A), Color(0xFF2B1800), Color(0xFF8F5200), Color(0xFFFFC24A)),
    Accent("Mercan", Color(0xFFFF9B85), Color(0xFFF2705F), Color(0xFF34090A), Color(0xFFB13A35), Color(0xFFFFA08F)),
    Accent("Okyanus", Color(0xFF7CC9FF), Color(0xFF4A9CF0), Color(0xFF001B36), Color(0xFF1A62AE), Color(0xFF8CCBFF)),
    Accent("Zümrüt", Color(0xFF85E3B2), Color(0xFF3FBE8A), Color(0xFF00251A), Color(0xFF12704D), Color(0xFF7FE0B0)),
    Accent("Leylak", Color(0xFFCDB2FF), Color(0xFFA886F5), Color(0xFF1C0A40), Color(0xFF6640BD), Color(0xFFCDB2FF)),
)

data class Look(val dark: Boolean, val accent: Accent, val other: Color, val dim: Color, val line: Color, val wall: Color) {
    val mine = Brush.linearGradient(listOf(accent.a, accent.b))
    fun nameColor(i: Int) = Color(if (dark) nameDark[Math.floorMod(i, 10)] else nameLight[Math.floorMod(i, 10)])
}
val LocalLook = staticCompositionLocalOf<Look> { error("tema yok") }

val Display = FontFamily(Font(R.font.bricolage_bold, FontWeight.Bold), Font(R.font.bricolage_extrabold, FontWeight.ExtraBold))
val Body = FontFamily(Font(R.font.figtree_regular), Font(R.font.figtree_medium, FontWeight.Medium), Font(R.font.figtree_semibold, FontWeight.SemiBold), Font(R.font.figtree_bold, FontWeight.Bold))

@Composable fun isDark() = when (Prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }

@Composable fun BorazanTheme(content: @Composable () -> Unit) {
    val dark = isDark(); val ac = Accents[Prefs.accent.coerceIn(0, Accents.size - 1)]
    val cs = if (dark) darkColorScheme(
        primary = ac.dark, onPrimary = ac.on, primaryContainer = Color(0xFF342B47), onPrimaryContainer = Color(0xFFF1EAFB), secondary = ac.dark, onSecondary = ac.on,
        secondaryContainer = Color(0xFF342B47), onSecondaryContainer = Color(0xFFF1EAFB),
        background = Color(0xFF130F1C), onBackground = Color(0xFFF1EAFB), surface = Color(0xFF130F1C), onSurface = Color(0xFFF1EAFB),
        surfaceVariant = Color(0xFF2A2339), onSurfaceVariant = Color(0xFFB7ACCB), surfaceContainerLowest = Color(0xFF0F0B17), surfaceContainerLow = Color(0xFF1B1627),
        surfaceContainer = Color(0xFF1F192D), surfaceContainerHigh = Color(0xFF272037), surfaceContainerHighest = Color(0xFF302842),
        outline = Color(0xFF7A6E92), outlineVariant = Color(0xFF352C49), error = Color(0xFFFF9C9C), onError = Color(0xFF3B0A0A))
    else lightColorScheme(
        primary = ac.light, onPrimary = Color.White, primaryContainer = Color(0xFFEAE2F6), onPrimaryContainer = Color(0xFF241A38), secondary = ac.light, onSecondary = Color.White,
        secondaryContainer = Color(0xFFEAE2F6), onSecondaryContainer = Color(0xFF241A38),
        background = Color(0xFFF6F3FA), onBackground = Color(0xFF241A38), surface = Color(0xFFF6F3FA), onSurface = Color(0xFF241A38),
        surfaceVariant = Color(0xFFE9E3F2), onSurfaceVariant = Color(0xFF665A7C), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFF0EAF7), surfaceContainerHighest = Color(0xFFE6DFF0),
        outline = Color(0xFF877B9C), outlineVariant = Color(0xFFDDD4E9), error = Color(0xFFB3261E), onError = Color.White)
    val look = Look(dark, ac, if (dark) Color(0xFF2A2339) else Color.White, cs.onSurfaceVariant, cs.outlineVariant, if (dark) Color(0xFF0F0B17) else Color(0xFFEDE7F5))
    fun d(s: Int, w: FontWeight = FontWeight.Bold) = TextStyle(fontFamily = Display, fontWeight = w, fontSize = s.sp, lineHeight = (s * 1.2f).sp)
    fun b(s: Int, w: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Body, fontWeight = w, fontSize = s.sp, lineHeight = (s * 1.36f).sp)
    val ty = Typography(displaySmall = d(38, FontWeight.ExtraBold), headlineLarge = d(32, FontWeight.ExtraBold), headlineMedium = d(26), headlineSmall = d(22), titleLarge = d(20),
        titleMedium = b(16, FontWeight.SemiBold), titleSmall = b(14, FontWeight.SemiBold), bodyLarge = b(16), bodyMedium = b(14), bodySmall = b(13),
        labelLarge = b(15, FontWeight.SemiBold), labelMedium = b(12, FontWeight.Medium), labelSmall = b(11, FontWeight.Medium))
    CompositionLocalProvider(LocalLook provides look) { MaterialTheme(colorScheme = cs, typography = ty, content = content) }
}

@Composable fun Face(emoji: String, color: Int, size: Dp, modifier: Modifier = Modifier, online: Boolean = false) {
    val (a, b) = AvatarColors[Math.floorMod(color, AvatarColors.size)]
    Box(modifier.size(size)) {
        Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Color(a), Color(b)))), Alignment.Center) {
            val fs = with(LocalDensity.current) { (size * .5f).toSp() }
            Text(emoji, fontSize = fs, lineHeight = fs * 1.15f)
        }
        if (online) Box(Modifier.align(Alignment.BottomEnd).offset(1.dp, 1.dp).size(size * .3f).clip(CircleShape).background(MaterialTheme.colorScheme.background), Alignment.Center) {
            Box(Modifier.size(size * .2f).clip(CircleShape).background(Color(0xFF34C77B)))
        }
    }
}

/** Ana düğme: seçilen vurgu renginde. */
@Composable fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = RoundedCornerShape(18.dp), content: @Composable RowScope.() -> Unit) {
    val a = LocalLook.current.accent
    androidx.compose.material3.Button(onClick, modifier, enabled, shape, ButtonDefaults.buttonColors(containerColor = a.b, contentColor = a.on), content = content)
}
