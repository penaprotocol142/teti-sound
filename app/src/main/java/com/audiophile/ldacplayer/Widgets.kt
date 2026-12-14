@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.audiophile.ldacplayer

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.AudioManager
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

val LocalPrefs = staticCompositionLocalOf<SharedPreferences?> { null }

val seekBarNames = listOf("Clásica", "Línea y punto", "Píldora", "Ondulada", "Segmentos", "Puntos", "Barras", "Neón", "Marcas", "Gruesa", "Puntos grandes", "Escalera", "Arcoíris", "Doble")
val ctlStyleNames = listOf("Clásico", "Cuadrados", "Contorno", "Neón", "Píldora", "Degradado", "Minimal", "Facetado", "Retro", "Vinilo", "Cristal", "Anillo doble", "Sombra suave", "Squircle", "Degradado vertical")

fun fmtTime(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return String.format("%d:%02d", s / 60, s % 60)
}

@Composable
fun SectionHeader(icon: ImageVector, title: String) {
    val s = LocalSkin.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Icon(icon, contentDescription = null, tint = skinAccent(), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (s.caps) title.uppercase() else title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = skinAccent())
        TetiInfo(title)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun StyleChipSection(title: String, labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    SCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                labels.forEachIndexed { i, l ->
                    FilterChip(selected = i == selectedIndex, onClick = { onSelect(i) }, label = { Text(l) })
                }
            }
        }
    }
}

@Composable
fun QueueThumb(art: Bitmap?, sizeDp: Int, highlight: Boolean = false) {
    val pr = skinAccent()
    val shape = skinShape((sizeDp * 0.22f).toInt().coerceAtLeast(4))
    Box(
        modifier = Modifier.size(sizeDp.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (highlight) 2.dp else 1.dp, if (highlight) pr else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (art != null) Image(bitmap = art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = pr.copy(alpha = 0.85f), modifier = Modifier.size((sizeDp * 0.5f).dp))
    }
}

// ---------------------------------------------------------------- barra de progreso (9 estilos)
@Composable
fun StyledSeekBar(progress: Float, onSeekFraction: (Float) -> Unit) {
    val prefs = LocalPrefs.current
    val style = UiPrefs.seekStyle.coerceIn(0, seekBarNames.size - 1)
    val acc = skinAccent()
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val p = (dragFrac ?: progress).coerceIn(0f, 1f)
    val cycle = { if (prefs != null) UiPrefs.setSeek(prefs, (style + 1) % seekBarNames.size) }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (style == 0) {
            Box(Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { cycle() }) }) {
                Slider(value = p, onValueChange = { dragFrac = it }, onValueChangeFinished = { dragFrac?.let(onSeekFraction); dragFrac = null },
                    colors = SliderDefaults.colors(thumbColor = acc, activeTrackColor = acc))
            }
        } else {
            val h = when (style) { 11 -> 36.dp; 2 -> 26.dp; 3 -> 34.dp; 6 -> 40.dp; 8 -> 34.dp; else -> 30.dp }
            Canvas(
                modifier = Modifier.fillMaxWidth().height(h)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { o -> onSeekFraction((o.x / size.width).coerceIn(0f, 1f)) }, onLongPress = { cycle() })
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> dragFrac = (o.x / size.width).coerceIn(0f, 1f) },
                            onDragEnd = { dragFrac?.let(onSeekFraction); dragFrac = null },
                            onDragCancel = { dragFrac = null },
                            onHorizontalDrag = { c, _ -> c.consume(); dragFrac = (c.position.x / size.width).coerceIn(0f, 1f) }
                        )
                    }
            ) {
                val w = size.width; val hh = size.height; val cy = hh / 2f; val x = w * p
                when (style) {
                    1 -> {
                        drawLine(track, Offset(0f, cy), Offset(w, cy), 2.dp.toPx(), StrokeCap.Round)
                        drawLine(acc, Offset(0f, cy), Offset(x, cy), 2.dp.toPx(), StrokeCap.Round)
                        drawCircle(acc.copy(alpha = 0.25f), 11.dp.toPx(), Offset(x, cy))
                        drawCircle(Color.White, 5.dp.toPx(), Offset(x, cy))
                    }
                    2 -> {
                        val r = CornerRadius(hh / 2f, hh / 2f)
                        drawRoundRect(track, Offset.Zero, size, r)
                        drawRoundRect(Brush.horizontalGradient(listOf(acc.copy(alpha = 0.7f), acc)), Offset.Zero, Size(x.coerceAtLeast(hh), hh), r)
                    }
                    3 -> {
                        val path = Path(); val path2 = Path()
                        var first = true
                        var px = 0f
                        while (px <= w) {
                            val y = cy + sin(px / 22f) * (hh * 0.28f)
                            if (px <= x) { if (first) { path2.moveTo(px, y); first = false } else path2.lineTo(px, y) }
                            if (px == 0f) path.moveTo(px, y) else path.lineTo(px, y)
                            px += 3f
                        }
                        drawPath(path, track, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                        drawPath(path2, acc, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                        drawCircle(acc, 6.dp.toPx(), Offset(x, cy + sin(x / 22f) * (hh * 0.28f)))
                    }
                    4 -> {
                        val n = 26; val gap = 3.dp.toPx(); val sw = (w - gap * (n - 1)) / n
                        for (i in 0 until n) {
                            val on = (i + 0.5f) / n <= p
                            drawRoundRect(if (on) acc else track, Offset(i * (sw + gap), cy - 5.dp.toPx()), Size(sw, 10.dp.toPx()), CornerRadius(3.dp.toPx()))
                        }
                    }
                    5 -> {
                        val n = 30
                        for (i in 0 until n) {
                            val fx = (i + 0.5f) / n
                            drawCircle(if (fx <= p) acc else track, if (abs(fx - p) < 0.02f) 6.dp.toPx() else 3.dp.toPx(), Offset(w * fx, cy))
                        }
                    }
                    6 -> {
                        val n = 44; val gap = 2.dp.toPx(); val bw = (w - gap * (n - 1)) / n
                        for (i in 0 until n) {
                            val fx = (i + 0.5f) / n
                            val bh = hh * (0.28f + 0.62f * abs(sin(i * 0.9f) * sin(i * 0.37f + 1f)))
                            drawRoundRect(if (fx <= p) acc else track, Offset(i * (bw + gap), cy - bh / 2), Size(bw, bh), CornerRadius(bw / 2))
                        }
                    }
                    7 -> {
                        drawLine(acc.copy(alpha = 0.18f), Offset(0f, cy), Offset(x, cy), 12.dp.toPx(), StrokeCap.Round)
                        drawLine(acc.copy(alpha = 0.35f), Offset(0f, cy), Offset(x, cy), 6.dp.toPx(), StrokeCap.Round)
                        drawLine(Color.White, Offset(0f, cy), Offset(x, cy), 2.dp.toPx(), StrokeCap.Round)
                        drawLine(track, Offset(x, cy), Offset(w, cy), 2.dp.toPx(), StrokeCap.Round)
                        drawCircle(acc.copy(alpha = 0.4f), 9.dp.toPx(), Offset(x, cy))
                        drawCircle(Color.White, 4.dp.toPx(), Offset(x, cy))
                    }
                    9 -> {
                        val th = 14.dp.toPx()
                        drawRoundRect(track, Offset(0f, cy - th / 2), Size(w, th), CornerRadius(th / 2))
                        drawRoundRect(acc, Offset(0f, cy - th / 2), Size(x.coerceAtLeast(th), th), CornerRadius(th / 2))
                        drawRoundRect(Color.White, Offset(x - 3.dp.toPx(), cy - 11.dp.toPx()), Size(6.dp.toPx(), 22.dp.toPx()), CornerRadius(3.dp.toPx()))
                    }
                    10 -> {
                        val n = 14
                        for (i in 0 until n) { val fx = (i + 0.5f) / n; drawCircle(if (fx <= p) acc else track, 6.dp.toPx(), Offset(w * fx, cy)) }
                        drawCircle(Color.White, 10.dp.toPx(), Offset(x, cy)); drawCircle(acc, 5.dp.toPx(), Offset(x, cy))
                    }
                    11 -> {
                        val n = 24; val gap = 3.dp.toPx(); val bw = (w - gap * (n - 1)) / n
                        for (i in 0 until n) {
                            val fx = (i + 0.5f) / n; val bh = hh * (0.2f + 0.78f * fx)
                            drawRoundRect(if (fx <= p) acc else track, Offset(i * (bw + gap), hh - bh), Size(bw, bh), CornerRadius(bw / 3))
                        }
                    }
                    12 -> {
                        val br = Brush.horizontalGradient(listOf(acc, Color(0xFFFF7EC8), Color(0xFFFFE066)), 0f, w)
                        drawLine(track, Offset(0f, cy), Offset(w, cy), 6.dp.toPx(), StrokeCap.Round)
                        drawLine(br, Offset(0f, cy), Offset(x.coerceAtLeast(1f), cy), 6.dp.toPx(), StrokeCap.Round)
                        drawCircle(Color.White.copy(alpha = 0.35f), 12.dp.toPx(), Offset(x, cy)); drawCircle(Color.White, 6.dp.toPx(), Offset(x, cy))
                    }
                    13 -> {
                        val ty = cy - 6.dp.toPx()
                        drawLine(track, Offset(0f, cy + 7.dp.toPx()), Offset(w, cy + 7.dp.toPx()), 2.dp.toPx())
                        drawLine(acc, Offset(0f, ty), Offset(x, ty), 5.dp.toPx(), StrokeCap.Round)
                        val d = Path().apply { moveTo(x, ty - 9.dp.toPx()); lineTo(x + 7.dp.toPx(), ty); lineTo(x, ty + 9.dp.toPx()); lineTo(x - 7.dp.toPx(), ty); close() }
                        drawPath(d, Color.White)
                    }
                    8 -> {
                        val n = 60
                        for (i in 0..n) {
                            val fx = i / n.toFloat(); val major = i % 5 == 0
                            val th = if (major) hh * 0.55f else hh * 0.3f
                            drawLine(if (fx <= p) acc else track, Offset(w * fx, cy - th / 2), Offset(w * fx, cy + th / 2), if (major) 2.dp.toPx() else 1.dp.toPx())
                        }
                        drawLine(acc, Offset(x, 0f), Offset(x, hh), 2.5.dp.toPx())
                    }
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().height(if (Sizes.fit) 18.dp else 26.dp).combinedClickable(onClick = {}, onLongClick = { cycle() }),
            contentAlignment = Alignment.Center
        ) {
            if (UiPrefs.showLabels) Text("Barra: ${seekBarNames[style]} · mantén pulsado aquí para cambiar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
    }
}

// ---------------------------------------------------------------- botones de control (10 estilos)
@Composable
fun CtlButton(style: Int, icon: ImageVector, sizeDp0: Int, big: Boolean, active: Boolean, onClick: () -> Unit, desc: String,
               scanDir: Int = 0, getPos: () -> Long = { 0L }, getDur: () -> Long = { 0L }, onScan: (Long) -> Unit = {}) {
    val acc = skinAccent()
    val on = MaterialTheme.colorScheme.onSurface
    val sec = LocalSkin.current.accent2.takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.secondary
    val prefs = LocalPrefs.current
    val tint = if (active || big) acc else on
    val bigFill = if (acc.luminance() > 0.55f) Color(0xFF101010) else Color.White
    val sizeDp = (sizeDp0 * Sizes.ctl).toInt()
    var mod: Modifier = Modifier.size(sizeDp.dp)
    var iconTint = tint
    when (style) {
        10 -> { mod = mod.clip(CircleShape).background(on.copy(alpha = 0.14f)).border(1.dp, on.copy(alpha = 0.35f), CircleShape); iconTint = if (big) acc else on }
        11 -> { mod = mod.border(1.5.dp, tint.copy(alpha = 0.5f), CircleShape).padding(4.dp).border(2.dp, tint, CircleShape) }
        12 -> { mod = mod.shadow(8.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.surface); iconTint = tint }
        13 -> { mod = mod.clip(RoundedCornerShape(32)).background(if (big) acc else acc.copy(alpha = 0.16f)); if (big) iconTint = bigFill }
        14 -> { mod = mod.clip(CircleShape).background(Brush.verticalGradient(listOf(acc, acc.copy(alpha = 0.45f)))); iconTint = bigFill }
        0 -> { mod = mod.clip(CircleShape).background(if (big) acc.copy(alpha = 0.22f) else Color.Transparent) }
        1 -> { mod = mod.clip(RoundedCornerShape(10.dp)).background(if (big) acc else on.copy(alpha = 0.10f)); if (big) iconTint = bigFill }
        2 -> { mod = mod.clip(CircleShape).border(2.dp, tint, CircleShape) }
        3 -> { mod = mod.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).border(1.5.dp, acc, CircleShape); iconTint = acc }
        4 -> { mod = Modifier.size(width = (sizeDp * 1.35f).dp, height = sizeDp.dp).clip(RoundedCornerShape(50)).background(if (big) acc else on.copy(alpha = 0.12f)); if (big) iconTint = bigFill }
        5 -> { mod = mod.clip(CircleShape).background(Brush.linearGradient(listOf(acc, sec))); iconTint = Color.White }
        6 -> { iconTint = tint }
        7 -> { mod = mod.clip(RoundedCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 4.dp, bottomStart = 4.dp)).background(if (big) acc else on.copy(alpha = 0.12f)); if (big) iconTint = bigFill }
        8 -> { mod = mod.clip(RoundedCornerShape(3.dp)).background(if (big) acc else MaterialTheme.colorScheme.surface).border(2.dp, on, RoundedCornerShape(3.dp)); if (big) iconTint = bigFill }
        9 -> { mod = mod.clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF3A3A3A), Color(0xFF0E0E0E)))).border(2.dp, Color(0xFF555555), CircleShape); iconTint = if (active || big) acc else Color(0xFFEDEDED) }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val clickNow = androidx.compose.runtime.rememberUpdatedState(onClick)
    val scanMod = if (scanDir == 0) mod.combinedClickable(
        onClick = onClick,
        onLongClick = { if (big && prefs != null) UiPrefs.setCtl(prefs, (UiPrefs.ctlStyle + 1) % ctlStyleNames.size) }
    ) else mod.pointerInput(scanDir) {
        // Toque corto = pista anterior/siguiente. Mantener pulsado = adelantar/retroceder rapido y cada vez mas rapido.
        var scanning = false
        detectTapGestures(
            onPress = {
                scanning = false
                val job = scope.launch {
                    kotlinx.coroutines.delay(400L)
                    scanning = true
                    MascotUi.scanDir = if (MascotUi.anim) scanDir else 0
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    var target = getPos()
                    var tick = 0
                    val pl = if (scanDir > 0) Out.player else null
                    val baseSpeed = try { pl?.playbackParameters?.speed ?: 1f } catch (t: Throwable) { 1f }
                    try {
                        while (true) {
                            if (pl != null) {
                                // Adelantar suave: sube la velocidad de reproduccion (sin saltos), de 2x a 6x.
                                pl.setPlaybackParameters(androidx.media3.common.PlaybackParameters((2f + tick * 0.12f).coerceAtMost(6f), 1f))
                                if (getDur() > 0 && getPos() >= getDur() - 1500L) break
                            } else {
                                val step = (1000L + tick * 250L).coerceAtMost(6000L)
                                target = (target + scanDir * step).coerceIn(0L, (getDur() - 500L).coerceAtLeast(0L))
                                onScan(target)
                            }
                            tick++
                            kotlinx.coroutines.delay(if (pl != null) 150L else 220L)
                        }
                    } finally {
                        try { pl?.setPlaybackParameters(androidx.media3.common.PlaybackParameters(baseSpeed, 1f)) } catch (t: Throwable) { }
                    }
                }
                tryAwaitRelease()
                job.cancel()
                MascotUi.scanDir = 0
            },
            onTap = { if (!scanning) clickNow.value() }
        )
    }
    Box(
        modifier = scanMod,
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = iconTint, modifier = Modifier.size((sizeDp * 0.55f).dp))
    }
}

// ---------------------------------------------------------------- volumen del sistema (6 estilos)
val volStyleNames = listOf("Barra", "Botones − / +", "Segmentos", "Píldora", "Perilla", "Neón", "Gota", "LED", "Medio arco", "Presets", "Marcas")

@Composable
fun VolumeControl() {
    val ctx = LocalContext.current
    val prefs = LocalPrefs.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vi by remember { mutableStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    LaunchedEffect(Unit) { while (true) { vi = am.getStreamVolume(AudioManager.STREAM_MUSIC); delay(700) } }
    val set = { n: Int -> val c = n.coerceIn(0, max); vi = c; am.setStreamVolume(AudioManager.STREAM_MUSIC, c, 0) }
    val v = vi.toFloat() / max
    val style = Sizes.volStyle.coerceIn(0, volStyleNames.size - 1)
    val acc = skinAccent()
    val on = MaterialTheme.colorScheme.onSurface
    val dim = on.copy(alpha = 0.18f)
    val cycle = { if (prefs != null) Sizes.setVol(prefs, (style + 1) % volStyleNames.size) }
    val ic = if (vi <= 0) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (style) {
            0 -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.VolumeDown, null, tint = on.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                Slider(value = v, onValueChange = { set((it * max).toInt()) }, modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = acc, activeTrackColor = acc))
                Icon(Icons.Rounded.VolumeUp, null, tint = on.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
            }
            1 -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FilledTonalIconButton(onClick = { set(vi - 1) }) { Icon(Icons.Rounded.Remove, "Bajar volumen") }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 64.dp)) {
                    Icon(ic, null, tint = acc); Text("${(v * 100).toInt()}%", fontWeight = FontWeight.Bold)
                }
                FilledTonalIconButton(onClick = { set(vi + 1) }) { Icon(Icons.Rounded.Add, "Subir volumen") }
            }
            2 -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = { set(vi - 1) }) { Icon(Icons.Rounded.VolumeDown, "Bajar volumen") }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f).height(30.dp)) {
                    for (i in 1..max) Box(
                        Modifier.weight(1f).height((8 + 22f * i / max).dp).clip(RoundedCornerShape(2.dp))
                            .background(if (i <= vi) acc else dim).clickable { set(i) }
                    )
                }
                IconButton(onClick = { set(vi + 1) }) { Icon(Icons.Rounded.VolumeUp, "Subir volumen") }
            }
            3 -> Box(
                Modifier.fillMaxWidth(0.8f).height(40.dp).clip(RoundedCornerShape(50)).background(dim)
                    .pointerInput(max) { detectHorizontalDragGestures { c, _ -> c.consume(); set(Math.round(c.position.x / size.width * max)) } }
                    .pointerInput(max) { detectTapGestures { o -> set(Math.round(o.x / size.width * max)) } }
            ) {
                Box(Modifier.fillMaxWidth(v.coerceIn(0.08f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(acc.copy(alpha = 0.6f), acc))))
                Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ic, null, tint = if (acc.luminance() > 0.55f) Color.Black else Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.weight(1f)); Text("${(v * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
            4 -> {
                var acum by remember { mutableStateOf(0f) }
                Box(
                    Modifier.size(84.dp)
                        .pointerInput(max) { detectDragGestures { c, d -> c.consume(); acum += -d.y / 14f; val st = acum.toInt(); if (st != 0) { acum -= st; set(vi + st) } } },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val s = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(dim, 135f, 270f, false, style = s)
                        drawArc(acc, 135f, 270f * v, false, style = s)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(ic, null, tint = acc, modifier = Modifier.size(20.dp)); Text("${(v * 100).toInt()}", fontWeight = FontWeight.Bold) }
                }
                Text("Desliza hacia arriba o abajo", style = MaterialTheme.typography.labelSmall, color = on.copy(alpha = 0.5f))
            }
            6 -> Box(
                Modifier.fillMaxWidth(0.9f).height(44.dp)
                    .pointerInput(max) { detectHorizontalDragGestures { c, _ -> c.consume(); set(Math.round(c.position.x / size.width * max)) } }
                    .pointerInput(max) { detectTapGestures { o -> set(Math.round(o.x / size.width * max)) } }
            ) {
                Box(Modifier.align(Alignment.Center).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(dim))
                Box(Modifier.align(Alignment.CenterStart).fillMaxWidth(v.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(50)).background(acc))
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    Box(Modifier.offset(x = (maxWidth - 40.dp) * v).size(40.dp).clip(CircleShape).background(acc), contentAlignment = Alignment.Center) {
                        Text("${(v * 100).toInt()}", fontWeight = FontWeight.Bold, color = if (acc.luminance() > 0.55f) Color.Black else Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            7 -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { set(vi - 1) }) { Icon(Icons.Rounded.VolumeDown, "Bajar volumen") }
                Canvas(
                    Modifier.weight(1f).height(28.dp)
                        .pointerInput(max) { detectTapGestures { o -> set(Math.round(o.x / size.width * max)) } }
                        .pointerInput(max) { detectHorizontalDragGestures { c, _ -> c.consume(); set(Math.round(c.position.x / size.width * max)) } }
                ) {
                    val n = 20; val gap = 3.dp.toPx(); val sw = (size.width - gap * (n - 1)) / n
                    for (i in 0 until n) {
                        val f = (i + 1f) / n
                        val col = if (f < 0.6f) Color(0xFF4CAF50) else if (f < 0.85f) Color(0xFFFFC107) else Color(0xFFF44336)
                        drawRoundRect(if (f <= v + 0.001f) col else dim, Offset(i * (sw + gap), 0f), Size(sw, size.height), CornerRadius(3.dp.toPx()))
                    }
                }
                IconButton(onClick = { set(vi + 1) }) { Icon(Icons.Rounded.VolumeUp, "Subir volumen") }
            }
            8 -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalIconButton(onClick = { set(vi - 1) }) { Icon(Icons.Rounded.Remove, "Bajar volumen") }
                Box(
                    Modifier.size(width = 130.dp, height = 78.dp)
                        .pointerInput(max) { detectTapGestures { o -> set(Math.round((o.x / size.width) * max)) } }
                        .pointerInput(max) { detectHorizontalDragGestures { c, _ -> c.consume(); set(Math.round(c.position.x / size.width * max)) } },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val s = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                        val d = size.width - 20.dp.toPx()
                        drawArc(dim, 180f, 180f, false, topLeft = Offset(10.dp.toPx(), 10.dp.toPx()), size = Size(d, d), style = s)
                        drawArc(acc, 180f, 180f * v, false, topLeft = Offset(10.dp.toPx(), 10.dp.toPx()), size = Size(d, d), style = s)
                    }
                    Text("${(v * 100).toInt()}%", fontWeight = FontWeight.Bold)
                }
                FilledTonalIconButton(onClick = { set(vi + 1) }) { Icon(Icons.Rounded.Add, "Subir volumen") }
            }
            9 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedIconButton(onClick = { set(vi - 1) }) { Icon(Icons.Rounded.Remove, "Bajar volumen") }
                    Text("${(v * 100).toInt()}%", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = acc)
                    OutlinedIconButton(onClick = { set(vi + 1) }) { Icon(Icons.Rounded.Add, "Subir volumen") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { f -> FilterChip(selected = abs(v - f) < 0.07f, onClick = { set(Math.round(f * max)) }, label = { Text("${(f * 100).toInt()}") }) }
                }
            }
            10 -> Canvas(
                Modifier.fillMaxWidth().height(36.dp)
                    .pointerInput(max) { detectTapGestures { o -> set(Math.round(o.x / size.width * max)) } }
                    .pointerInput(max) { detectHorizontalDragGestures { c, _ -> c.consume(); set(Math.round(c.position.x / size.width * max)) } }
            ) {
                val n = 40
                for (i in 0..n) {
                    val f = i / n.toFloat(); val major = i % 5 == 0
                    val th = if (major) size.height * 0.6f else size.height * 0.3f
                    drawLine(if (f <= v) acc else dim, Offset(size.width * f, size.height - th), Offset(size.width * f, size.height), if (major) 2.dp.toPx() else 1.dp.toPx())
                }
                val x = size.width * v
                val tri = Path().apply { moveTo(x, size.height * 0.35f); lineTo(x - 7.dp.toPx(), 0f); lineTo(x + 7.dp.toPx(), 0f); close() }
                drawPath(tri, acc)
            }
            5 -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { set(vi - 1) }) { Icon(Icons.Rounded.VolumeDown, "Bajar", tint = acc) }
                Canvas(
                    Modifier.weight(1f).height(26.dp)
                        .pointerInput(max) { detectTapGestures { o -> set(Math.round(o.x / size.width * max)) } }
                        .pointerInput(max) { detectHorizontalDragGestures { c, _ -> c.consume(); set(Math.round(c.position.x / size.width * max)) } }
                ) {
                    val cy = size.height / 2; val x = size.width * v
                    drawLine(dim, Offset(0f, cy), Offset(size.width, cy), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(acc.copy(alpha = 0.25f), Offset(0f, cy), Offset(x, cy), 12.dp.toPx(), StrokeCap.Round)
                    drawLine(acc.copy(alpha = 0.5f), Offset(0f, cy), Offset(x, cy), 6.dp.toPx(), StrokeCap.Round)
                    drawLine(Color.White, Offset(0f, cy), Offset(x, cy), 2.dp.toPx(), StrokeCap.Round)
                    drawCircle(Color.White, 5.dp.toPx(), Offset(x, cy))
                }
                IconButton(onClick = { set(vi + 1) }) { Icon(Icons.Rounded.VolumeUp, "Subir", tint = acc) }
            }
        }
        Box(Modifier.fillMaxWidth().height(if (Sizes.fit) 16.dp else 22.dp).combinedClickable(onClick = {}, onLongClick = { cycle() }), contentAlignment = Alignment.Center) {
            if (UiPrefs.showLabels) Text("Volumen: ${volStyleNames[style]} · mantén pulsado aquí para cambiar", style = MaterialTheme.typography.labelSmall, color = on.copy(alpha = 0.55f))
        }
    }
}

// ---------------------------------------------------------------- chips: dormir, velocidad, cola
@Composable
fun SleepChip() {
    var open by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val endAt = SleepTimer.endAtMs.longValue
    val left = SleepTimer.tracksLeft.intValue
    val label = when {
        endAt > 0L && endAt > now -> "Dormir ${((endAt - now) / 60000L + 1)} min"
        left > 0 -> "Dormir: $left pistas"
        else -> "Dormir"
    }
    AssistChip(onClick = { open = true }, label = { Text(label) }, leadingIcon = { Icon(Icons.Rounded.Bedtime, null, modifier = Modifier.size(16.dp)) })
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Temporizador de sueño") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Apagar en:")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(15, 30, 45, 60, 90).forEach { m -> FilterChip(selected = false, onClick = { SleepTimer.startMinutes(m); open = false }, label = { Text("$m min") }) }
                    }
                    Text("O al terminar:")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(1, 2, 3, 5).forEach { n -> FilterChip(selected = false, onClick = { SleepTimer.startTracks(n); open = false }, label = { Text(if (n == 1) "1 pista" else "$n pistas") }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cerrar") } },
            dismissButton = { if (SleepTimer.active()) TextButton(onClick = { SleepTimer.cancel(); open = false }) { Text("Cancelar temporizador") } }
        )
    }
}

@Composable
fun SpeedChip() {
    var open by remember { mutableStateOf(false) }
    var sp by remember { mutableStateOf(QueueBridge.speed()) }
    var pitch by remember { mutableStateOf(QueueBridge.pitchFollows()) }
    AssistChip(onClick = { sp = QueueBridge.speed(); pitch = QueueBridge.pitchFollows(); open = true },
        label = { Text(if (sp == 1f) "1x" else String.format("%.2fx", sp).trimEnd('0').trimEnd('.') + "x".let { "" }) },
        leadingIcon = { Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp)) })
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Velocidad") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(String.format("%.2fx", sp), style = MaterialTheme.typography.titleLarge)
                    Slider(value = sp, onValueChange = { sp = (Math.round(it * 20f) / 20f); QueueBridge.setSpeed(sp, pitch) }, valueRange = 0.5f..2f)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { f -> FilterChip(selected = sp == f, onClick = { sp = f; QueueBridge.setSpeed(f, pitch) }, label = { Text("${f}x") }) }
                    }
                    SwitchRow("El tono acompaña", "Apagado: cambia velocidad sin cambiar el tono", pitch) { pitch = it; QueueBridge.setSpeed(sp, it) }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Bucle A-B: " + (if (AbLoop.a < 0) "sin marcar" else "A " + (AbLoop.a / 1000) + " s") + (if (AbLoop.b > AbLoop.a && AbLoop.a >= 0) "  B " + (AbLoop.b / 1000) + " s" else ""), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); TetiInfo("bucle ab") }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { Out.player?.let { AbLoop.a = it.currentPosition; if (AbLoop.b <= AbLoop.a) AbLoop.b = -1L } }) { Text("Marcar A") }
                        OutlinedButton(onClick = { Out.player?.let { if (AbLoop.a >= 0 && it.currentPosition > AbLoop.a + 500) AbLoop.b = it.currentPosition } }) { Text("Marcar B") }
                        TextButton(onClick = { AbLoop.clear() }) { Text("Quitar") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Listo") } },
            dismissButton = { TextButton(onClick = { sp = 1f; QueueBridge.setSpeed(1f, pitch) }) { Text("Normal") } }
        )
    }
}

@Composable
fun QueueChip() {
    var open by remember { mutableStateOf(false) }
    val ver = QueueBridge.version.intValue
    val req = QueueBridge.openRequest.intValue
    LaunchedEffect(req) { if (req > 0) open = true }
    val items = remember(ver, open) { QueueBridge.items() }
    AssistChip(onClick = { open = true }, label = { Text("Cola (${items.size})") }, leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, modifier = Modifier.size(16.dp)) })
    if (open) QueueDialog(onClose = { open = false })
}

@Composable
fun QueueDialog(onClose: () -> Unit) {
    var tick by remember { mutableStateOf(0) }
    val ver = QueueBridge.version.intValue
    val items = remember(ver, tick) { QueueBridge.items() }
    val cur = remember(ver, tick) { QueueBridge.current() }
    val acc = skinAccent()
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { if (cur > 2) listState.scrollToItem((cur - 1).coerceAtLeast(0)) }
    Dialog(onDismissRequest = onClose) {
        SCard(modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp), radius = 28) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val curUri = items.getOrNull(cur)
                Row(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(acc.copy(alpha = 0.28f), Color.Transparent))).padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QueueThumb(curUri?.let { QueueBridge.artOf(it) }, 72, true)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("EN COLA", style = MaterialTheme.typography.labelSmall, color = acc, fontWeight = FontWeight.Bold)
                        Text(curUri?.let { QueueBridge.titleOf(it) } ?: "Vacía", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(curUri?.let { QueueBridge.artistOf(it) } ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                        Text("${items.size} pistas · suena la ${if (items.isEmpty()) 0 else cur + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("before" to "Quitar anteriores", "after" to "Quitar siguientes", "only" to "Solo la actual", "dups" to "Quitar duplicadas", "shuffle" to "Mezclar siguientes").forEach { (k, l) ->
                        AssistChip(onClick = { QueueBridge.tool(k); tick++ }, label = { Text(l) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(state = listState, modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    itemsIndexed(items, key = { i, u -> "$i$u" }) { i, u ->
                        val isCur = i == cur
                        var dragY by remember(i, u) { mutableFloatStateOf(0f) }
                        val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().zIndex(if (dragY != 0f) 1f else 0f).graphicsLayer { translationY = dragY; alpha = if (dragY != 0f) 0.9f else 1f }.clip(skinShape(14))
                                .background(if (isCur) acc.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable { QueueBridge.play(i); tick++ }.padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                                if (isCur) Icon(Icons.Rounded.GraphicEq, null, tint = acc, modifier = Modifier.size(18.dp))
                                else Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                            }
                            QueueThumb(QueueBridge.artOf(u), 44, isCur)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(QueueBridge.titleOf(u), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium, style = MaterialTheme.typography.bodyMedium, color = if (isCur) acc else MaterialTheme.colorScheme.onSurface)
                                Text(QueueBridge.artistOf(u), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                            }
                            Column {
                                IconButton(onClick = { QueueBridge.move(i, i - 1); tick++ }, enabled = i > 0, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir", modifier = Modifier.size(20.dp)) }
                                IconButton(onClick = { QueueBridge.move(i, i + 1); tick++ }, enabled = i < items.size - 1, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, "Bajar", modifier = Modifier.size(20.dp)) }
                            }
                            Icon(Icons.Rounded.DragHandle, "Arrastrar para ordenar", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.size(34.dp).padding(6.dp).pointerInput(i, u) {
                                    detectDragGestures(onDragEnd = {
                                        val n = Math.round(dragY / rowPx); val to = (i + n).coerceIn(0, items.size - 1)
                                        dragY = 0f
                                        if (to != i) { QueueBridge.move(i, to); tick++ }
                                    }, onDragCancel = { dragY = 0f }) { c, d -> c.consume(); dragY += d.y }
                                })
                            IconButton(onClick = { QueueBridge.remove(i); tick++ }, enabled = items.size > 1, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, "Quitar", modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }
}

object Sizes {
    var cover by mutableFloatStateOf(0.72f)
    var viz by mutableFloatStateOf(0.9f)
    var ctl by mutableFloatStateOf(0.95f)
    var text by mutableFloatStateOf(0.9f)
    var volStyle by mutableIntStateOf(0)
    var showViz by mutableStateOf(true)
    var fit by mutableStateOf(true)
    var xfade by mutableIntStateOf(0)
    var hideQueueFocus by mutableStateOf(true)
    var hideSpeedFocus by mutableStateOf(true)
    fun load(p: SharedPreferences) {
        cover = sF(p, "sz_cover", 0.72f); viz = sF(p, "sz_viz", 0.9f); ctl = sF(p, "sz_ctl", 0.95f); text = sF(p, "sz_text", 0.9f)
        volStyle = sI(p, "vol_style", 0); showViz = sB(p, "show_viz", true); fit = sB(p, "fit_screen", true); xfade = sI(p, "xfade_ms", 0)
        hideQueueFocus = sB(p, "focus_hide_queue", true); hideSpeedFocus = sB(p, "focus_hide_speed", true)
    }
    fun setF(p: SharedPreferences, key: String, v: Float) {
        when (key) { "sz_cover" -> cover = v; "sz_viz" -> viz = v; "sz_ctl" -> ctl = v; "sz_text" -> text = v }
        p.edit().putFloat(key, v).apply()
    }
    fun setB(p: SharedPreferences, key: String, v: Boolean) {
        when (key) { "fit_screen" -> fit = v; "show_viz" -> showViz = v; "focus_hide_queue" -> hideQueueFocus = v; "focus_hide_speed" -> hideSpeedFocus = v }
        p.edit().putBoolean(key, v).apply()
    }
    fun setXfade(p: SharedPreferences, v: Int) { xfade = v; p.edit().putInt("xfade_ms", v).apply() }
    fun setVol(p: SharedPreferences, v: Int) { volStyle = v; p.edit().putInt("vol_style", v).apply() }
    fun reset(p: SharedPreferences) { setF(p, "sz_cover", 0.72f); setF(p, "sz_viz", 0.9f); setF(p, "sz_ctl", 0.95f); setF(p, "sz_text", 0.9f) }
}

@Composable
fun SwitchRowI(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, null, tint = skinAccent(), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
