package app.routesight.mobile

import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * App-wide preferences. Snapshot state, so every screen (and Canvas drawing) updates the moment one changes.
 * Persisted in SharedPreferences "floor".
 */
object AppSettings {
    /** "system", "light" or "dark". */
    var theme by mutableStateOf("system")
    var largeText by mutableStateOf(false)
    var sound by mutableStateOf(true)
    var vibrate by mutableStateOf(true)
    /** "en" or "hi". */
    var language by mutableStateOf("en")
    /** Resolved each frame from [theme] and the system setting. */
    var dark by mutableStateOf(false)
        internal set

    fun load(p: SharedPreferences) {
        theme = p.getString("theme", "system") ?: "system"
        largeText = p.getBoolean("largeText", false)
        sound = p.getBoolean("sound", true)
        vibrate = p.getBoolean("vibrate", true)
        language = p.getString("language", "en") ?: "en"
    }
    fun save(p: SharedPreferences) {
        p.edit().putString("theme", theme).putBoolean("largeText", largeText).putBoolean("sound", sound)
            .putBoolean("vibrate", vibrate).putString("language", language).apply()
    }
}

private val d get() = AppSettings.dark

/** Brand green. Used for backgrounds, filled buttons and text on mint. Same in both themes. */
val forest = Color(0xff10392f)
val forestLight = Color(0xff1f5646)
val mint = Color(0xffc1efa3)
val rust: Color get() = if (d) Color(0xffef8a6b) else Color(0xffa44429)
val sky = Color(0xff327fa5)
val amber = Color(0xffdc8c39)
val rack = Color(0xff52645c)
val floorTile = Color(0xfff7faf4)

/** Text and icons on ordinary surfaces: brand green in light mode, mint in dark mode. */
val accent: Color get() = if (d) mint else forest
val paper: Color get() = if (d) Color(0xff0e1512) else Color(0xfff4f6ef)
val surface: Color get() = if (d) Color(0xff18211d) else Color.White
val hairline: Color get() = if (d) Color(0xff2b3833) else Color(0xffdce3d9)
val muted: Color get() = if (d) Color(0xffa5b5ac) else Color(0xff56645d)
val ink: Color get() = if (d) Color(0xffe6eee8) else Color(0xff17201c)
/** Neutral chip / track background. */
val chip: Color get() = if (d) Color(0xff26322d) else Color(0xffeef2ea)
val track: Color get() = if (d) Color(0xff2b3833) else Color(0xffe3e9e1)

private val lightScheme = lightColorScheme(
    primary = forest, onPrimary = Color.White,
    primaryContainer = mint, onPrimaryContainer = forest,
    secondary = forest, onSecondary = Color.White,
    secondaryContainer = mint, onSecondaryContainer = forest,
    background = Color(0xfff4f6ef), onBackground = Color(0xff17201c),
    surface = Color.White, onSurface = Color(0xff17201c),
    surfaceVariant = Color(0xffe8eee5), onSurfaceVariant = Color(0xff56645d),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xfff3f6f1), surfaceContainerHighest = Color(0xffe8eee5),
    outline = Color(0xffb3c1b2), outlineVariant = Color(0xffdce3d9),
    error = Color(0xffa44429), onError = Color.White,
)
private val darkScheme = darkColorScheme(
    primary = mint, onPrimary = forest,
    primaryContainer = forestLight, onPrimaryContainer = mint,
    secondary = mint, onSecondary = forest,
    secondaryContainer = Color(0xff2d4a3f), onSecondaryContainer = mint,
    background = Color(0xff0e1512), onBackground = Color(0xffe6eee8),
    surface = Color(0xff18211d), onSurface = Color(0xffe6eee8),
    surfaceVariant = Color(0xff26322d), onSurfaceVariant = Color(0xffa5b5ac),
    surfaceContainer = Color(0xff18211d), surfaceContainerHigh = Color(0xff1f2a25), surfaceContainerHighest = Color(0xff26322d),
    outline = Color(0xff5d6e66), outlineVariant = Color(0xff2b3833),
    error = Color(0xffef8a6b), onError = Color(0xff3a0d00),
)

private val base = Typography()
private val type = base.copy(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
)

@Composable
fun RouteSightTheme(content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (AppSettings.theme) { "dark" -> true; "light" -> false; else -> systemDark }
    if (AppSettings.dark != dark) AppSettings.dark = dark
    // Large text: scales every sp size by 1.25 on top of the phone's own font setting.
    val density = LocalDensity.current
    val scaled = if (AppSettings.largeText) Density(density.density, density.fontScale * 1.25f) else density
    CompositionLocalProvider(LocalDensity provides scaled) {
        MaterialTheme(
            colorScheme = if (dark) darkScheme else lightScheme,
            typography = type,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp),
            ),
            content = content,
        )
    }
}
