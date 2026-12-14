package com.audiophile.ldacplayer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Estilos de biblioteca 5 a 9: Ruleta, Orbita, Panal, Abanico, Ola. Solo dibujo; no piden permisos ni red. */
val libViewNames2 = listOf("Ruleta", "Órbita", "Panal", "Abanico", "Ola", "Flotante")
val libViewIcons2 = listOf(Icons.Rounded.Album, Icons.Rounded.Language, Icons.Rounded.Apps, Icons.Rounded.Style, Icons.Rounded.Waves, Icons.Rounded.BubbleChart)

private object HexShape : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width; val h = size.height
        val p = Path().apply {
            moveTo(w / 2f, 0f); lineTo(w, h * 0.25f); lineTo(w, h * 0.75f); lineTo(w / 2f, h); lineTo(0f, h * 0.75f); lineTo(0f, h * 0.25f); close()
        }
        return Outline.Generic(p)
    }
}

@Composable
private fun TetiCenter(size: Dp, playing: Boolean) {
    val bob = if (playing && PerfMode.fancy) {
        val inf = rememberInfiniteTransition(label = "bob")
        inf.animateFloat(-5f, 5f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "b").value
    } else 0f
    Image(painterResource(if (playing) R.drawable.teti_casual_dance else R.drawable.teti_casual_idle), "Teti", Modifier.height(size).graphicsLayer { translationY = bob })
}

/** Datos que el menu de biblioteca de Teti grande necesita (los pone la pantalla principal). */
object BigLib {
    var tracks: List<AudioTrackItem> = emptyList()
    var onPick: (Int) -> Unit = { }
}

/** Menu desplegable en Teti grande: Ruleta o Burbujas alrededor de Teti, con selector. */
@Composable
fun BigLibraryMenu(prefs: android.content.SharedPreferences, currentUri: String?, onClose: () -> Unit) {
    var mode by remember { mutableIntStateOf(prefs.getInt("big_lib_mode", 0).coerceIn(0, 1)) }
    val acc = skinAccent()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)).pointerInput(Unit) { detectDragGestures { c, _ -> c.consume() } }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar biblioteca") }
                FilterChip(selected = mode == 0, onClick = { mode = 0; prefs.edit().putInt("big_lib_mode", 0).apply() }, label = { Text("Ruleta") }, leadingIcon = { Icon(Icons.Rounded.Album, null, Modifier.size(16.dp)) })
                FilterChip(selected = mode == 1, onClick = { mode = 1; prefs.edit().putInt("big_lib_mode", 1).apply() }, label = { Text("Burbujas") }, leadingIcon = { Icon(Icons.Rounded.BubbleChart, null, Modifier.size(16.dp)) })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LibraryWheelViews(if (mode == 0) 5 else 10, BigLib.tracks, currentUri, emptySet(), { }) { i -> BigLib.onPick(i) }
            }
        }
    }
}

@Composable
fun LibraryWheelViews(view: Int, shown: List<AudioTrackItem>, currentUri: String?, favs: Set<String>, onFav: (String) -> Unit, onPlay: (Int) -> Unit) {
    if (shown.isEmpty()) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No hay pistas para mostrar") }; return }
    val cur = remember(currentUri, shown) { shown.indexOfFirst { it.uri.toString() == currentUri }.coerceAtLeast(0) }
    when (view) {
        5 -> LibWheel(shown, cur, currentUri != null, onPlay)
        6 -> LibOrbit(shown, cur, currentUri != null, onPlay)
        7 -> LibHoney(shown, currentUri, onPlay)
        8 -> LibFan(shown, cur, favs, onFav, onPlay)
        9 -> LibWave(shown, currentUri, onPlay)
        else -> LibFloat(shown, cur, currentUri != null, onPlay)
    }
}

@Composable
private fun LibWheel(shown: List<AudioTrackItem>, start: Int, playing: Boolean, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    var pos by remember { mutableFloatStateOf(start.toFloat()) }
    val slots = 11; val step = 2.0 * PI / slots
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = minOf(maxWidth, maxHeight)
        val r = side * 0.36f; val item = side * 0.16f
        val c = Math.round(pos)
        Box(Modifier.fillMaxSize().pointerInput(shown.size) {
            var last = 0f
            detectDragGestures(onDragStart = { o -> last = atan2(o.y - size.height / 2f, o.x - size.width / 2f) }) { ch, _ ->
                ch.consume()
                val p = ch.position
                val a = atan2(p.y - size.height / 2f, p.x - size.width / 2f)
                var da = a - last; if (da > PI) da -= (2 * PI).toFloat(); if (da < -PI) da += (2 * PI).toFloat()
                last = a
                pos = (pos - da / step.toFloat()).coerceIn(0f, (shown.size - 1).toFloat())
            }
        }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(r * 2).border(1.dp, acc.copy(alpha = 0.25f), CircleShape))
            TetiCenter(side * 0.36f, playing)
            for (k in -5..5) {
                val idx = c + k
                if (idx < 0 || idx >= shown.size) continue
                val rel = idx - pos
                val a = rel * step - PI / 2
                val near = (1f - kotlin.math.abs(rel).coerceAtMost(1.5f) / 1.5f)
                ArtBox(shown[idx], Modifier.size(item).offset(x = r * cos(a).toFloat(), y = r * sin(a).toFloat())
                    .graphicsLayer { val s = 0.8f + 0.7f * near; scaleX = s; scaleY = s; alpha = 0.55f + 0.45f * near }
                    .clickable { onPlay(idx) }, CircleShape)
            }
            val t = shown[c.coerceIn(0, shown.size - 1)]
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                Text("${c + 1} de ${shown.size} · gira la ruleta con el dedo, toca una canción", maxLines = 1, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun LibOrbit(shown: List<AudioTrackItem>, start: Int, playing: Boolean, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    val per = 5 + 8 + 12
    val pages = (shown.size + per - 1) / per
    var page by remember { mutableIntStateOf((start / per).coerceIn(0, (pages - 1).coerceAtLeast(0))) }
    val inf = rememberInfiniteTransition(label = "orb")
    val angA by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(90000, easing = LinearEasing)), label = "a")
    val fancy = PerfMode.fancy
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val side = minOf(maxWidth, maxHeight)
            val radii = listOf(0.19f, 0.31f, 0.43f); val counts = listOf(5, 8, 12); val sizes = listOf(0.12f, 0.115f, 0.105f)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                var base = page * per
                for (ring in 0..2) {
                    val rr = side * radii[ring]
                    Box(Modifier.size(rr * 2).border(1.dp, acc.copy(alpha = 0.18f), CircleShape))
                    val dir = if (ring % 2 == 0) 1f else -1f
                    Box(Modifier.size(side).graphicsLayer { rotationZ = if (fancy) angA * dir * (1f + ring * 0.4f) else 0f }, contentAlignment = Alignment.Center) {
                        for (k in 0 until counts[ring]) {
                            val idx = base + k
                            if (idx >= shown.size) break
                            val a = 2 * PI * k / counts[ring]
                            ArtBox(shown[idx], Modifier.size(side * sizes[ring]).offset(x = rr * cos(a).toFloat(), y = rr * sin(a).toFloat())
                                .graphicsLayer { rotationZ = if (fancy) -angA * dir * (1f + ring * 0.4f) else 0f }
                                .clickable { onPlay(idx) }, CircleShape)
                        }
                    }
                    base += counts[ring]
                }
                TetiCenter(side * 0.3f, playing)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Icon(Icons.Rounded.ChevronLeft, "Anterior") }
            Text("Órbita ${page + 1} de ${pages.coerceAtLeast(1)}", style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = { page = (page + 1).coerceAtMost(pages - 1) }, enabled = page < pages - 1) { Icon(Icons.Rounded.ChevronRight, "Siguiente") }
        }
    }
}

@Composable
private fun LibHoney(shown: List<AudioTrackItem>, currentUri: String?, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = 4
        val cell = maxWidth / (cols + 0.4f)
        val rows = remember(shown.size) {
            val out = ArrayList<IntRange>(); var i = 0; var r = 0
            while (i < shown.size) { val n = if (r % 2 == 0) cols else cols - 1; out.add(i until minOf(shown.size, i + n)); i += n; r++ }
            out
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
            itemsIndexed(rows) { _, rg ->
                Row(Modifier.fillMaxWidth().height(cell * 0.87f), horizontalArrangement = Arrangement.Center) {
                    for (idx in rg) {
                        val t = shown[idx]; val isCur = t.uri.toString() == currentUri
                        Box(Modifier.requiredSize(cell).padding(2.dp).clip(HexShape).background(if (isCur) acc else Color0).padding(if (isCur) 3.dp else 0.dp).clip(HexShape).clickable { onPlay(idx) }) {
                            ArtBox(t, Modifier.fillMaxSize(), androidx.compose.ui.graphics.RectangleShape)
                        }
                    }
                }
            }
        }
    }
}
private val Color0 = androidx.compose.ui.graphics.Color.Transparent

@Composable
private fun LibFan(shown: List<AudioTrackItem>, start: Int, favs: Set<String>, onFav: (String) -> Unit, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    var sel by remember { mutableIntStateOf(start) }
    var acc0 by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = minOf(maxWidth, maxHeight * 0.9f)
        val card = side * 0.5f
        Column(Modifier.fillMaxSize().pointerInput(shown.size) {
            detectDragGestures(onDragStart = { acc0 = 0f }, onDragEnd = { acc0 = 0f }) { ch, d ->
                ch.consume(); acc0 += d.x
                val th = 48.dp.toPx()
                while (acc0 > th) { sel = (sel - 1).coerceAtLeast(0); acc0 -= th }
                while (acc0 < -th) { sel = (sel + 1).coerceAtMost(shown.size - 1); acc0 += th }
            }
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                for (k in listOf(-5, 5, -4, 4, -3, 3, -2, 2, -1, 1, 0)) {
                    val idx = sel + k
                    if (idx < 0 || idx >= shown.size) continue
                    key(idx) {
                        val deg by animateFloatAsState(k * 10f, tween(220), label = "d")
                        Box(Modifier.padding(bottom = 6.dp).size(card).graphicsLayer { rotationZ = deg; transformOrigin = TransformOrigin(0.5f, 2.3f) }
                            .border(BorderStroke(if (k == 0) 2.dp else 1.dp, if (k == 0) acc else acc.copy(alpha = 0.3f)), skinShape(16))
                            .clickable { if (k == 0) onPlay(idx) else sel = idx }) {
                            ArtBox(shown[idx], Modifier.fillMaxSize(), skinShape(16))
                        }
                    }
                }
            }
            val t = shown[sel.coerceIn(0, shown.size - 1)]
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(t.artist + " • " + t.album, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val f = t.uri.toString() in favs
                    FilledTonalIconButton(onClick = { onFav(t.uri.toString()) }) { Icon(if (f) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorita") }
                    Button(onClick = { onPlay(sel) }) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Reproducir") }
                }
                Text("${sel + 1} de ${shown.size} · desliza para abrir el abanico", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun LibWave(shown: List<AudioTrackItem>, currentUri: String?, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    val dens = LocalDensity.current
    val amp = with(dens) { 34.dp.toPx() }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp, top = 4.dp)) {
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { TetiCenter(72.dp, currentUri != null) } }
        itemsIndexed(shown, key = { _, t -> t.uri.toString() }) { i, t ->
            val isCur = t.uri.toString() == currentUri
            Row(Modifier.fillMaxWidth(0.82f).graphicsLayer { translationX = (sin(i * 0.6) * amp).toFloat() + amp; rotationZ = (sin(i * 0.6 + 1.0) * 2.0).toFloat() }
                .clip(skinShape(16)).background(if (isCur) acc.copy(alpha = 0.2f) else acc.copy(alpha = 0.07f)).clickable { onPlay(i) }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ArtBox(t, Modifier.size(52.dp), CircleShape); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                    Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                }
            }
        }
    }
}


/** Estilo 10: Teti grande al centro y las canciones flotando como burbujas alrededor (deriva suave). */
@Composable
private fun LibFloat(shown: List<AudioTrackItem>, start: Int, playing: Boolean, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    val per = 10
    val pages = (shown.size + per - 1) / per
    var page by remember { mutableIntStateOf((start / per).coerceIn(0, (pages - 1).coerceAtLeast(0))) }
    val fancy = PerfMode.fancy
    val t = if (fancy) {
        val inf = rememberInfiniteTransition(label = "fl")
        inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "t").value
    } else 0f
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val w = maxWidth; val h = maxHeight
            val m = minOf(w, h)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(m * 0.62f).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(acc.copy(alpha = 0.28f), androidx.compose.ui.graphics.Color.Transparent))))
                TetiCenter(m * 0.62f, playing)
                for (k in 0 until per) {
                    val idx = page * per + k
                    if (idx >= shown.size) break
                    val a = 2 * PI * k / per - PI / 2 + (if (k % 2 == 0) 0.0 else 0.12)
                    val rx = w * (if (k % 2 == 0) 0.40f else 0.33f); val ry = h * (if (k % 2 == 0) 0.40f else 0.34f)
                    val dx = (m * 0.035f) * sin(t * (1 + k % 3) + k * 1.7f)
                    val dy = (m * 0.035f) * cos(t * (1 + (k + 1) % 3) + k * 2.3f)
                    val sz = m * (0.15f + 0.03f * (k % 3))
                    ArtBox(shown[idx], Modifier.size(sz).offset(x = rx * cos(a).toFloat() + dx, y = ry * sin(a).toFloat() + dy)
                        .border(1.5.dp, acc.copy(alpha = 0.55f), CircleShape).clickable { onPlay(idx) }, CircleShape)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { page = if (page > 0) page - 1 else (pages - 1).coerceAtLeast(0) }) { Icon(Icons.Rounded.ChevronLeft, "Anteriores") }
            Text("${page + 1} / ${pages.coerceAtLeast(1)} · toca una burbuja", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            IconButton(onClick = { page = if (page < pages - 1) page + 1 else 0 }) { Icon(Icons.Rounded.ChevronRight, "Siguientes") }
        }
    }
}

/** Boton "Biblioteca" con degradado y brillo suave; reemplaza el chip simple del reproductor. */
@Composable
fun LibraryOrbButton(onClick: () -> Unit) {
    val acc = skinAccent()
    val a2 = androidx.compose.ui.graphics.lerp(acc, androidx.compose.ui.graphics.Color(0xFFFF4FD8), 0.55f)
    val glow = if (PerfMode.fancy) {
        val inf = rememberInfiniteTransition(label = "lb")
        inf.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "g").value
    } else 0.6f
    val fg = if (androidx.compose.ui.graphics.lerp(acc, a2, 0.5f).luminance() > 0.5f) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White
    Row(
        Modifier.clip(CircleShape)
            .border(BorderStroke(1.5.dp, androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(acc.copy(alpha = glow), a2.copy(alpha = glow)))), CircleShape)
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(acc.copy(alpha = 0.85f), a2.copy(alpha = 0.85f))))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(18.dp), tint = fg)
        Text("Biblioteca", color = fg, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
    }
}
