package com.audiophile.ldacplayer

import android.content.SharedPreferences
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class CardKind { TONAL, GLASS, NEU, OUTLINE, RETRO, NEON, RULE, GOLD, CUT }
enum class BackKind { AURA, MESH, SOLID, SOFT, LINES, GRID, AURORA, VINYL, DOTS, GAME, RACE }

/** Una skin cambia colores, formas, tipografia, fondo y estilo de tarjetas de TODO el reproductor. */
class SkinSpec(
    val id: Int,
    val label: String,
    val tagline: String,
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val onSurface: Color,
    val accent: Color?,          // null = usa el color del tema/caratula
    val accent2: Color,
    val radius: Float,           // multiplicador de esquinas
    val card: CardKind,
    val back: BackKind,
    val font: FontFamily?,
    val caps: Boolean,
    val light: Boolean = false,
)

object Skins {
    val native = SkinSpec(0, "Nativa", "El estilo de siempre, colores del tema", true, Color.Unspecified, Color.Unspecified, Color.Unspecified, null, Color.Unspecified, 1f, CardKind.TONAL, BackKind.AURA, null, false)
    val glass = SkinSpec(1, "Cristal Líquido", "Vidrio esmerilado sobre colores que fluyen", true,
        Color(0xFF0A0F1F), Color(0xFFFFFFFF), Color(0xFFF2F5FF), null, Color(0xFFFF8AD8), 1.7f, CardKind.GLASS, BackKind.MESH, null, false)
    val neu = SkinSpec(2, "Neumorfismo Suave", "Relieves suaves, claro y limpio", false,
        Color(0xFFE4E9F0), Color(0xFFE4E9F0), Color(0xFF2B3340), Color(0xFF4F6BF0), Color(0xFF8FA3F7), 1.9f, CardKind.NEU, BackKind.SOLID, null, false, light = true)
    val amoled = SkinSpec(3, "AMOLED Minimal", "Negro puro, líneas finas, nada sobra", true,
        Color(0xFF000000), Color(0xFF0B0B0D), Color(0xFFF5F5F5), Color(0xFFFFFFFF), Color(0xFF8E8E93), 0.45f, CardKind.OUTLINE, BackKind.SOLID, FontFamily.SansSerif, true)
    val you = SkinSpec(4, "Material You", "Tonos suaves sacados de tu carátula", false,
        Color(0xFFFFFBFF), Color(0xFFEDE6F5), Color(0xFF1D1B20), null, Color(0xFF7D5260), 2.3f, CardKind.TONAL, BackKind.SOFT, null, false, light = true)
    val cassette = SkinSpec(5, "Cassette Retro", "Papel crema, tinta marrón y naranja de cinta", false,
        Color(0xFFF2E7CF), Color(0xFFFBF3DF), Color(0xFF3A2A1A), Color(0xFFE2572B), Color(0xFF2A7F7A), 0.3f, CardKind.RETRO, BackKind.LINES, FontFamily.Monospace, true, light = true)

    val neon = SkinSpec(6, "Neón Cyberpunk", "Rejilla de luz, cian y magenta sobre noche", true,
        Color(0xFF07040F), Color(0xFF130A26), Color(0xFFEDE6FF), Color(0xFF00F0FF), Color(0xFFFF2BD6), 0.8f, CardKind.NEON, BackKind.GRID, FontFamily.SansSerif, true)
    val editorial = SkinSpec(7, "Editorial", "Papel, serif y filetes como una revista", false,
        Color(0xFFFAF8F3), Color(0xFFFFFFFF), Color(0xFF111111), Color(0xFFD7261E), Color(0xFF111111), 0.1f, CardKind.RULE, BackKind.SOLID, FontFamily.Serif, false, light = true)
    val aurora = SkinSpec(8, "Aurora", "Bandas de luz que flotan con tu carátula", true,
        Color(0xFF050B18), Color(0xFF0F1B33), Color(0xFFEAF4FF), null, Color(0xFF7CF7C6), 2.2f, CardKind.GLASS, BackKind.AURORA, null, false)
    val vinyl = SkinSpec(9, "Vinilo Hi-Fi", "Madera oscura, dorado y surcos de disco", true,
        Color(0xFF14100C), Color(0xFF211810), Color(0xFFF3E6D0), Color(0xFFE8B04A), Color(0xFFB5651D), 1.1f, CardKind.GOLD, BackKind.VINYL, FontFamily.Serif, false)
    val brutal = SkinSpec(10, "Brutalista Y2K", "Amarillo, bordes duros y sombras de bloque", false,
        Color(0xFFFFE600), Color(0xFFFFFFFF), Color(0xFF000000), Color(0xFF2B2BFF), Color(0xFFFF4FA3), 0.05f, CardKind.RETRO, BackKind.DOTS, FontFamily.SansSerif, true, light = true)

    val indigo = SkinSpec(11, "Medianoche Índigo", "Azul profundo con vidrio y brillo lavanda", true,
        Color(0xFF0B1030), Color(0xFF161E4A), Color(0xFFE8ECFF), Color(0xFF8C9EFF), Color(0xFF5C6BC0), 1.5f, CardKind.GLASS, BackKind.MESH, null, false)
    val sunset = SkinSpec(12, "Atardecer", "Coral y ámbar sobre un cielo oscuro", true,
        Color(0xFF1C0F14), Color(0xFF2E1820), Color(0xFFFFE9E0), Color(0xFFFF7A59), Color(0xFFFFC857), 1.8f, CardKind.TONAL, BackKind.AURORA, null, false)
    val mint = SkinSpec(13, "Menta Fresca", "Claro, verde suave y esquinas redondas", false,
        Color(0xFFF1FBF6), Color(0xFFD9F2E6), Color(0xFF10261C), Color(0xFF1DB87A), Color(0xFF7BDCB5), 2.0f, CardKind.TONAL, BackKind.SOFT, null, false, light = true)
    val graphite = SkinSpec(14, "Grafito Naranja", "Gris técnico con rejilla y acento naranja", true,
        Color(0xFF16181B), Color(0xFF212428), Color(0xFFECEFF1), Color(0xFFFF8F00), Color(0xFFFFC107), 0.6f, CardKind.OUTLINE, BackKind.GRID, FontFamily.SansSerif, true)
    val candy = SkinSpec(15, "Algodón de Azúcar", "Rosa y violeta pastel con relieves suaves", false,
        Color(0xFFFFF0F7), Color(0xFFFFFFFF), Color(0xFF3B1F33), Color(0xFFE91E8C), Color(0xFF7C4DFF), 2.4f, CardKind.NEU, BackKind.DOTS, null, false, light = true)

    val game = SkinSpec(16, "Teti Gaming AAA", "HUD ámbar, escudo azul y esquinas cortadas como un juego triple A", true,
        Color(0xFF05090F), Color(0xFF0E1621), Color(0xFFE6F1FF), Color(0xFFFFB400), Color(0xFF00C8FF), 0.3f, CardKind.CUT, BackKind.GAME, FontFamily.SansSerif, true)
    val race = SkinSpec(17, "Teti Racing", "Fibra de carbono, rojo competición y rayas de velocidad", true,
        Color(0xFF08090C), Color(0xFF15171C), Color(0xFFF2F4F8), Color(0xFFFF1E2D), Color(0xFFB9C2CF), 0.25f, CardKind.CUT, BackKind.RACE, FontFamily.SansSerif, true)

    val all: List<SkinSpec> = listOf(native, glass, neu, amoled, you, cassette, neon, editorial, aurora, vinyl, brutal, indigo, sunset, mint, graphite, candy, game, race)
}

object SkinPrefs {
    var current by mutableIntStateOf(0)
    fun load(p: SharedPreferences) { current = p.getInt("ui_skin", 0).coerceIn(0, Skins.all.size - 1) }
    fun set(p: SharedPreferences, v: Int) { current = v; p.edit().putInt("ui_skin", v).apply() }
    val spec: SkinSpec get() = Skins.all[current.coerceIn(0, Skins.all.size - 1)]
}

val LocalSkin = staticCompositionLocalOf { Skins.native }

fun lerpC(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

@Composable
fun skinAccent(): Color {
    val s = LocalSkin.current
    val art = ArtAccent.color.value
    if (ArtAccent.on.value && art != null) return art
    return s.accent ?: MaterialTheme.colorScheme.primary
}

object ArtAccent {
    val on = androidx.compose.runtime.mutableStateOf(false)
    val color = androidx.compose.runtime.mutableStateOf<Color?>(null)
    fun fromBitmap(b: android.graphics.Bitmap?): Color? {
        if (b == null) return null
        return try {
            val sm = android.graphics.Bitmap.createScaledBitmap(b, 24, 24, true)
            var r = 0.0; var g = 0.0; var bl = 0.0; var wsum = 0.0
            val hsv = FloatArray(3)
            for (y in 0 until 24) for (x in 0 until 24) {
                val p = sm.getPixel(x, y); android.graphics.Color.colorToHSV(p, hsv)
                val w = (hsv[1] * hsv[2]).toDouble() + 0.01
                r += android.graphics.Color.red(p) * w; g += android.graphics.Color.green(p) * w; bl += android.graphics.Color.blue(p) * w; wsum += w
            }
            val c = android.graphics.Color.rgb((r / wsum).toInt(), (g / wsum).toInt(), (bl / wsum).toInt())
            android.graphics.Color.colorToHSV(c, hsv)
            hsv[1] = hsv[1].coerceAtLeast(0.45f); hsv[2] = hsv[2].coerceAtLeast(0.75f)
            Color(android.graphics.Color.HSVToColor(hsv))
        } catch (t: Throwable) { null }
    }
}

@Composable
fun skinShape(dp: Int): RoundedCornerShape = RoundedCornerShape((dp * LocalSkin.current.radius).dp)

@Composable
fun skinShape(dp: Dp): RoundedCornerShape = RoundedCornerShape(dp * LocalSkin.current.radius)

private fun skinTypography(base: Typography, s: SkinSpec): Typography {
    val f = s.font ?: return base
    fun TextStyle.m(): TextStyle = copy(fontFamily = f, letterSpacing = if (s.caps) 0.4.sp else letterSpacing)
    return base.copy(
        displayLarge = base.displayLarge.m(), displayMedium = base.displayMedium.m(), displaySmall = base.displaySmall.m(),
        headlineLarge = base.headlineLarge.m(), headlineMedium = base.headlineMedium.m(), headlineSmall = base.headlineSmall.m(),
        titleLarge = base.titleLarge.m(), titleMedium = base.titleMedium.m(), titleSmall = base.titleSmall.m(),
        bodyLarge = base.bodyLarge.m(), bodyMedium = base.bodyMedium.m(), bodySmall = base.bodySmall.m(),
        labelLarge = base.labelLarge.m(), labelMedium = base.labelMedium.m(), labelSmall = base.labelSmall.m()
    )
}

/** Envuelve el contenido con la paleta, tipografia y formas de la skin activa. */
@Composable
fun SkinTheme(spec: SkinSpec, content: @Composable () -> Unit) {
    if (spec.id == 0) {
        CompositionLocalProvider(LocalSkin provides spec) { content() }
        return
    }
    val base = MaterialTheme.colorScheme
    val acc = spec.accent ?: base.primary
    val bg = when (spec.id) {
        4 -> lerpC(acc, Color.White, 0.93f)
        else -> spec.bg
    }
    val surf = when (spec.id) {
        1 -> Color(0xFFFFFFFF).copy(alpha = 0.10f)
        4 -> lerpC(acc, Color.White, 0.84f)
        else -> spec.surface
    }
    val on = spec.onSurface
    val scheme = (if (spec.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = acc, onPrimary = if (acc.luminance() > 0.55f) Color(0xFF101010) else Color.White,
        secondary = spec.accent2, onSecondary = Color.White,
        tertiary = spec.accent2,
        background = bg, onBackground = on,
        surface = surf, onSurface = on,
        surfaceVariant = if (spec.id == 1) Color.White.copy(alpha = 0.14f) else lerpC(surf, on, 0.08f),
        onSurfaceVariant = on.copy(alpha = 0.72f),
        outline = on.copy(alpha = 0.35f),
        primaryContainer = lerpC(bg, acc, 0.22f), onPrimaryContainer = on,
        secondaryContainer = lerpC(bg, spec.accent2, 0.2f), onSecondaryContainer = on,
        surfaceContainer = surf, surfaceContainerHigh = surf, surfaceContainerHighest = surf,
    )
    val r = spec.radius
    val shapes = Shapes(
        extraSmall = RoundedCornerShape((4 * r).dp), small = RoundedCornerShape((8 * r).dp),
        medium = RoundedCornerShape((12 * r).dp), large = RoundedCornerShape((16 * r).dp),
        extraLarge = RoundedCornerShape((28 * r).dp)
    )
    CompositionLocalProvider(LocalSkin provides spec) {
        MaterialTheme(colorScheme = scheme, typography = skinTypography(MaterialTheme.typography, spec), shapes = shapes) {
            content()
        }
    }
}

/** Tarjeta que respeta el estilo de la skin (tonal, vidrio, relieve, contorno o retro). */
@Composable
fun SCard(
    modifier: Modifier = Modifier,
    radius: Int = 18,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val s = LocalSkin.current
    val shape = RoundedCornerShape((radius * s.radius).dp)
    val sc = MaterialTheme.colorScheme
    val acc = skinAccent()
    val base = when (s.card) {
        CardKind.GLASS -> modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = if (selected) 0.26f else 0.16f), Color.White.copy(alpha = 0.05f))))
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f))), shape)
        CardKind.NEU -> modifier
            .drawBehind {
                val r = CornerRadius(radius * s.radius * density, radius * s.radius * density)
                drawIntoCanvas { c ->
                    val p = Paint().also { it.color = sc.surface }
                    val fp = p.asFrameworkPaint()
                    fp.setShadowLayer(14f, -7f, -7f, android.graphics.Color.WHITE)
                    c.drawRoundRect(0f, 0f, size.width, size.height, r.x, r.y, p)
                    fp.setShadowLayer(14f, 8f, 8f, 0x33A3B1C6)
                    c.drawRoundRect(0f, 0f, size.width, size.height, r.x, r.y, p)
                }
            }
            .then(if (selected) Modifier.border(2.dp, acc.copy(alpha = 0.8f), shape) else Modifier)
        CardKind.OUTLINE -> modifier
            .clip(shape).background(sc.surface)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) acc else sc.onSurface.copy(alpha = 0.16f), shape)
        CardKind.RETRO -> modifier
            .drawBehind {
                val o = 4.dp.toPx()
                drawRoundRect(sc.onSurface.copy(alpha = 0.85f), Offset(o, o), size, CornerRadius(radius * s.radius * density))
            }
            .clip(shape).background(if (selected) lerpC(sc.surface, acc, 0.22f) else sc.surface)
            .border(2.dp, sc.onSurface, shape)
        CardKind.NEON -> modifier
            .drawBehind {
                val r = CornerRadius(radius * s.radius * density, radius * s.radius * density)
                drawRoundRect(Brush.horizontalGradient(listOf(acc.copy(alpha = 0.22f), s.accent2.copy(alpha = 0.22f))), Offset(-2.dp.toPx(), -2.dp.toPx()), Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()), r, style = Stroke(7.dp.toPx()))
            }
            .clip(shape).background(sc.surface.copy(alpha = 0.88f))
            .border(1.5.dp, Brush.horizontalGradient(listOf(acc, s.accent2)), shape)
            .then(if (selected) Modifier.background(acc.copy(alpha = 0.14f)) else Modifier)
        CardKind.RULE -> modifier
            .clip(shape)
            .background(if (selected) acc.copy(alpha = 0.10f) else Color.Transparent)
            .drawBehind {
                drawLine(sc.onSurface, Offset(0f, 0f), Offset(size.width, 0f), 2.5.dp.toPx())
                drawLine(sc.onSurface.copy(alpha = 0.5f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
        CardKind.GOLD -> modifier
            .clip(shape).background(Brush.verticalGradient(listOf(sc.surface, lerpC(sc.surface, Color.Black, 0.3f))))
            .border(if (selected) 1.5.dp else 1.dp, Brush.linearGradient(listOf(acc, s.accent2.copy(alpha = 0.6f), acc)), shape)
        CardKind.CUT -> modifier
            .clip(CutShape)
            .background(Brush.verticalGradient(listOf(lerpC(sc.surface, acc, if (selected) 0.28f else 0.06f), lerpC(sc.surface, Color.Black, 0.35f))))
            .border(if (selected) 1.8.dp else 1.dp, Brush.linearGradient(listOf(acc.copy(alpha = if (selected) 1f else 0.7f), s.accent2.copy(alpha = 0.25f), acc.copy(alpha = 0.5f))), CutShape)
        CardKind.TONAL -> modifier
            .clip(shape)
            .background(if (selected) acc.copy(alpha = 0.24f) else sc.surface.copy(alpha = if (s.id == 0) 0.88f else 1f))
    }
    Box(modifier = if (onClick != null) base.clickable { onClick() } else base, content = content)
}

/** Esquinas cortadas en diagonal (arriba-izquierda y abajo-derecha), para las skins Gaming y Racing. */
val CutShape: androidx.compose.ui.graphics.Shape = object : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val c = minOf(size.height * 0.28f, 14f * density.density)
        val p = Path().apply { moveTo(c, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height - c); lineTo(size.width - c, size.height); lineTo(0f, size.height); lineTo(0f, c); close() }
        return androidx.compose.ui.graphics.Outline.Generic(p)
    }
}

/** Fondo de pantalla segun la skin. */
@Composable
fun SkinBackdrop(artwork: Bitmap?, isPlaying: Boolean, bass: Float, nativeAura: Boolean) {
    val s = LocalSkin.current
    val sc = MaterialTheme.colorScheme
    val acc = skinAccent()
    val inf = rememberInfiniteTransition(label = "skinback")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "t")
    Box(modifier = Modifier.fillMaxSize().background(sc.background)) {
        when (s.back) {
            BackKind.AURA -> {
                if (nativeAura && artwork != null) {
                    val pulse = 1f + (if (isPlaying) bass * 0.12f else 0f)
                    Image(
                        bitmap = artwork.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(60.dp).alpha(0.34f).graphicsLayer { scaleX = pulse * 1.3f; scaleY = pulse * 1.3f }
                    )
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(sc.background.copy(alpha = 0.35f), sc.background.copy(alpha = 0.9f)))))
            }
            BackKind.MESH -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    val a = acc; val b = s.accent2; val c = Color(0xFF38E1C4)
                    drawCircle(Brush.radialGradient(listOf(a.copy(alpha = 0.75f), Color.Transparent), Offset(w * (0.2f + 0.3f * t), h * 0.18f), w * 0.9f), w * 0.9f, Offset(w * (0.2f + 0.3f * t), h * 0.18f))
                    drawCircle(Brush.radialGradient(listOf(b.copy(alpha = 0.6f), Color.Transparent), Offset(w * (0.9f - 0.3f * t), h * 0.5f), w * 0.8f), w * 0.8f, Offset(w * (0.9f - 0.3f * t), h * 0.5f))
                    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.45f), Color.Transparent), Offset(w * 0.3f, h * (0.95f - 0.2f * t)), w * 0.85f), w * 0.85f, Offset(w * 0.3f, h * (0.95f - 0.2f * t)))
                }
                if (artwork != null) Image(artwork.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(80.dp).alpha(0.22f))
            }
            BackKind.SOFT -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawCircle(acc.copy(alpha = 0.22f), w * 0.7f, Offset(w * 0.95f, h * (0.05f + 0.05f * t)))
                    drawCircle(s.accent2.copy(alpha = 0.16f), w * 0.6f, Offset(w * 0.05f, h * 0.55f))
                    drawCircle(acc.copy(alpha = 0.12f), w * 0.5f, Offset(w * 0.8f, h * 0.95f))
                }
            }
            BackKind.LINES -> {
                Canvas(Modifier.fillMaxSize()) {
                    val step = 7.dp.toPx()
                    var y = 0f
                    while (y < size.height) { drawLine(s.onSurface.copy(alpha = 0.045f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
                    drawRect(s.accent2.copy(alpha = 0.10f), Offset.Zero, Size(size.width, 6.dp.toPx()))
                    drawRect(acc.copy(alpha = 0.14f), Offset(0f, size.height - 6.dp.toPx()), Size(size.width, 6.dp.toPx()))
                }
            }
            BackKind.GRID -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, s.accent2.copy(alpha = 0.30f)), startY = h * 0.45f))
                    drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.28f), Color.Transparent), Offset(w * 0.5f, h * 0.12f), w * 0.8f), w * 0.8f, Offset(w * 0.5f, h * 0.12f))
                    val horizon = h * 0.55f
                    for (i in 0..14) {
                        val f = ((i + t * 1f) % 15f) / 15f
                        val y = horizon + (h - horizon) * f * f
                        drawLine(acc.copy(alpha = 0.10f + 0.3f * f), Offset(0f, y), Offset(w, y), 1.dp.toPx())
                    }
                    for (i in -10..10) drawLine(s.accent2.copy(alpha = 0.22f), Offset(w * 0.5f + i * w * 0.02f, horizon), Offset(w * 0.5f + i * w * 0.14f, h), 1.dp.toPx())
                }
            }
            BackKind.AURORA -> {
                if (artwork != null) Image(artwork.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(90.dp).alpha(0.30f))
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    val c1 = acc; val c2 = s.accent2; val c3 = Color(0xFF6C7BFF)
                    drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.55f), Color.Transparent), Offset(w * (0.1f + 0.8f * t), h * 0.2f), w * 0.9f), w * 0.9f, Offset(w * (0.1f + 0.8f * t), h * 0.2f))
                    drawCircle(Brush.radialGradient(listOf(c2.copy(alpha = 0.45f), Color.Transparent), Offset(w * (0.9f - 0.8f * t), h * 0.5f), w * 0.85f), w * 0.85f, Offset(w * (0.9f - 0.8f * t), h * 0.5f))
                    drawCircle(Brush.radialGradient(listOf(c3.copy(alpha = 0.40f), Color.Transparent), Offset(w * (0.2f + 0.5f * t), h * 0.85f), w * 0.9f), w * 0.9f, Offset(w * (0.2f + 0.5f * t), h * 0.85f))
                }
            }
            BackKind.VINYL -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF1C130B), s.bg)))
                    val c = Offset(w * 0.5f, h * 0.36f); val R = w * 0.95f
                    var r = 18.dp.toPx()
                    while (r < R) { drawCircle(Color.White.copy(alpha = 0.045f), r, c, style = Stroke(1.dp.toPx())); r += 6.dp.toPx() }
                    rotate(t * 360f, c) { drawCircle(Brush.sweepGradient(listOf(Color.Transparent, acc.copy(alpha = 0.16f), Color.Transparent, Color.Transparent, acc.copy(alpha = 0.10f), Color.Transparent), c), R, c) }
                    drawCircle(Brush.radialGradient(listOf(Color.Transparent, s.bg.copy(alpha = 0.92f)), c, R * 1.1f), R * 1.1f, c)
                }
            }
            BackKind.DOTS -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height; val step = 16.dp.toPx()
                    var y = 0f; var row = 0
                    while (y < h) {
                        var x = if (row % 2 == 0) 0f else step / 2
                        while (x < w) {
                            val d = 1f - (y / h)
                            drawCircle(s.accent2.copy(alpha = 0.55f), (1f + 3.2f * d) * density, Offset(x, y))
                            x += step
                        }
                        y += step * 0.85f; row++
                    }
                    drawRect(acc, Offset(0f, h - 10.dp.toPx()), Size(w, 10.dp.toPx()))
                }
            }
            BackKind.GAME -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1A2A), s.bg, Color(0xFF020409))))
                    // rejilla hexagonal tenue
                    val r = 22.dp.toPx(); val hh = r * 0.866f
                    var y = 0f; var row = 0
                    while (y < h) { var x = if (row % 2 == 0) 0f else r * 1.5f
                        while (x < w) { drawCircle(s.accent2.copy(alpha = 0.10f), 1.6f * density, Offset(x, y)); x += r * 3f }
                        y += hh; row++ }
                    // marcos HUD en las esquinas
                    val m = 10.dp.toPx(); val L = 34.dp.toPx(); val sw = 2.dp.toPx(); val c = acc.copy(alpha = 0.85f)
                    drawLine(c, Offset(m, m), Offset(m + L, m), sw); drawLine(c, Offset(m, m), Offset(m, m + L), sw)
                    drawLine(c, Offset(w - m, m), Offset(w - m - L, m), sw); drawLine(c, Offset(w - m, m), Offset(w - m, m + L), sw)
                    drawLine(c, Offset(m, h - m), Offset(m + L, h - m), sw); drawLine(c, Offset(m, h - m), Offset(m, h - m - L), sw)
                    drawLine(c, Offset(w - m, h - m), Offset(w - m - L, h - m), sw); drawLine(c, Offset(w - m, h - m), Offset(w - m, h - m - L), sw)
                    drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), Offset(w / 2, h / 2), w * 0.95f), w * 0.95f, Offset(w / 2, h / 2))
                }
                if (PerfMode.fancy) Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    val y = h * t
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, s.accent2.copy(alpha = 0.16f), Color.Transparent), startY = y - 60.dp.toPx(), endY = y + 60.dp.toPx()), Offset(0f, y - 60.dp.toPx()), Size(w, 120.dp.toPx()))
                    drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.16f + 0.08f * bass), Color.Transparent), Offset(w * 0.5f, h * 0.95f), w * 0.8f), w * 0.8f, Offset(w * 0.5f, h * 0.95f))
                }
            }
            BackKind.RACE -> {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF14161B), s.bg)))
                    // fibra de carbono: trama diagonal fina
                    val step = 7.dp.toPx(); var k = -h
                    while (k < w) { drawLine(Color.White.copy(alpha = 0.035f), Offset(k, 0f), Offset(k + h, h), 1f); drawLine(Color.Black.copy(alpha = 0.25f), Offset(k + step / 2, 0f), Offset(k + step / 2 + h, h), 1f); k += step }
                    // franja roja inferior y tira de cuadros arriba
                    drawRect(acc, Offset(0f, h - 8.dp.toPx()), Size(w, 3.dp.toPx()))
                    drawRect(Color.White.copy(alpha = 0.85f), Offset(0f, h - 4.dp.toPx()), Size(w, 1.5.dp.toPx()))
                    val q = 8.dp.toPx(); var cx = 0f; var i = 0
                    while (cx < w) { drawRect(Color.White.copy(alpha = 0.22f), Offset(cx, if (i % 2 == 0) 0f else q), Size(q, q)); cx += q; i++ }
                    drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.20f), Color.Transparent), Offset(w * 0.9f, h * 0.08f), w * 0.7f), w * 0.7f, Offset(w * 0.9f, h * 0.08f))
                }
                if (PerfMode.fancy) Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    // rayas de velocidad que cruzan de derecha a izquierda
                    for (n in 0 until 7) {
                        val f = ((t * (1f + n % 3 * 0.6f) + n * 0.37f) % 1f)
                        val y = h * (0.12f + 0.11f * n); val len = w * (0.25f + 0.1f * (n % 3))
                        val x = w * 1.1f - f * (w * 1.4f + len)
                        drawLine(Brush.horizontalGradient(listOf(Color.Transparent, (if (n % 2 == 0) acc else Color.White).copy(alpha = 0.30f)), startX = x, endX = x + len), Offset(x, y), Offset(x + len, y), 2.dp.toPx())
                    }
                }
            }
            BackKind.SOLID -> {}
        }
    }
}
