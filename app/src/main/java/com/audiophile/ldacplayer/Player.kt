@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.audiophile.ldacplayer

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

val lyricStyleNames = listOf("Brillo", "Karaoke", "Neón", "Minimal", "Cine")
val lyricColorNames = listOf("Auto", "Blanco", "Amarillo", "Cian", "Verde", "Rosa")
val lyricColors = listOf(0L, 0xFFFFFFFFL, 0xFFFFE066L, 0xFF4DE8FFL, 0xFF6BFF9AL, 0xFFFF7EC8L)

@Composable
fun PlayerTab(
    t: AudioTrackItem?, art: Bitmap?, isPlaying: Boolean, shuffle: Boolean, repeatMode: Int,
    pos: Long, dur: Long, rhythm: RhythmEnergy, coverStyle: AnimatedCoverStyle, vizStyle: MusicVisualizerStyle,
    focus: Boolean, onFocus: (Boolean) -> Unit, parsed: ParsedLyrics?, activeIdx: Int, lyricColor: Long,
    onOpenLyrics: () -> Unit, onOpenDsp: () -> Unit, dspLabel: String,
    onCover: (AnimatedCoverStyle) -> Unit, onViz: (MusicVisualizerStyle) -> Unit,
    onPlay: () -> Unit, onShuffle: () -> Unit, onRepeat: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit,
    isFav: Boolean = false, onFav: () -> Unit = {}, onOpenLibrary: () -> Unit = {},
) {
    val prefs = LocalPrefs.current
    var panel by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    if (showInfo && t != null) TrackInfoSheet(t) { showInfo = false }
    var dragX by remember { mutableStateOf(0f) }
    var dragY by remember { mutableStateOf(0f) }
    val acc = skinAccent()
    val fit = Sizes.fit
    val coverContent: @Composable (Modifier) -> Unit = { sizeMod ->
        Box(
            modifier = sizeMod
                .pointerInput(UiPrefs.showLyrics, coverStyle, focus) {
                    detectTapGestures(
                        onDoubleTap = { if (UiPrefs.showLyrics) panel = !panel },
                        onLongPress = { ExtraStyle.nextCover(prefs, coverStyle, onCover) }
                    )
                }
                .pointerInput(focus) {
                    detectDragGestures(
                        onDragStart = { dragX = 0f; dragY = 0f },
                        onDragEnd = {
                            if (abs(dragX) > abs(dragY)) { if (dragX < -120f) onNext() else if (dragX > 120f) onPrev() }
                            else { if (dragY < -140f) onFocus(true) else if (dragY > 140f) onFocus(false) }
                        }
                    ) { c, d -> c.consume(); dragX += d.x; dragY += d.y }
                },
            contentAlignment = Alignment.Center
        ) {
            if (panel && parsed != null) {
                CoverLyricsPanel(art, parsed, activeIdx, lyricColor, pos)
            } else {
                if (ExtraStyle.cover > 0) CoverXView(ExtraStyle.cover, art, isPlaying, rhythm, Modifier.fillMaxSize())
                else CoverL(art, t?.title ?: "", coverStyle, isPlaying, rhythm, Modifier.fillMaxSize())
            }
            if (t != null) Box(
                Modifier.align(Alignment.TopEnd).padding(10.dp).size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable { onFav() },
                contentAlignment = Alignment.Center
            ) { Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (isFav) "Quitar de favoritas" else "Añadir a favoritas", tint = if (isFav) acc else Color.White) }
        }
    }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val rest: @Composable ColumnScope.() -> Unit = {
        if (UiPrefs.showLabels && !fit && !landscape) Text("Toca dos veces: letras · mantén: cambiar carátula · desliza ↑ pantalla completa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), textAlign = TextAlign.Center)
        val tctx = androidx.compose.ui.platform.LocalContext.current
        Text(t?.title ?: "Elige una carpeta de música", modifier = Modifier.pointerInput(t) { detectTapGestures(onTap = { if (t != null) showInfo = true }, onLongPress = { if (t != null) copyTrackName(tctx, t) }) }, style = MaterialTheme.typography.headlineSmall, fontSize = ((if (landscape) 19f else 24f) * Sizes.text).sp, fontWeight = FontWeight.Bold, maxLines = if (fit || landscape) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (t != null) Text("${t.artist} • ${t.album}", modifier = Modifier.clickable { showInfo = true }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (UiPrefs.showLyrics && parsed != null && parsed.lines.isNotEmpty() && !panel) {
            val line = parsed.lines.getOrNull(activeIdx.coerceAtLeast(0))?.text ?: parsed.lines.first().text
            Text(line, style = MaterialTheme.typography.bodyLarge, color = readable(if (lyricColor != 0L) Color(lyricColor) else acc, lyricBg()), textAlign = TextAlign.Center, maxLines = if (fit || landscape) 1 else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clip(skinShape(12)).clickable { onOpenLyrics() }.padding(if (fit) 2.dp else 6.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            val fp = LocalPrefs.current
            val fctx = androidx.compose.ui.platform.LocalContext.current
            if (fp == null || !sB(fp, "fs_hide_dsp", false)) AssistChip(onClick = onOpenDsp, label = { Text(dspLabel) }, leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, modifier = Modifier.size(16.dp)) })
            if (!(focus && Sizes.hideQueueFocus)) QueueChip()
            if (!(focus && Sizes.hideQueueFocus)) LibraryOrbButton(onOpenLibrary)
            if (!(focus && Sizes.hideSpeedFocus)) SpeedChip()
            if (fp == null || !sB(fp, "fs_hide_sleep", false)) SleepChip()
            RecHook.chip(t, pos)
            if (t != null) AssistChip(onClick = { ShareFile.share(fctx, t) }, label = { Text("Compartir") }, leadingIcon = { Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp)) })
            if (t != null && YtHook.personal && t.uri.scheme == "ytm") { val dl = YtHook.rememberDownloader(); AssistChip(onClick = { dl(listOf(OTrack(t.uri.lastPathSegment ?: "", t.title, t.artist, null, t.uri.toString(), ""))) }, label = { Text(DlHook.dl) }, leadingIcon = { Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp)) }) }
            if (fp != null && sB(fp, "fs_route", true)) AssistChip(onClick = { }, label = { Text(RouteInfo.text(fctx, fp)) }, leadingIcon = { Icon(Icons.Rounded.Headphones, null, modifier = Modifier.size(16.dp)) })
        }
        if (Sizes.showViz) Box(
            Modifier.fillMaxWidth().height((if (landscape) 40f else ((if (fit) (if (focus) 80 else 56) else (if (focus) 120 else 84)) * Sizes.viz)).dp)
                .pointerInput(vizStyle) { detectTapGestures(onLongPress = { ExtraStyle.nextViz(prefs, vizStyle, onViz) }) }
        ) { if (VizReal.mode.intValue > 0) RealViz(VizReal.mode.intValue, isPlaying) else if (ExtraStyle.viz > 0) VizXView(ExtraStyle.viz, isPlaying, rhythm, Modifier.fillMaxSize()) else VizL(vizStyle, isPlaying, rhythm, Modifier.fillMaxSize()) }
        if (Sizes.showViz && UiPrefs.showLabels && !fit && !landscape) Text("Visual: ${vizStyle.label} (mantén para cambiar)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        StyledSeekBar(progress = if (dur > 0) pos.toFloat() / dur else 0f, onSeekFraction = { onSeek((it * dur).toLong()) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmtTime(pos), style = MaterialTheme.typography.labelMedium); Text(fmtTime(dur), style = MaterialTheme.typography.labelMedium)
        }
        val cs = UiPrefs.ctlStyle.coerceIn(0, ctlStyleNames.size - 1)
        val gOn = remember { prefs == null || sB(prefs, "ctl_gestures", true) }
        val posNow by rememberUpdatedState(pos); val durNow by rememberUpdatedState(dur); val seekNow by rememberUpdatedState(onSeek)
        val gctx = androidx.compose.ui.platform.LocalContext.current
        Row(Modifier.fillMaxWidth().then(if (!gOn) Modifier else Modifier.pointerInput(Unit) {
            var ax = 0f; var ay = 0f; var mode = 0; var target = 0L; var sent = 0L; var volAcc = 0f
            val stepPx = 36.dp.toPx()
            val am = try { gctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager } catch (e: Throwable) { null }
            detectDragGestures(
                onDragStart = { ax = 0f; ay = 0f; mode = 0; target = posNow; sent = posNow; volAcc = 0f },
                onDragEnd = { MascotUi.scanDir = 0 }, onDragCancel = { MascotUi.scanDir = 0 }
            ) { c, d ->
                c.consume(); ax += d.x; ay += d.y
                if (mode == 0 && (abs(ax) > 24f || abs(ay) > 24f)) mode = if (abs(ax) > abs(ay)) 1 else 2
                if (mode == 1) {
                    val dur = durNow
                    if (dur > 0) {
                        target = (target + (d.x / size.width.coerceAtLeast(1) * 60000f).toLong()).coerceIn(0L, (dur - 500L).coerceAtLeast(0L))
                        if (abs(target - sent) >= 400L) { sent = target; seekNow(target) }
                    }
                    MascotUi.scanDir = if (MascotUi.anim) (if (d.x >= 0f) 1 else -1) else 0
                } else if (mode == 2 && am != null) {
                    volAcc += -d.y
                    val steps = (volAcc / stepPx).toInt()
                    if (steps != 0) {
                        volAcc -= steps * stepPx
                        val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                        val cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                        try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (cur + steps).coerceIn(0, mx), 0) } catch (e: Throwable) { }
                    }
                }
            }
        }), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            CtlButton(cs, Icons.Rounded.Shuffle, if (landscape) 36 else 46, false, shuffle, onShuffle, "Mezclar")
            CtlButton(cs, Icons.Rounded.SkipPrevious, if (landscape) 42 else 54, false, false, onPrev, "Anterior (mantén pulsado para retroceder)", -1, { pos }, { dur }, onSeek)
            CtlButton(cs, if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (landscape) 54 else 72, true, true, onPlay, "Reproducir o pausar")
            CtlButton(cs, Icons.Rounded.SkipNext, if (landscape) 42 else 54, false, false, onNext, "Siguiente (mantén pulsado para adelantar)", 1, { pos }, { dur }, onSeek)
            CtlButton(cs, if (repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, if (landscape) 36 else 46, false, repeatMode != 0, onRepeat, "Repetir")
        }
        if (UiPrefs.showLabels && !fit && !landscape) Text("Botones: ${ctlStyleNames[cs]} (mantén pulsado ▶ para cambiar)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        VolumeControl()
        if (!fit && !landscape) Spacer(Modifier.height(12.dp))
    }
    if (landscape) {
        // Horizontal: caratula a la izquierda (cuadrada, alto completo) y todo lo demas a la derecha con scroll.
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.fillMaxHeight().weight(0.8f), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                coverContent(Modifier.size(side))
            }
            Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { rest() }
        }
    } else
    Column(
        modifier = (if (fit) Modifier.fillMaxSize() else Modifier.fillMaxSize().verticalScroll(rememberScrollState())).padding(horizontal = 18.dp, vertical = if (fit) 2.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (fit) 3.dp else 10.dp)
    ) {
        if (fit) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val frac = if (focus) (Sizes.cover + 0.18f).coerceAtMost(1f) else Sizes.cover
                val side = minOf(maxWidth * frac, maxHeight)
                coverContent(Modifier.size(side))
            }
        } else coverContent(Modifier.fillMaxWidth(if (focus) (Sizes.cover + 0.18f).coerceAtMost(1f) else Sizes.cover).aspectRatio(1f))
        rest()
    }
}

@Composable
fun CoverLyricsPanel(art: Bitmap?, parsed: ParsedLyrics, active: Int, lyricColor: Long, pos: Long) {
    val prefs = LocalPrefs.current
    val style = UiPrefs.lyricStyle.coerceIn(0, 4)
    val acc = readable(if (lyricColor != 0L) Color(lyricColor) else skinAccent(), Color(0xFF0A0A0A))
    val ls = rememberLazyListState()
    LaunchedEffect(active) { if (active > 1) ls.animateScrollToItem(active - 1) }
    var dx by remember { mutableStateOf(0f) }
    Box(
        Modifier.fillMaxSize().clip(skinShape(24))
            .pointerInput(style) {
                detectDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                    if (prefs != null && abs(dx) > 110f) UiPrefs.setLyric(prefs, ((style + if (dx < 0) 1 else -1) + 5) % 5)
                }) { c, d -> c.consume(); dx += d.x }
            }
    ) {
        if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(22.dp))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (style == 4) 0.88f else 0.76f)))
        LazyColumn(state = ls, modifier = Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(vertical = 60.dp)) {
            itemsIndexed(parsed.lines) { i, l ->
                val on = i == active
                val c = when {
                    style == 2 && on -> acc
                    on -> if (style == 1) Color.White else acc
                    else -> Color.White.copy(alpha = if (style == 3) 0.82f else 0.9f)
                }
                Text(
                    l.text, color = c, textAlign = TextAlign.Center,
                    fontSize = if (on) (if (style == 4) 22.sp else 20.sp) else 15.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (style == 4) FontStyle.Italic else FontStyle.Normal,
                    modifier = Modifier.padding(vertical = 5.dp)
                )
            }
        }
        Text(lyricStyleNames[style] + " · desliza para cambiar", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp))
    }
}

@Composable
fun LyricsTab(parsed: ParsedLyrics?, active: Int, pos: Long, lyricColor: Long, onColor: (Int) -> Unit, offsetMs: Long, onOffset: (Long) -> Unit, onSeek: (Long) -> Unit, title: String, big: Boolean, onBig: (Boolean) -> Unit, onEdit: (() -> Unit)? = null) {
    val acc = readable(if (lyricColor != 0L) Color(lyricColor) else skinAccent(), lyricBg())
    val ls = rememberLazyListState()
    LaunchedEffect(active) { if (active > 2) ls.animateScrollToItem(active - 2) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onEdit != null && !big) IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, "Editar letra") }
            IconButton(onClick = { onBig(!big) }) { Icon(if (big) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (big) "Salir de pantalla completa" else "Letra a pantalla completa") }
        }
        if (parsed == null || parsed.lines.isEmpty()) {
            Text("Esta pista no tiene letra incrustada ni archivo .lrc/.txt junto a ella.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            if (onEdit != null) Button(onClick = onEdit) { Icon(Icons.Rounded.Edit, null); Spacer(Modifier.width(8.dp)); Text("Escribir o pegar la letra") }
            return@Column
        }
        if (!big) Text("Formato: ${parsed.formatLabel}" + if (parsed.isSynced) " · sincronizada" else " · sin tiempos", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        if (!big) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            lyricColorNames.forEachIndexed { i, n -> FilterChip(selected = lyricColor == lyricColors[i], onClick = { onColor(i) }, label = { Text(n) }) }
        }
        if (parsed.isSynced && !big) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ajuste: ${if (offsetMs >= 0) "+" else ""}${offsetMs / 1000.0} s", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            OutlinedButton(onClick = { onOffset(offsetMs - 250) }) { Text("−0.25") }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = { onOffset(offsetMs + 250) }) { Text("+0.25") }
        }
        LazyColumn(state = ls, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(parsed.lines) { i, l ->
                val on = i == active
                Row(Modifier.fillMaxWidth().clip(skinShape(10)).clickable(enabled = l.timeMs != null) { l.timeMs?.let(onSeek) }.padding(vertical = 6.dp, horizontal = 4.dp)) {
                    if (l.timeMs != null) Text(fmtTime(l.timeMs!!), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), modifier = Modifier.width(40.dp).padding(top = 4.dp))
                    Text(l.text, color = if (on) acc else readable(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f).compositeOver(lyricBg()), lyricBg()), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, fontSize = if (big) (if (on) 30.sp else 22.sp) else (if (on) 20.sp else 16.sp), textAlign = if (big) TextAlign.Center else TextAlign.Start, modifier = if (big) Modifier.fillMaxWidth() else Modifier)
                }
            }
        }
    }
}


/** Sube el contraste de un color de letra contra el fondo hasta 4.5:1 (aclara en fondo oscuro, oscurece en fondo claro). */
@Composable
fun lyricBg(): Color { val s = LocalSkin.current; return if (s.id == 0) MaterialTheme.colorScheme.background else s.bg }

fun readable(c: Color, bg: Color): Color {
    fun ratio(a: Color, b: Color): Float { val l1 = a.luminance(); val l2 = b.luminance(); return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f) }
    val dark = bg.luminance() < 0.5f
    if (ratio(c, bg) >= 9f && (!dark || c.luminance() >= 0.35f)) return c
    val target = if (bg.luminance() < 0.5f) Color.White else Color.Black
    var t = 0.1f
    while (t <= 1f) { val m = androidx.compose.ui.graphics.lerp(c, target, t); if (ratio(m, bg) >= 9f && (!dark || m.luminance() >= 0.35f)) return m; t += 0.1f }
    return target
}


object VizReal {
    val mode = androidx.compose.runtime.mutableIntStateOf(0)
    fun load(p: android.content.SharedPreferences) { mode.intValue = try { p.getInt("viz_real", 0) } catch (t: Throwable) { 0 }; DspMeter.want = mode.intValue > 0 }
    fun set(p: android.content.SharedPreferences, m: Int) { mode.intValue = m; DspMeter.want = m > 0; p.edit().putInt("viz_real", m).apply() }
}

@Composable
fun RealViz(mode: Int, playing: Boolean) {
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(playing) { while (true) { withFrameNanos { tick = it }; if (!playing) kotlinx.coroutines.delay(200) } }
    val acc = skinAccent()
    val acc2 = lerpC(acc, Color.White, 0.45f)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        tick.hashCode()
        val b = DspMeter.bands
        val n = b.size
        val w = size.width; val h = size.height
        when (mode) {
            1 -> { val bw = w / n; for (i in 0 until n) { val v = (if (playing) b[i] else 0.0).toFloat().coerceIn(0.02f, 1f); drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(acc2, acc), startY = h * (1 - v), endY = h), topLeft = androidx.compose.ui.geometry.Offset(i * bw + bw * 0.15f, h * (1 - v)), size = androidx.compose.ui.geometry.Size(bw * 0.7f, h * v), cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw * 0.2f)) } }
            2 -> { val bw = w / n; for (i in 0 until n) { val v = (if (playing) b[i] else 0.0).toFloat().coerceIn(0.02f, 1f); val hh = h * v / 2; drawRoundRect(acc, topLeft = androidx.compose.ui.geometry.Offset(i * bw + bw * 0.15f, h / 2 - hh), size = androidx.compose.ui.geometry.Size(bw * 0.7f, hh * 2), cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw * 0.3f)) } }
            else -> { val cx = w / 2; val cy = h / 2; val r0 = min(w, h) * 0.22f; val rm = min(w, h) * 0.26f
                for (i in 0 until n * 2) { val v = (if (playing) b[if (i < n) i else 2 * n - 1 - i] else 0.0).toFloat().coerceIn(0.02f, 1f); val a = (i / (n * 2f)) * 6.2831855f
                    val c = kotlin.math.cos(a); val s = kotlin.math.sin(a)
                    drawLine(acc, androidx.compose.ui.geometry.Offset(cx + c * r0, cy + s * r0), androidx.compose.ui.geometry.Offset(cx + c * (r0 + rm * v), cy + s * (r0 + rm * v)), strokeWidth = 4f, cap = androidx.compose.ui.graphics.StrokeCap.Round) } }
        }
    }
}
