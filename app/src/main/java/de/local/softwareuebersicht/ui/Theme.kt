package de.local.softwareuebersicht.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlin.math.*

/** Farbe aus Helligkeit [t] (0–100), Sättigung [c] und Farbton [h] (OKLCH): alle Töne wirken gleich hell und kräftig. */
fun tone(t: Double, c: Double, h: Double): Color {
    val l0 = cbrt(if (t > 8) ((t + 16) / 116).pow(3) else t / 903.3); val a = h * PI / 180; var ch = c
    while (true) {
        val x = ch * cos(a); val y = ch * sin(a)
        val l = (l0 + .3963377774 * x + .2158037573 * y).pow(3); val m = (l0 - .1055613458 * x - .0638541728 * y).pow(3); val s = (l0 - .0894841775 * x - 1.291485548 * y).pow(3)
        val r = listOf(4.0767416621 * l - 3.3077115913 * m + .2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - .3413193965 * s, -.0041960863 * l - .7034186147 * m + 1.707614701 * s)
        if (ch < .002 || r.all { it > -.001 && it < 1.001 }) {
            val (red, g, b) = r.map { v -> (if (v <= .0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - .055).coerceIn(0.0, 1.0).toFloat() }
            return Color(red, g, b)
        }
        ch *= .94
    }
}

const val HUE_SYSTEM = -2
val HUES = linkedMapOf(HUE_SYSTEM to "Systemfarben", 215 to "Blau", 150 to "Grün", 285 to "Violett", 25 to "Orange", 340 to "Rosa", 180 to "Türkis", -1 to "Grau")
private val OK_HUE = mapOf(215 to 258, 150 to 155, 285 to 308, 25 to 52, 340 to 8, 180 to 198)
fun hs(h: Int, c: Double, t: Int) = if (h < 0) tone(t.toDouble(), 0.0, 0.0) else tone(t.toDouble(), c, (OK_HUE[h] ?: h).toDouble())

/** Zusatzfarben: [card] = Listensegmente, [field] = Such- und Filterfelder, [star], sowie 12 Kachelfarben. */
class Extra(val card: Color, val field: Color, val star: Color, val tileBg: List<Color>, val tileFg: List<Color>)
val LocalExtra = staticCompositionLocalOf<Extra> { error("kein Theme") }
val PALETTE = listOf(0xFF4285F4, 0xFF34A853, 0xFFFBBC04, 0xFFEA4335, 0xFFA142F4).map(::Color)
val REST_COLOR = Color(0xFF9AA0A6)
val USD_COLOR = Color(0xFFE8710A)

private fun scheme(h: Int, dark: Boolean): Pair<ColorScheme, Pair<Color, Color>> {
    fun c(s: Double, t: Int) = hs(h, s, t)
    return if (dark) darkColorScheme(
        primary = c(.1, 80), onPrimary = c(.09, 20), primaryContainer = c(.08, 35), onPrimaryContainer = c(.05, 92),
        secondary = c(.05, 80), onSecondary = c(.05, 20), secondaryContainer = c(.035, 33), onSecondaryContainer = c(.03, 92),
        tertiary = c(.05, 80), onTertiary = c(.05, 20), tertiaryContainer = c(.035, 33), onTertiaryContainer = c(.03, 92),
        background = c(.007, 12), onBackground = c(.008, 91), surface = c(.007, 12), onSurface = c(.008, 91), onSurfaceVariant = c(.012, 79),
        surfaceVariant = c(.01, 27), surfaceDim = c(.007, 12), surfaceBright = c(.008, 22), surfaceContainerLowest = c(.007, 8), surfaceContainerLow = c(.007, 14),
        surfaceContainer = c(.008, 17), surfaceContainerHigh = c(.008, 19), surfaceContainerHighest = c(.01, 27), surfaceTint = c(.1, 80),
        outline = c(.01, 60), outlineVariant = c(.012, 40), error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
        inverseSurface = c(.008, 90), inverseOnSurface = c(.01, 20), inversePrimary = c(.12, 40),
    ) to (c(.008, 22) to c(.01, 27))
    else lightColorScheme(
        primary = c(.135, 40), onPrimary = Color.White, primaryContainer = c(.07, 89), onPrimaryContainer = c(.1, 22),
        secondary = c(.06, 40), onSecondary = Color.White, secondaryContainer = c(.045, 88), onSecondaryContainer = c(.06, 22),
        tertiary = c(.06, 40), onTertiary = Color.White, tertiaryContainer = c(.045, 88), onTertiaryContainer = c(.06, 22),
        background = c(.01, 94), onBackground = c(.01, 10), surface = c(.01, 94), onSurface = c(.01, 10), onSurfaceVariant = c(.018, 32),
        surfaceVariant = c(.012, 89), surfaceDim = c(.012, 87), surfaceBright = c(.004, 99), surfaceContainerLowest = Color.White, surfaceContainerLow = c(.008, 96),
        surfaceContainer = c(.012, 91), surfaceContainerHigh = c(.012, 92), surfaceContainerHighest = c(.012, 89), surfaceTint = c(.135, 40),
        outline = c(.015, 50), outlineVariant = c(.018, 80), error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
        inverseSurface = c(.01, 20), inverseOnSurface = c(.008, 95), inversePrimary = c(.09, 80),
    ) to (c(.004, 99) to c(.012, 89))
}

@Composable
fun AppTheme(hue: Int, dark: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val (colors, extra) = remember(hue, dark, if (hue == HUE_SYSTEM) ctx else null) {
        val (s, x) = if (hue == HUE_SYSTEM) {
            val d = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            val bg = if (dark) d.surface else d.surfaceContainer
            d.copy(background = bg, surface = bg, surfaceContainer = d.surfaceContainerHigh) to
                ((if (dark) d.surfaceContainerHigh else d.surfaceBright) to d.surfaceContainerHighest)
        } else scheme(hue, dark)
        s to Extra(x.first, x.second, if (dark) tone(82.0, .15, 85.0) else tone(63.0, .15, 75.0),
            List(12) { if (dark) tone(40.0, .09, it * 30.0) else tone(83.0, .085, it * 30.0) },
            List(12) { if (dark) tone(95.0, .04, it * 30.0) else tone(25.0, .1, it * 30.0) })
    }
    CompositionLocalProvider(LocalExtra provides extra) { MaterialTheme(colors, content = content) }
}
