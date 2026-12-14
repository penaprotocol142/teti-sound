package com.audiophile.ldacplayer

import androidx.compose.animation.core.animateFloat
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer

// ============================================================ 29.7: archivos propios (letras y caratulas), buscador, avisos legales

object TetiFiles {
    fun key(u: Uri): String { val s = u.toString(); return Integer.toHexString(s.hashCode()) + "_" + s.length }
    private fun dir(ctx: Context, n: String) = File(ctx.filesDir, n).apply { mkdirs() }
    fun lrcFile(ctx: Context, u: Uri) = File(dir(ctx, "lrc"), key(u) + ".lrc")
    fun coverFile(ctx: Context, u: Uri) = File(dir(ctx, "covers"), key(u) + ".jpg")
    fun readLrc(ctx: Context, u: Uri): String? = try { lrcFile(ctx, u).takeIf { it.exists() }?.readText() } catch (t: Throwable) { null }
    fun loadCover(ctx: Context, u: Uri): Bitmap? = try { coverFile(ctx, u).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } } catch (t: Throwable) { null }

    /** Interpreta texto LRC con [mm:ss.xx]. Sin marcas de tiempo devuelve lineas sin sincronizar. */
    fun parseLrc(text: String): ParsedLyrics {
        val re = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        val out = ArrayList<LyricLine>()
        var synced = false
        for (raw in text.lines()) {
            val ms = re.findAll(raw).toList()
            val body = raw.replace(re, "").trim()
            if (ms.isEmpty()) { if (body.isNotEmpty() && !body.startsWith("[")) out.add(LyricLine(null, body)); continue }
            for (m in ms) {
                val mm = m.groupValues[1].toLong(); val ss = m.groupValues[2].toLong()
                val fr = m.groupValues[3].let { if (it.isEmpty()) 0L else (it.padEnd(3, '0').take(3)).toLong() }
                out.add(LyricLine(mm * 60000 + ss * 1000 + fr, body)); synced = true
            }
        }
        if (synced) out.sortBy { it.timeMs ?: 0L }
        return ParsedLyrics(out, synced, if (synced) "LRC (editor de Teti)" else "Texto (editor de Teti)")
    }

    fun lrcText(lines: List<String>, times: List<Long?>): String {
        val sb = StringBuilder()
        for (i in lines.indices) {
            val t = times.getOrNull(i)
            if (t == null) sb.append(lines[i]).append('\n')
            else { val c = t / 10; sb.append(String.format("[%02d:%02d.%02d]", c / 6000, (c / 100) % 60, c % 100)).append(lines[i]).append('\n') }
        }
        return sb.toString()
    }

    private fun findParent(dir: DocumentFile, name: String, depth: Int, budget: IntArray): DocumentFile? {
        if (depth > 7 || budget[0] <= 0) return null
        val kids = try { dir.listFiles() } catch (t: Throwable) { return null }
        budget[0] -= kids.size
        if (kids.any { it.isFile && it.name == name }) return dir
        for (k in kids) if (k.isDirectory) { val r = findParent(k, name, depth + 1, budget); if (r != null) return r }
        return null
    }

    /** Escribe junto a la cancion usando la carpeta que el usuario eligio. Devuelve el nombre escrito o null. */
    fun writeBeside(ctx: Context, tree: Uri?, songFileName: String, outName: String, mime: String, bytes: ByteArray): String? {
        if (tree == null || songFileName.isBlank()) return null
        return try {
            val root = DocumentFile.fromTreeUri(ctx, tree) ?: return null
            val parent = findParent(root, songFileName, 0, intArrayOf(40000)) ?: return null
            val old = parent.findFile(outName)
            val target = old ?: parent.createFile(mime, outName) ?: return null
            ctx.contentResolver.openOutputStream(target.uri, "wt")?.use { it.write(bytes) } ?: return null
            target.name ?: outName
        } catch (t: Throwable) { null }
    }
    fun baseName(fileName: String) = fileName.substringBeforeLast('.', fileName)
}

fun tetiNorm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

private fun fmtMs(ms: Long): String { val c = ms / 10; return String.format("%02d:%02d.%02d", c / 6000, (c / 100) % 60, c % 100) }

// ------------------------------------------------------------ buscador por texto
@Composable
fun TetiSearch(tracks: List<AudioTrackItem>, onPick: (Int) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val acc = skinAccent()
    val res = remember(q, tracks) {
        val ws = tetiNorm(q).split(" ").filter { it.isNotBlank() }
        if (ws.isEmpty()) emptyList() else tracks.withIndex().filter { (_, t) ->
            val h = tetiNorm(t.title + " " + t.artist + " " + t.album + " " + t.fileName)
            ws.all { h.contains(it) }
        }.take(120)
    }
    val sctx = LocalContext.current
    var web by remember { mutableStateOf<List<OTrack>>(emptyList()) }
    var webBusy by remember { mutableStateOf(false) }
    LaunchedEffect(q) {
        web = emptyList()
        if (YtHook.enabled && q.trim().length >= 3) {
            webBusy = true
            kotlinx.coroutines.delay(600)
            web = try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { YtHook.search(q.trim(), 0, 0).filter { !it.url.startsWith("yta://") }.take(10) } } catch (t: Throwable) { emptyList() }
            webBusy = false
        }
    }
    val glow by androidx.compose.animation.core.rememberInfiniteTransition(label = "tp").animateFloat(0.45f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1400), androidx.compose.animation.core.RepeatMode.Reverse), label = "g")
    fun copyName(n: String) { try { (sctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("canción", n)); Toast.makeText(sctx, "Nombre copiado", Toast.LENGTH_SHORT).show() } catch (e: Throwable) { } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Buscar canción", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = acc, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Título, artista, álbum o archivo") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Rounded.Close, "Borrar") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { res.firstOrNull()?.let { onPick(it.index) } }))
                Text(if (q.isBlank()) "Escribe y te muestro las canciones de tu biblioteca (${tracks.size})." else "${res.size} resultado(s)",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(res) { _, r ->
                        val t = r.value
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, acc.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).clickable { onPick(r.index) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.MusicNote, null, tint = acc)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.title.ifBlank { t.fileName }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text("Teléfono · " + listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                            }
                        }
                    }
                    if (YtHook.enabled && q.trim().length >= 3) {
                        item { Text(if (webBusy) "Buscando en Teti Play..." else if (web.isEmpty()) "Teti Play: sin resultados" else "Teti Play (" + web.size + ")", style = MaterialTheme.typography.labelMedium, color = Color(0xFF40C4FF), modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) }
                        itemsIndexed(web) { wi, w ->
                            val gb = androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFFFD54F).copy(alpha = glow), Color(0xFF40C4FF).copy(alpha = glow), Color(0xFFFF4081).copy(alpha = glow)))
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(2.dp, gb, RoundedCornerShape(12.dp)).clickable { Online.play(sctx, web, wi, false); Toast.makeText(sctx, "Reproduciendo: " + w.title, Toast.LENGTH_SHORT).show(); onClose() }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.SmartDisplay, null, tint = Color(0xFF40C4FF))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(w.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    Text("Teti Play · " + w.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = Color(0xFF40C4FF))
                                }
                                IconButton(onClick = { copyName(w.artist.takeIf { it.isNotBlank() && it != "Teti Play" }?.let { it + " - " + w.title } ?: w.title) }) { Icon(Icons.Rounded.ContentCopy, "Copiar nombre") }
                            }
                        }
                    }
                }
                if (YtHook.enabled && q.isNotBlank()) {
                    var playOpen by remember { mutableStateOf(false) }
                    if (playOpen) OnlineDialog(onClose = { playOpen = false }, initialQuery = q.trim())
                    FilledTonalButton(onClick = { playOpen = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.SmartDisplay, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Buscar \"" + q.trim() + "\" en Teti Play" + (if (YtHook.personal) " (YouTube)" else ""), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

// ------------------------------------------------------------ editor de letras
@Composable
fun TetiLyricsEditor(track: AudioTrackItem, parsed: ParsedLyrics?, pos: Long, isPlaying: Boolean, onPlay: () -> Unit, onSeek: (Long) -> Unit,
                     treeUri: Uri?, onSaved: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val acc = skinAccent()
    val clip = LocalClipboardManager.current
    var text by remember { mutableStateOf(parsed?.lines?.joinToString("\n") { it.text } ?: "") }
    var mode by remember { mutableIntStateOf(0) }
    val lines = remember(text, mode) { if (mode == 1) text.lines().map { it.trim() }.filter { it.isNotEmpty() } else emptyList() }
    val times = remember { mutableStateListOf<Long?>() }
    var cur by remember { mutableIntStateOf(0) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u: Uri? ->
        if (u != null) try {
            ctx.contentResolver.openOutputStream(u, "wt")?.use { it.write(TetiFiles.lrcText(lines, times).toByteArray()) }
            Toast.makeText(ctx, "Copia guardada", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) { Toast.makeText(ctx, "No pude guardar la copia", Toast.LENGTH_SHORT).show() }
    }
    fun startSync() {
        val l = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        times.clear(); repeat(l.size) { times.add(null) }; cur = 0; mode = 1
    }
    val ls = rememberLazyListState()
    LaunchedEffect(cur) { if (mode == 1 && cur > 2) ls.animateScrollToItem(cur - 2) }
    val marked = times.count { it != null }
    val allMarked = lines.isNotEmpty() && marked == lines.size
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Editor de letras", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = acc)
                        Text(track.title.ifBlank { track.fileName }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("1. Texto") })
                    FilterChip(selected = mode == 1, onClick = { if (text.isNotBlank()) startSync() }, label = { Text("2. Sincronizar") }, enabled = text.isNotBlank())
                }
                if (mode == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { clip.getText()?.text?.let { text = it } }) { Icon(Icons.Rounded.ContentPaste, null); Spacer(Modifier.width(6.dp)); Text("Pegar") }
                        OutlinedButton(onClick = { text = "" }, enabled = text.isNotEmpty()) { Text("Vaciar") }
                    }
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().weight(1f), label = { Text("Una línea de letra por renglón") })
                    Text("Escribe o pega la letra. Luego pasa a «2. Sincronizar» para marcar cuándo empieza cada línea, o guárdala ya sin tiempos.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { startSync() }, enabled = text.isNotBlank()) { Text("Sincronizar") }
                        OutlinedButton(onClick = {
                            val l = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            TetiFiles.lrcFile(ctx, track.uri).writeText(l.joinToString("\n"))
                            val w = TetiFiles.writeBeside(ctx, treeUri, track.fileName, TetiFiles.baseName(track.fileName) + ".txt", "text/plain", l.joinToString("\n").toByteArray())
                            Toast.makeText(ctx, if (w != null) "Guardada en tu teléfono y junto a la canción ($w)" else "Guardada en la app (no pude escribir junto a la canción)", Toast.LENGTH_LONG).show()
                            onSaved()
                        }, enabled = text.isNotBlank()) { Text("Guardar sin tiempos") }
                    }
                } else {
                    Text("Reproduce y toca MARCAR justo cuando empiece la línea resaltada. Marcadas: $marked de ${lines.size}", style = MaterialTheme.typography.labelMedium)
                    LazyColumn(state = ls, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
                        itemsIndexed(lines) { i, l ->
                            val on = i == cur
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) acc.copy(alpha = 0.16f) else Color.Transparent).clickable { cur = i }.padding(vertical = 6.dp, horizontal = 6.dp)) {
                                Text(times.getOrNull(i)?.let { fmtMs(it) } ?: "--:--.--", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), modifier = Modifier.width(62.dp).padding(top = 3.dp))
                                Text(l, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) acc else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                    Text("Ahora: ${fmtMs(pos)}", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onSeek(0L) }) { Icon(Icons.Rounded.SkipPrevious, "Al inicio") }
                        OutlinedButton(onClick = onPlay) { Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (isPlaying) "Pausa" else "Reproducir") }
                        OutlinedButton(onClick = { if (cur > 0) { cur--; times[cur] = null } else if (times.isNotEmpty()) times[0] = null }) { Icon(Icons.Rounded.Undo, "Deshacer") }
                        OutlinedButton(onClick = { val i = (cur - 1).coerceAtLeast(0); times.getOrNull(i)?.let { times[i] = (it - 300).coerceAtLeast(0) } }) { Text("−0.3") }
                        OutlinedButton(onClick = { val i = (cur - 1).coerceAtLeast(0); times.getOrNull(i)?.let { times[i] = it + 300 } }) { Text("+0.3") }
                    }
                    Button(onClick = {
                        val p = try { SleepTimer.player?.currentPosition } catch (t: Throwable) { null } ?: pos
                        if (cur in times.indices) { times[cur] = p; if (cur < lines.size - 1) cur++ }
                    }, modifier = Modifier.fillMaxWidth().height(64.dp), enabled = lines.isNotEmpty()) {
                        Icon(Icons.Rounded.TouchApp, null); Spacer(Modifier.width(8.dp)); Text("MARCAR  (empieza esta línea)", fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val body = TetiFiles.lrcText(lines, times)
                            TetiFiles.lrcFile(ctx, track.uri).writeText(body)
                            val w = TetiFiles.writeBeside(ctx, treeUri, track.fileName, TetiFiles.baseName(track.fileName) + ".lrc", "application/octet-stream", body.toByteArray())
                            Toast.makeText(ctx, if (w != null) "Guardada en tu teléfono y junto a la canción ($w)" else "Guardada en la app (no pude escribir junto a la canción: usa Guardar copia)", Toast.LENGTH_LONG).show()
                            onSaved()
                        }, enabled = allMarked) { Text(if (allMarked) "Guardar .lrc" else "Faltan ${lines.size - marked}") }
                        OutlinedButton(onClick = { saveAs.launch(TetiFiles.baseName(track.fileName) + ".lrc") }, enabled = allMarked) { Text("Guardar copia…") }
                    }
                }
                if (TetiFiles.lrcFile(ctx, track.uri).exists()) TextButton(onClick = { TetiFiles.lrcFile(ctx, track.uri).delete(); onSaved(); onClose() }) { Text("Quitar mi letra de esta pista") }
            }
        }
    }
}

// ------------------------------------------------------------ editor de caratula
private fun decodeSampled(ctx: Context, u: Uri, maxSide: Int): Bitmap? {
    return try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > maxSide) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        val bm = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return null
        val rot = try { ctx.contentResolver.openInputStream(u)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } ?: 1 } catch (t: Throwable) { 1 }
        val deg = when (rot) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        if (deg == 0f) bm else Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, Matrix().apply { postRotate(deg) }, true)
    } catch (t: Throwable) { null }
}

@Composable
fun TetiCoverEditor(track: AudioTrackItem, currentArt: Bitmap?, treeUri: Uri?, onSaved: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val acc = skinAccent()
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var box by remember { mutableIntStateOf(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u: Uri? ->
        if (u != null) { src = decodeSampled(ctx, u, 2048); zoom = 1f; ox = 0f; oy = 0f
            if (src == null) Toast.makeText(ctx, "No pude abrir esa imagen", Toast.LENGTH_SHORT).show() }
    }
    fun clampPan() {
        val b = src ?: return; if (box <= 0) return
        val s0 = box.toFloat() / minOf(b.width, b.height); val tot = s0 * zoom
        val mx = maxOf(0f, (b.width * tot - box) / 2f); val my = maxOf(0f, (b.height * tot - box) / 2f)
        ox = ox.coerceIn(-mx, mx); oy = oy.coerceIn(-my, my)
    }
    fun render(out: Int): Bitmap? {
        val b = src ?: return null; if (box <= 0) return null
        val s0 = box.toFloat() / minOf(b.width, b.height); val tot = s0 * zoom
        val r = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(r); val k = out.toFloat() / box
        val m = Matrix()
        m.postTranslate(-b.width / 2f, -b.height / 2f); m.postScale(tot, tot); m.postTranslate(ox, oy); m.postTranslate(box / 2f, box / 2f); m.postScale(k, k)
        c.drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return r
    }
    fun jpeg(b: Bitmap): ByteArray { val bo = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 92, bo); return bo.toByteArray() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Editor de carátula", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = acc)
                        Text(track.title.ifBlank { track.fileName }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Button(onClick = { pick.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Image, null); Spacer(Modifier.width(8.dp)); Text("Elegir foto") }
                val b = src
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF111418)).border(2.dp, acc, RoundedCornerShape(16.dp))
                    .onSizeChanged { box = it.width }
                    .pointerInput(b) { detectTransformGestures { _, pan, z, _ -> zoom = (zoom * z).coerceIn(1f, 6f); ox += pan.x; oy += pan.y; clampPan() } },
                    contentAlignment = Alignment.Center) {
                    if (b != null && box > 0) {
                        val s0 = box.toFloat() / minOf(b.width, b.height)
                        Image(b.asImageBitmap(), null, Modifier.requiredSize(with(androidx.compose.ui.platform.LocalDensity.current) { b.width.toDp() }, with(androidx.compose.ui.platform.LocalDensity.current) { b.height.toDp() })
                            .graphicsLayer { scaleX = s0 * zoom; scaleY = s0 * zoom; translationX = ox; translationY = oy })
                    } else if (currentArt != null) {
                        Image(currentArt.asImageBitmap(), null, Modifier.fillMaxSize().alpha06())
                        Text("Carátula actual. Elige una foto para cambiarla.", Modifier.padding(16.dp), textAlign = TextAlign.Center, color = Color.White, fontWeight = FontWeight.Bold)
                    } else Text("Sin carátula. Elige una foto.", color = Color.White)
                }
                if (b != null) {
                    Text("Arrastra para mover y pellizca para acercar. Lo que ves dentro del cuadro es lo que se guarda.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    Slider(zoom, { zoom = it; clampPan() }, valueRange = 1f..6f)
                    Button(onClick = {
                        val r = render(900)
                        if (r != null) {
                            TetiFiles.coverFile(ctx, track.uri).outputStream().use { it.write(jpeg(r)) }
                            Toast.makeText(ctx, "Carátula guardada para esta pista", Toast.LENGTH_SHORT).show(); onSaved(); onClose()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Guardar para esta pista") }
                    OutlinedButton(onClick = {
                        val r = render(900)
                        if (r != null) {
                            val bytes = jpeg(r)
                            TetiFiles.coverFile(ctx, track.uri).outputStream().use { it.write(bytes) }
                            val w = TetiFiles.writeBeside(ctx, treeUri, track.fileName, "cover.jpg", "image/jpeg", bytes)
                            Toast.makeText(ctx, if (w != null) "Guardada como $w junto a la canción (y para esta pista)" else "Guardada para esta pista. No pude escribir cover.jpg junto a la canción", Toast.LENGTH_LONG).show()
                            onSaved(); onClose()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Guardar también como cover.jpg junto a la canción") }
                }
                if (TetiFiles.coverFile(ctx, track.uri).exists()) TextButton(onClick = { TetiFiles.coverFile(ctx, track.uri).delete(); onSaved(); onClose() }) { Text("Quitar mi carátula de esta pista") }
                Text("Nota: la imagen no se escribe dentro del archivo de audio, queda en Teti y, si lo eliges, como cover.jpg en la carpeta. cover.jpg lo usa toda la carpeta (álbum).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}

private fun Modifier.alpha06(): Modifier = this.graphicsLayer { alpha = 0.55f }

// ------------------------------------------------------------ avisos legales
val tetiLegalText = listOf(
    "Qué es" to "Teti Sound by Peña Protocol es un reproductor de música para los archivos que ya están en tu teléfono. Tu música no sale de tu teléfono. Solo la sección opcional «Música en línea» usa internet (ver Permisos), y Teti no tiene servidores propios ni envía tus datos a nadie. Tu biblioteca, tus ajustes, tus letras y tus carátulas se quedan en tu teléfono.",
    "Tu música y lo que agregues" to "Tú eres responsable de tener derecho a escuchar, copiar y modificar la música, las letras y las imágenes que uses con la app. Teti no descarga ni reparte contenido. Las letras y carátulas que escribas o elijas son tuyas y quedan guardadas aquí y, si tú lo pides, junto a la canción.",
    "Volumen y oídos" to "Los efectos (graves, 3D, ecualizador, realce) pueden subir mucho el volumen real. Empieza bajito, sobre todo con audífonos, y haz pausas. Un volumen muy alto por mucho tiempo puede dañar el oído.",
    "Permisos" to "Teti pide leer audio, mostrar la notificación del reproductor y ver la conexión Bluetooth para saber por dónde suena. Pide además Internet y solo lo usa en «Música en línea» y «Teti Play»: consulta Audius (audius.co) y Radio Browser (radio-browser.info) para buscar y reproducir, y esos servicios pueden ver tu dirección IP y lo que buscas, como cualquier sitio web. Algunas emisoras de radio transmiten sin cifrar (http), por lo que ese tráfico puede ser visible en tu red. No pide micrófono y no hay cuentas ni anuncios.",
    "Música en línea" to "La música de Audius la publican sus artistas y las emisoras de radio son de sus dueños; Teti solo las reproduce en directo y no controla su contenido, disponibilidad ni licencias. «Teti Play» busca y reproduce contenido de otros servicios en línea con la librería de código abierto NewPipeExtractor (GPL-3.0); esos servicios pueden ver tu dirección IP y lo que buscas, y puede dejar de funcionar si ellos cambian algo. " + DlHook.legal + "Si algo te parece indebido, repórtalo al servicio de origen. No hay Spotify ni SoundCloud en Teti.",
    "Marcas" to "Bluetooth, aptX, Android, Sony y otros nombres que puedan aparecer son marcas de sus dueños. Teti Sound no está afiliada ni respaldada por ellos. Lo que el teléfono o los audífonos hacen con el códec lo decide Android.",
    "Sin garantía" to "Versión de avisos: 29.31. La app se ofrece tal cual, sin garantía de que funcione igual en todos los teléfonos y audífonos. Haz respaldos desde Ajustes. Este texto es informativo y no es asesoría legal.",
)

@Composable
fun TetiLegal(firstTime: Boolean, onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!firstTime) onAccept() },
        title = { Text("Avisos legales") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((t, b) in tetiLegalText) { Text(t, fontWeight = FontWeight.Bold, color = skinAccent()); Text(b, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { Button(onClick = onAccept) { Text(if (firstTime) "Entiendo y acepto" else "Cerrar") } }
    )
}
