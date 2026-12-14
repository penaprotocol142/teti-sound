package com.audiophile.ldacplayer

import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------ estilos extra de caratula y visualizador (29.6)
val extraCoverNames = listOf("Vinilo giratorio", "Polaroid", "Latido", "CD brillante", "Cristal 3D")
val extraVizNames = listOf("Espejo suave", "Ola", "Puntos vivos", "Sol radial", "Escalera de luz")

object ExtraStyle {
    var cover by mutableIntStateOf(0)   // 0 = estilo clasico elegido; 1..5 = nuevos
    var viz by mutableIntStateOf(0)
    fun load(p: SharedPreferences) { cover = sI(p, "cover_x", 0).coerceIn(0, 5); viz = sI(p, "viz_x", 0).coerceIn(0, 5) }
    fun setCover(p: SharedPreferences?, v: Int) { cover = v; p?.edit()?.putInt("cover_x", v)?.apply() }
    fun setViz(p: SharedPreferences?, v: Int) { viz = v; p?.edit()?.putInt("viz_x", v)?.apply() }
    fun coverIndex(c: AnimatedCoverStyle) = if (cover > 0) AnimatedCoverStyle.values().size + cover - 1 else c.ordinal
    fun vizIndex(c: MusicVisualizerStyle) = if (viz > 0) MusicVisualizerStyle.values().size + viz - 1 else c.ordinal
    fun pickCover(p: SharedPreferences?, i: Int, onCover: (AnimatedCoverStyle) -> Unit) {
        val e = AnimatedCoverStyle.values()
        if (i >= e.size) setCover(p, (i - e.size + 1).coerceIn(1, 5)) else { setCover(p, 0); onCover(e[i]) }
    }
    fun pickViz(p: SharedPreferences?, i: Int, onViz: (MusicVisualizerStyle) -> Unit) {
        val e = MusicVisualizerStyle.values()
        if (i >= e.size) setViz(p, (i - e.size + 1).coerceIn(1, 5)) else { setViz(p, 0); onViz(e[i]) }
    }
    fun nextCover(p: SharedPreferences?, c: AnimatedCoverStyle, onCover: (AnimatedCoverStyle) -> Unit) = pickCover(p, (coverIndex(c) + 1) % (AnimatedCoverStyle.values().size + 5), onCover)
    fun nextViz(p: SharedPreferences?, c: MusicVisualizerStyle, onViz: (MusicVisualizerStyle) -> Unit) = pickViz(p, (vizIndex(c) + 1) % (MusicVisualizerStyle.values().size + 5), onViz)
}

@Composable
fun CoverXView(k: Int, art: Bitmap?, playing: Boolean, e: RhythmEnergy, modifier: Modifier) {
    val acc = skinAccent()
    val img = remember(art) { art?.let { try { it.asImageBitmap() } catch (t: Throwable) { null } } }
    val rot = remember { Animatable(0f) }
    LaunchedEffect(playing, k) { if (playing && (k == 1 || k == 4)) while (true) rot.animateTo(rot.value + 360f, tween(if (k == 1) 9000 else 6000, easing = LinearEasing)) }
    val sway = remember { Animatable(0f) }
    LaunchedEffect(playing, k) { if (playing && (k == 2 || k == 5)) while (true) { sway.animateTo(1f, tween(2600)); sway.animateTo(-1f, tween(2600)) } }
    val bass by animateFloatAsState(if (playing) e.bass.coerceIn(0f, 1f) else 0f, tween(90), label = "bass")
    @Composable fun Art(m: Modifier) {
        Box(m.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Rounded.MusicNote, null, tint = acc, modifier = Modifier.fillMaxSize(0.4f))
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when (k) {
            1 -> Box(Modifier.fillMaxSize(0.94f).aspectRatio(1f).graphicsLayer { rotationZ = rot.value }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    drawCircle(Color(0xFF0C0C0E), r)
                    for (i in 1..9) drawCircle(Color.White.copy(alpha = 0.05f), r * (0.46f + i * 0.055f), style = Stroke(1.dp.toPx()))
                    drawArc(Color.White.copy(alpha = 0.10f), -30f, 40f, false, topLeft = Offset(r * 0.1f, r * 0.1f), size = Size(r * 1.8f, r * 1.8f), style = Stroke(r * 0.3f))
                }
                Art(Modifier.fillMaxSize(0.42f).aspectRatio(1f).clip(CircleShape))
                Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFF0C0C0E)))
            }
            2 -> Column(
                Modifier.fillMaxSize(0.88f).graphicsLayer { rotationZ = sway.value * 2.5f - 1f }.clip(RoundedCornerShape(6.dp)).background(Color(0xFFFAF8F3)).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Art(Modifier.fillMaxWidth().weight(1f))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.height(4.dp).fillMaxWidth(0.3f).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD9D3C7)))
                Spacer(Modifier.height(8.dp))
            }
            3 -> {
                Box(Modifier.fillMaxSize(0.9f).aspectRatio(1f).graphicsLayer { val s = 1.04f + bass * 0.16f; scaleX = s; scaleY = s; alpha = 0.18f + bass * 0.5f }.clip(RoundedCornerShape(30.dp)).background(acc))
                Art(Modifier.fillMaxSize(0.86f).aspectRatio(1f).graphicsLayer { val s = 1f + bass * 0.06f; scaleX = s; scaleY = s }.clip(RoundedCornerShape(24.dp)).border(2.dp, acc.copy(alpha = 0.6f), RoundedCornerShape(24.dp)))
            }
            4 -> Box(Modifier.fillMaxSize(0.94f).aspectRatio(1f).graphicsLayer { rotationZ = rot.value }, contentAlignment = Alignment.Center) {
                Art(Modifier.fillMaxSize().clip(CircleShape))
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    drawCircle(Brush.sweepGradient(listOf(Color.White.copy(0.28f), Color.Transparent, Color.White.copy(0.22f), Color.Transparent, Color.White.copy(0.28f))), r)
                    drawCircle(Color.White.copy(alpha = 0.5f), r * 0.2f, style = Stroke(r * 0.1f))
                    drawCircle(Color.White.copy(alpha = 0.55f), r, style = Stroke(2.dp.toPx()))
                }
                Box(Modifier.fillMaxSize(0.1f).aspectRatio(1f).clip(CircleShape).background(Color(0xFF101214)))
            }
            else -> Box(Modifier.fillMaxSize(0.84f).aspectRatio(1f).graphicsLayer { rotationY = sway.value * 16f; cameraDistance = 14f * density }, contentAlignment = Alignment.Center) {
                Art(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(22.dp)))
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color.White.copy(0.22f), Color.Transparent, Color.Transparent))))
            }
        }
    }
}

@Composable
fun VizXView(k: Int, playing: Boolean, e: RhythmEnergy, modifier: Modifier) {
    val acc = skinAccent()
    var t by remember { mutableStateOf(0f) }
    LaunchedEffect(playing) { while (playing) { withFrameNanos { t = (it / 1_000_000L) / 1000f } } }
    val bass = if (playing) e.bass.coerceIn(0f, 1f) else 0f
    val mid = if (playing) e.mid.coerceIn(0f, 1f) else 0f
    val tre = if (playing) e.treble.coerceIn(0f, 1f) else 0f
    val energy = (bass * 0.5f + mid * 0.3f + tre * 0.2f)
    Canvas(modifier) {
        val w = size.width; val h = size.height; val cy = h / 2f
        when (k) {
            1 -> {
                val n = 34; val gap = 3.dp.toPx(); val bw = (w - gap * (n - 1)) / n
                for (i in 0 until n) {
                    val f = abs(sin(i * 0.45f + t * 3f)) * (0.35f + 0.65f * (if (i < n / 3) bass else if (i < 2 * n / 3) mid else tre))
                    val bh = (h * 0.12f + h * 0.8f * f).coerceAtMost(h)
                    drawRoundRect(Brush.verticalGradient(listOf(acc, acc.copy(alpha = 0.35f)), cy - bh / 2, cy + bh / 2), Offset(i * (bw + gap), cy - bh / 2), Size(bw, bh), CornerRadius(bw / 2))
                }
            }
            2 -> {
                for (layer in 0..2) {
                    val amp = h * (0.10f + 0.28f * (if (layer == 0) bass else if (layer == 1) mid else tre))
                    val ph = t * (1.4f + layer * 0.7f) + layer * 1.7f
                    val path = Path(); path.moveTo(0f, h)
                    var x = 0f
                    while (x <= w) { path.lineTo(x, cy + sin(x / w * 2f * PI.toFloat() * (1.2f + layer * 0.5f) + ph) * amp); x += 4f }
                    path.lineTo(w, h); path.close()
                    drawPath(path, acc.copy(alpha = 0.22f + 0.1f * layer))
                }
            }
            3 -> {
                val cols = 16; val rows = 4; val dx = w / cols; val dy = h / rows
                for (c in 0 until cols) for (r in 0 until rows) {
                    val f = (sin(c * 0.6f + t * 3f + r * 0.8f) * 0.5f + 0.5f) * (0.25f + 0.75f * energy)
                    drawCircle(acc.copy(alpha = 0.25f + 0.75f * f), (dx.coerceAtMost(dy) * 0.5f) * (0.25f + 0.75f * f), Offset(dx * (c + 0.5f), dy * (r + 0.5f)))
                }
            }
            4 -> {
                val n = 56; val r0 = h * 0.2f; val cx = w / 2f
                drawCircle(acc.copy(alpha = 0.25f + 0.4f * bass), r0 * (0.9f + 0.25f * bass))
                for (i in 0 until n) {
                    val a = i / n.toFloat() * 2f * PI.toFloat() + t * 0.3f
                    val f = abs(sin(i * 0.7f + t * 3f)) * (0.3f + 0.7f * (if (i % 3 == 0) bass else if (i % 3 == 1) mid else tre))
                    val l = h * 0.06f + h * 0.22f * f
                    drawLine(acc, Offset(cx + cos(a) * (r0 + 4.dp.toPx()), cy + sin(a) * (r0 + 4.dp.toPx())), Offset(cx + cos(a) * (r0 + l), cy + sin(a) * (r0 + l)), 3.dp.toPx(), StrokeCap.Round)
                }
            }
            else -> {
                val cols = 20; val rows = 8; val gx = 3.dp.toPx(); val gy = 3.dp.toPx()
                val bw = (w - gx * (cols - 1)) / cols; val bh = (h - gy * (rows - 1)) / rows
                for (c in 0 until cols) {
                    val lvl = ((abs(sin(c * 0.5f + t * 2.6f)) * (0.3f + 0.7f * (if (c < cols / 3) bass else if (c < 2 * cols / 3) mid else tre))) * rows).toInt().coerceIn(0, rows)
                    for (r in 0 until rows) {
                        val on = r < lvl
                        drawRoundRect(if (on) acc.copy(alpha = 0.45f + 0.55f * r / rows) else acc.copy(alpha = 0.08f), Offset(c * (bw + gx), h - (r + 1) * bh - r * gy), Size(bw, bh), CornerRadius(2.dp.toPx()))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------ pantalla de inicio y asistente de bienvenida (29.6)
object TetiOverlay {
    var splashShown = false
    var tourRequest by mutableIntStateOf(0)
    var comicReq by mutableIntStateOf(0)
    var legalReq by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var fxGuideReq by mutableIntStateOf(0)
    var hintReset by mutableIntStateOf(0)
    var coverVer by mutableIntStateOf(0)
    var lyrVer by mutableIntStateOf(0)
}

@Composable
fun TetiSplash(onDone: () -> Unit) {
    val st = remember { MascotState() }
    val alpha = remember { Animatable(1f) }
    val acc = skinAccent()
    LaunchedEffect(Unit) {
        st.snapAll(); delay(450); st.wink(); delay(450)
        alpha.animateTo(0f, tween(320)); onDone()
    }
    Box(Modifier.fillMaxSize().alpha(alpha.value).background(MaterialTheme.colorScheme.background).pointerInput(Unit) { }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MascotFace(st, acc, 170.dp)
            Spacer(Modifier.height(10.dp))
            AutoFitText("Teti Sound", MaterialTheme.typography.headlineSmall, acc, fontWeight = FontWeight.Bold)
            AutoFitText("by Peña Protocol", MaterialTheme.typography.labelMedium, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
    }
}
