package com.audiophile.ldacplayer

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import org.json.JSONArray
import org.json.JSONObject

object Extras {
    val EXT = setOf(".flac", ".wav", ".mp3", ".m4a", ".aac", ".ogg", ".opus")
    val NOPLAY = setOf(".wma", ".aiff", ".aif", ".ape", ".wv", ".dsf", ".dff", ".mka")
    val counts = HashMap<String, Int>()
    @Volatile var scanning = false
    val msg = mutableStateOf("")

    fun folders(p: SharedPreferences): List<String> = sS(p, "extra_folders", "").split("\n").filter { it.isNotBlank() }
    fun setFolders(p: SharedPreferences, l: List<String>) { p.edit().putString("extra_folders", l.distinct().joinToString("\n")).apply() }
    fun hasAny(p: SharedPreferences) = folders(p).isNotEmpty() || sB(p, "scan_all", false)

    /** Escaneo rapido: una consulta por carpeta (el original consulta archivo por archivo). */
    fun scan(ctx: Context, tree: Uri): List<AudioTrackItem> {
        val out = ArrayList<AudioTrackItem>()
        val stack = ArrayDeque<String>()
        try { stack.add(DocumentsContract.getTreeDocumentId(tree)) } catch (t: Throwable) { return out }
        val proj = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            try {
                val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
                ctx.contentResolver.query(kids, proj, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val did = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2) ?: ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { stack.add(did); continue }
                        val low = name.lowercase()
                        if (NOPLAY.none { low.endsWith(it) } && (EXT.any { low.endsWith(it) } || (mime.startsWith("audio/") && !low.endsWith(".m3u")))) {
                            out.add(AudioTrackItem(DocumentsContract.buildDocumentUriUsingTree(tree, did), name.substringBeforeLast('.'), "Artista desconocido", "Álbum local", name, null))
                        }
                    }
                }
            } catch (t: Throwable) { }
        }
        out.sortBy { it.fileName.lowercase() }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    fun trackList(ctx0: Context): SnapshotStateList<AudioTrackItem>? = try {
        var ctx = ctx0
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
        val f = ctx.javaClass.getDeclaredField("tracksState"); f.isAccessible = true
        f.get(ctx) as SnapshotStateList<AudioTrackItem>
    } catch (t: Throwable) { null }

    fun present(list: List<AudioTrackItem>, tree: String) = list.any { it.uri.toString().startsWith("$tree/document") }

    /** Agrega a la biblioteca las pistas de las carpetas extra (la principal la carga la app original). */
    fun appendExtras(ctx: Context, prefs: SharedPreferences, force: Boolean) {
        val list = trackList(ctx) ?: return
        if (scanning) return
        val todo = folders(prefs).filter { force || (!present(list, it) && counts[it] != 0) }
        if (todo.isEmpty() || list.isEmpty()) return
        scanning = true
        msg.value = "Buscando en carpetas extra..."
        val main = Handler(Looper.getMainLooper())
        Thread {
            try {
                val have = HashSet<String>(); main.post { }
                val added = ArrayList<AudioTrackItem>()
                for (f in todo) {
                    val found = scan(ctx, Uri.parse(f))
                    counts[f] = found.size
                    added.addAll(found)
                }
                main.post {
                    try {
                        val cur = list.map { it.uri.toString() }.toHashSet()
                        val fresh = added.filter { it.uri.toString() !in cur }
                        list.addAll(fresh)
                        msg.value = "Carpetas extra: " + fresh.size + " pistas nuevas"
                    } catch (t: Throwable) { msg.value = "No se pudo agregar la carpeta extra" }
                }
                // etiquetas (titulo/artista/album) poco a poco
                var n = 0
                for (it0 in added) {
                    val r = android.media.MediaMetadataRetriever()
                    try {
                        r.setDataSource(ctx, it0.uri)
                        val t = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)
                        val a = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        val al = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        if (!t.isNullOrBlank() || !a.isNullOrBlank() || !al.isNullOrBlank()) {
                            val upd = it0.copy(it0.uri, t?.takeIf { x -> x.isNotBlank() } ?: it0.title, a?.takeIf { x -> x.isNotBlank() } ?: it0.artist, al?.takeIf { x -> x.isNotBlank() } ?: it0.album, it0.fileName, null)
                            main.post { try { val i = list.indexOfFirst { x -> x.uri == it0.uri }; if (i >= 0) list[i] = upd } catch (t: Throwable) { } }
                        }
                    } catch (t: Throwable) { } finally { try { r.release() } catch (t: Throwable) { } }
                    n++
                    if (n % 20 == 0) Thread.sleep(30)
                }
            } catch (t: Throwable) { msg.value = "Error al escanear" } finally { scanning = false }
        }.start()
    }

    /** Escanea TODA la musica indexada por Android (MediaStore) y la suma a la biblioteca sin duplicar lo de las carpetas. */
    fun scanAll(ctx: Context, prefs: SharedPreferences, quiet: Boolean = false) {
        val list = trackList(ctx)
        if (list == null) { msg.value = "No se pudo acceder a la biblioteca"; return }
        if (scanning) return
        scanning = true
        if (!quiet) msg.value = "Buscando música en todo el teléfono..."
        val main = Handler(Looper.getMainLooper())
        val snapshot = list.toList()
        prefs.edit().putBoolean("scan_all", true).apply()
        Thread {
            try {
                val have = HashSet<String>(); val havePath = HashSet<String>(); val haveName = HashSet<String>()
                for (t in snapshot) {
                    have.add(t.uri.toString())
                    val seg = try { t.uri.lastPathSegment } catch (e: Throwable) { null }
                    if (seg != null && seg.contains(':')) havePath.add(seg.substringAfter(':').lowercase())
                    if (t.uri.authority != "media") haveName.add(t.fileName.lowercase())
                }
                val found = ArrayList<AudioTrackItem>()
                val base = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val sdk29 = android.os.Build.VERSION.SDK_INT >= 29
                val proj = if (sdk29) arrayOf("_id", "title", "artist", "album", "_display_name", "relative_path") else arrayOf("_id", "title", "artist", "album", "_display_name")
                ctx.contentResolver.query(base, proj, "is_music != 0 AND duration >= 20000", null, "_display_name COLLATE NOCASE")?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val name = c.getString(4) ?: continue
                        val low = name.lowercase()
                        if (NOPLAY.any { low.endsWith(it) }) continue
                        val uri = android.content.ContentUris.withAppendedId(base, id)
                        if (uri.toString() in have) continue
                        if (sdk29) { val rel = c.getString(5); if (rel != null && (rel + low) in havePath) continue }
                        else if (low in haveName) continue
                        val title = c.getString(1)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: name.substringBeforeLast('.')
                        val artist = c.getString(2)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Artista desconocido"
                        val album = c.getString(3)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Álbum local"
                        found.add(AudioTrackItem(uri, title, artist, album, name, null))
                    }
                }
                main.post {
                    try {
                        val cur = list.map { it.uri.toString() }.toHashSet()
                        val fresh = found.filter { it.uri.toString() !in cur }
                        list.addAll(fresh)
                        msg.value = "Escaneo del teléfono: " + fresh.size + " pistas nuevas"
                        if (!quiet) android.widget.Toast.makeText(ctx, "Escaneo del teléfono: " + fresh.size + " pistas nuevas", android.widget.Toast.LENGTH_LONG).show()
                    } catch (t: Throwable) { msg.value = "No se pudo agregar lo encontrado" }
                }
            } catch (t: Throwable) { msg.value = "Error al escanear el teléfono" } finally { scanning = false }
        }.start()
    }

    fun backupJson(p: SharedPreferences, only: Set<String>? = null): String {
        val o = JSONObject(); val m = JSONObject()
        for ((k, v) in p.all) {
            if (k == "last_folder_uri" || k == "music_folder_backup" || k == "extra_folders") continue
            if (only != null && k !in only) continue
            val e = JSONObject()
            when (v) {
                is Boolean -> { e.put("t", "b"); e.put("v", v) }
                is Float -> { e.put("t", "f"); e.put("v", v.toDouble()) }
                is Int -> { e.put("t", "i"); e.put("v", v) }
                is Long -> { e.put("t", "l"); e.put("v", v) }
                is String -> { e.put("t", "s"); e.put("v", v) }
                is Set<*> -> { e.put("t", "ss"); e.put("v", JSONArray(v.map { it.toString() })) }
                else -> continue
            }
            m.put(k, e)
        }
        o.put("teti_backup", 1); o.put("app", "29.32"); o.put("prefs", m)
        return o.toString(1)
    }

    /** Devuelve cuantos ajustes se restauraron, o -1 si el archivo no es un respaldo. */
    fun restore(p: SharedPreferences, text: String): Int {
        val o = try { JSONObject(text) } catch (t: Throwable) { return -1 }
        if (o.optInt("teti_backup", 0) != 1) return -1
        val m = o.optJSONObject("prefs") ?: return -1
        val ed = p.edit(); var n = 0
        for (k in m.keys()) {
            if (k == "last_folder_uri" || k == "music_folder_backup" || k == "extra_folders") continue
            val e = m.optJSONObject(k) ?: continue
            try {
                when (e.getString("t")) {
                    "b" -> ed.putBoolean(k, e.getBoolean("v"))
                    "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                    "i" -> ed.putInt(k, e.getInt("v"))
                    "l" -> ed.putLong(k, e.getLong("v"))
                    "s" -> ed.putString(k, e.getString("v"))
                    "ss" -> { val a = e.getJSONArray("v"); ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    else -> continue
                }
                n++
            } catch (t: Throwable) { }
        }
        ed.apply()
        return n
    }
}

@Composable
fun ExtrasSettings(prefs: SharedPreferences) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var hires by remember { mutableStateOf(sB(prefs, "hires_float", true)) }
    var rgMode by remember { mutableStateOf(sI(prefs, "rg_mode", 0).coerceIn(0, 2)) }
    var folders by remember { mutableStateOf(Extras.folders(prefs)) }
    var note by remember { mutableStateOf("") }
    var cf by remember { mutableStateOf(sI(prefs, "crossfade_s", 0).toFloat()) }
    var resumeQ by remember { mutableStateOf(sB(prefs, "resume_queue", true)) }
    var info by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            val te = DspMeter.trackEnc
            info = DspMeter.state + (if (te != 0) "\nSalida a Android (AudioTrack): " + encName(te) + " " + (DspMeter.trackRate / 1000.0) + " kHz" else "") +
                (if (DspMeter.srcInfo.isNotBlank()) "\nArchivo: " + DspMeter.srcInfo else "") +
                "\nReplayGain de la pista: " + (if (Rg.found) (Rg.trackDb?.let { "pista " + it + " dB" } ?: "") + " " + (Rg.albumDb?.let { "álbum " + it + " dB" } ?: "") else "sin etiquetas")
            delay(600)
        }
    }
    val pickExtra = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? ->
        if (u != null) {
            try { ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (t: Throwable) { }
            folders = (folders + u.toString()).distinct(); Extras.setFolders(prefs, folders)
            Extras.counts.remove(u.toString()); Extras.appendExtras(ctx, prefs, true)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u: Uri? ->
        if (u != null) note = try { ctx.contentResolver.openOutputStream(u)?.use { it.write(Extras.backupJson(prefs).toByteArray()) }; "Respaldo guardado" } catch (t: Throwable) { "No se pudo guardar el respaldo" }
    }
    val exportLists = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u: Uri? ->
        if (u != null) note = try { ctx.contentResolver.openOutputStream(u)?.use { it.write(Extras.backupJson(prefs, setOf("playlists", "play_counts", "first_seen", "favorites", "favs", "fav_uris")).toByteArray()) }; "Listas y estadísticas guardadas" } catch (t: Throwable) { "No se pudo guardar" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) {
            val txt = try { ctx.contentResolver.openInputStream(u)?.use { String(it.readBytes()) } } catch (t: Throwable) { null }
            val n = if (txt == null) -1 else Extras.restore(prefs, txt)
            if (n < 0) note = "Ese archivo no es un respaldo de Teti Sound"
            else { note = "Se restauraron $n ajustes. Reiniciando..."; try { (ctx as? Activity)?.recreate() } catch (t: Throwable) { } }
        }
    }
    AudioIoCard(prefs)
    SectionHeader(Icons.Rounded.HighQuality, "Audio de alta resolución")
    OutputSettings(prefs)
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Transición entre pistas", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.weight(1f)); TetiInfo("fundido") }
            Text(if (cf.toInt() == 0) "Fundido apagado (sin pausas si el archivo trae datos gapless)" else "Fundido de " + cf.toInt() + " s: baja el volumen al final de la pista y lo sube al empezar la siguiente. No mezcla las dos pistas a la vez.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.weight(1f)); StepBar({ cf = (cf - 1f).coerceIn(0f, 12f); prefs.edit().putInt("crossfade_s", cf.toInt()).apply() }, { cf = 0f; prefs.edit().putInt("crossfade_s", 0).apply() }, { cf = (cf + 1f).coerceIn(0f, 12f); prefs.edit().putInt("crossfade_s", cf.toInt()).apply() }) }
            Slider(value = cf, onValueChange = { cf = Math.round(it).toFloat(); prefs.edit().putInt("crossfade_s", cf.toInt()).apply() }, valueRange = 0f..12f, steps = 11)
            var fp by remember { mutableStateOf(sB(prefs, "fade_pause", true)) }
            SwitchRowI(Icons.Rounded.VolumeUp, "Fundido al pausar y reanudar", "Baja el volumen en unas décimas de segundo al pausar y lo sube al reanudar, sin cortes bruscos", fp) { fp = it; prefs.edit().putBoolean("fade_pause", it).apply() }
            var ss by remember { mutableStateOf(sB(prefs, "skip_silence", false)) }
            SwitchRowI(Icons.Rounded.GraphicEq, "Saltar silencios", "Salta los tramos de silencio largos dentro de una pista (pasa por el procesador de silencios de Media3)", ss) { ss = it; prefs.edit().putBoolean("skip_silence", it).apply() }
            SwitchRowI(Icons.Rounded.Save, "Reanudar toda la cola", "Al abrir la app vuelve a cargar la cola, la pista y el minuto donde la dejaste (en pausa).", resumeQ) { resumeQ = it; prefs.edit().putBoolean("resume_queue", it).apply() }
        }
    }
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SwitchRowI(Icons.Rounded.HighQuality, "Salida float 32 bit", "Procesa y entrega el audio sin recortarlo a 16 bit (FLAC de 24 bit y 96 kHz). Si lo apagas vuelve al modo 16 bit de antes. Cierra la app por completo y ábrela para que aplique.", hires) { hires = it; prefs.edit().putBoolean("hires_float", it).apply() }
            Text(info, style = MaterialTheme.typography.bodySmall, color = if (info.startsWith("SIN EFECTOS")) Color(0xFFFF8A80) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            Text("La frecuencia final y los 32 bit hacia los audífonos los decide Android y el códec Bluetooth.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
    }
    StyleChipSection("Nivelar volumen (ReplayGain)", listOf("Apagado", "Por pista", "Por álbum"), rgMode) {
        rgMode = it; prefs.edit().putInt("rg_mode", it).apply()
        try { LegacyBridge.proc()?.rgDb = Rg.current(prefs) } catch (t: Throwable) { }
    }
    Row(verticalAlignment = Alignment.CenterVertically) { TetiInfo("replaygain"); Text("ReplayGain: qué es", style = MaterialTheme.typography.labelMedium) }
    Text("Usa las etiquetas REPLAYGAIN de tus archivos. Sin etiquetas no cambia nada. El limitador evita que suba demasiado.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
    var rgPre by remember { mutableStateOf(sF(prefs, "rg_preamp", 0f)) }
    var rgClip by remember { mutableStateOf(sB(prefs, "rg_noclip", true)) }
    if (rgMode > 0) SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Preamp de ReplayGain: " + String.format("%+.1f", rgPre) + " dB", style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.weight(1f)); StepBar({ rgPre = (rgPre - 0.5f).coerceIn(-12f, 12f); prefs.edit().putFloat("rg_preamp", rgPre).apply(); try { LegacyBridge.proc()?.rgDb = Rg.current(prefs) } catch (t: Throwable) { } }, { rgPre = 0f; prefs.edit().putFloat("rg_preamp", 0f).apply(); try { LegacyBridge.proc()?.rgDb = Rg.current(prefs) } catch (t: Throwable) { } }, { rgPre = (rgPre + 0.5f).coerceIn(-12f, 12f); prefs.edit().putFloat("rg_preamp", rgPre).apply(); try { LegacyBridge.proc()?.rgDb = Rg.current(prefs) } catch (t: Throwable) { } }) }
            Slider(value = rgPre, onValueChange = { rgPre = Math.round(it * 2f) / 2f; prefs.edit().putFloat("rg_preamp", rgPre).apply(); try { LegacyBridge.proc()?.rgDb = Rg.current(prefs) } catch (t: Throwable) { } }, valueRange = -12f..12f)
            SwitchRowI(Icons.Rounded.Shield, "Anti-clipping por pico", "Si la etiqueta REPLAYGAIN_*_PEAK existe, no sube el volumen más de lo que cabe sin recortar. Aplica desde la próxima pista.", rgClip) { rgClip = it; prefs.edit().putBoolean("rg_noclip", it).apply(); try { LegacyBridge.proc()?.rgDb = Rg.current(prefs) } catch (t: Throwable) { } }
        }
    }
    SectionHeader(Icons.Rounded.CreateNewFolder, "Carpetas de música extra")
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("La carpeta principal es la de arriba. Aquí puedes sumar más; sus pistas se agregan a la biblioteca.", style = MaterialTheme.typography.bodySmall)
            folders.forEach { f ->
                val u = Uri.parse(f)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(u.lastPathSegment ?: f, style = MaterialTheme.typography.bodyMedium)
                        Text("Permiso: " + (if (FolderTools.hasPermission(ctx, u)) "activo" else "perdido, quítala y agrégala otra vez") + (Extras.counts[f]?.let { "  ·  $it pistas" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    }
                    IconButton(onClick = { folders = folders - f; Extras.setFolders(prefs, folders) }) { Icon(Icons.Rounded.Delete, "Quitar") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = { pickExtra.launch(null) }) { Text("Agregar carpeta") }
                OutlinedButton(onClick = { Extras.counts.clear(); Extras.appendExtras(ctx, prefs, true) }) { Text("Escanear ahora") }
            }
            if (Extras.msg.value.isNotBlank()) Text(Extras.msg.value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
            Text("Quitar una carpeta se nota al recargar la biblioteca.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
    }
    SectionHeader(Icons.Rounded.Save, "Respaldo de ajustes")
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Guarda en un archivo tus ajustes, presets de EQ, perfiles, skin, barra y estadísticas. No incluye las carpetas de música (dependen del permiso del teléfono).", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = { export.launch("teti-sound-respaldo.json") }) { Text("Guardar respaldo") }
                OutlinedButton(onClick = { exportLists.launch("teti-listas-estadisticas.json") }) { Text("Solo listas y estadísticas") }
                OutlinedButton(onClick = { import.launch(arrayOf("*/*")) }) { Text("Restaurar respaldo") }
            }
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}


@Composable
fun OutputSettings(prefs: SharedPreferences) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var devs by remember { mutableStateOf(Out.devices(ctx)) }
    var chosen by remember { mutableStateOf(sS(prefs, "out_pref", "")) }
    var bp by remember { mutableStateOf(sB(prefs, "bitperfect", false)) }
    var path by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            devs = Out.devices(ctx)
            val te = DspMeter.trackEnc
            val rg = try { Rg.current(prefs) } catch (t: Throwable) { 0f }
            path = "1. Archivo: " + (DspMeter.srcInfo.ifBlank { "sin pista" }) + (if (BP.srcBits > 0) " (" + BP.srcBits + " bit de origen)" else "") + "\n" +
                "2. Entrada al motor: " + (if (DspMeter.inRate > 0) (DspMeter.inRate / 1000.0).toString() + " kHz, " + encName(DspMeter.inEnc) else "sin datos") + "\n" +
                "3. Procesos: " + (if (BP.active) "ninguno (bit-perfect)" else (if (DspMeter.processing) "DSP activo" else "DSP sin efectos o apagado") + (if (Math.abs(rg) > 0.05f) ", ReplayGain " + String.format("%+.1f", rg) + " dB" else "")) + "\n" +
                "4. Entrega a Android: " + (if (te != 0) encName(te) + " " + (DspMeter.trackRate / 1000.0) + " kHz" else "sin datos") + "\n" +
                "5. Salida: " + (if (chosen.isBlank()) "automática (decide Android)" else "elegida: " + chosen.substringAfter('|')) + (BP.usb?.let { " · DAC USB visto: " + it.productName } ?: "")
            kotlinx.coroutines.delay(700)
        }
    }
    SectionHeader(Icons.Rounded.Headphones, "Salida de audio")
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Ruta de la señal", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Text(path, style = MaterialTheme.typography.bodySmall)
            Text("La entrega y la salida son lo que Android informa; el DAC puede convertir por su cuenta.", style = MaterialTheme.typography.bodySmall)
        }
    }
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Dispositivo de salida", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) {
                FilterChip(selected = chosen.isBlank(), onClick = { chosen = ""; prefs.edit().putString("out_pref", "").apply(); Out.apply(ctx, prefs) }, label = { Text("Automático") })
                devs.forEach { d ->
                    val key = d.type.toString() + "|" + d.productName
                    FilterChip(selected = chosen == key, onClick = { chosen = key; prefs.edit().putString("out_pref", key).apply(); Out.apply(ctx, prefs) }, label = { Text(Out.label(d)) })
                }
            }
            Text("Si el dispositivo elegido no está conectado, Android usa el automático.", style = MaterialTheme.typography.bodySmall)
        }
    }
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val ok = android.os.Build.VERSION.SDK_INT >= 34
            SwitchRowI(Icons.Rounded.HighQuality, "Bit-perfect USB (DAC)", if (ok) "Solo con un DAC o audífonos USB conectados. Apaga EQ, efectos, ReplayGain, fundido y volumen del reproductor en ese modo y entrega el formato nativo. Con otras salidas suena normal. No cambia velocidad." else "Necesita Android 14 o más.", bp && ok) { bp = it; prefs.edit().putBoolean("bitperfect", it).apply() }
            Text(BP.status + (if (BP.deliver.isNotBlank()) "\n" + BP.deliver else ""), style = MaterialTheme.typography.bodySmall)
            Text("El estado se actualiza al empezar cada pista.", style = MaterialTheme.typography.bodySmall)
        }
    }
    var testTxt by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Prueba de tono del motor", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Text("Pasa un tono por el motor DSP (sin sonar) y mide cuadros, pico y saltos. Mientras corre, la ruta de señal puede mostrar datos de la prueba un momento.", style = MaterialTheme.typography.bodySmall)
            Button(enabled = !testing, onClick = { testing = true; scope.launch { testTxt = withContext(kotlinx.coroutines.Dispatchers.Default) { SelfTest.run() }; testing = false } }) { Text(if (testing) "Midiendo..." else "Correr prueba") }
            if (testTxt.isNotBlank()) Text(testTxt, style = MaterialTheme.typography.bodySmall)
        }
    }
}


@Composable
fun SectionHeaderF(prefs: SharedPreferences?, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String): Boolean {
    var open by remember { mutableStateOf(prefs != null && sB(prefs, "set_open_$title", false)) }
    Box(Modifier.fillMaxWidth().clickable { open = !open; prefs?.edit()?.putBoolean("set_open_$title", open)?.apply() }) {
        SectionHeader(icon, title)
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Plegar" else "Desplegar", modifier = Modifier.align(Alignment.CenterEnd))
    }
    return open
}

/** Texto de ruta para el reproductor: solo lo que Android informa. */
object RouteInfo {
    fun text(ctx: Context, prefs: SharedPreferences?): String {
        val chosen = if (prefs != null) sS(prefs, "out_pref", "") else ""
        val devs = Out.devices(ctx)
        val sel = if (chosen.isBlank()) null else devs.firstOrNull { it.type.toString() + "|" + it.productName == chosen }
        val route = if (BP.active) "USB bit-perfect" else if (sel != null) Out.label(sel) else "salida automática"
        val te = DspMeter.trackEnc
        val fmt = if (te != 0) encName(te) + " · " + (DspMeter.trackRate / 1000.0) + " kHz" else "sin datos"
        return "$route · $fmt"
    }
}

/** Prueba offline del motor DSP con un tono. No mide tu audio real ni el hueco entre pistas. */
object SelfTest {
    private fun run1(p: DspAudioProcessor, amp: Double, f: Double, sec: Int): DoubleArray {
        val sr = 48000
        p.outFloat = true
        p.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(sr, 2, 4)); p.flush()
        val out = ArrayList<Double>()
        val total = sr * sec
        var i = 0
        fun drain() { val ob = p.output; ob.order(java.nio.ByteOrder.nativeOrder()); while (ob.remaining() >= 8) { out.add(ob.getFloat().toDouble()); ob.getFloat() } }
        while (i < total) {
            val m = Math.min(1024, total - i)
            val b = java.nio.ByteBuffer.allocateDirect(m * 8).order(java.nio.ByteOrder.nativeOrder())
            for (k in 0 until m) { val v = (amp * Math.sin(2 * Math.PI * f * (i + k) / sr)).toFloat(); b.putFloat(v); b.putFloat(v) }
            b.flip(); p.queueInput(b); drain(); i += m
        }
        p.queueEndOfStream(); drain()
        return out.toDoubleArray()
    }
    fun run(): String {
        val sb = StringBuilder()
        try {
            val p = DspAudioProcessor(); p.stereoWidth = 1f; p.spatial3DAmount = 0f; p.crystalizerAmount = 0f; p.bassBoostAmount = 0f
            val o = run1(p, 0.5, 1000.0, 3)
            val inFrames = 48000 * 3
            var peak = 0.0; var jump = 0.0; var first = -1
            for (i in o.indices) { val a = Math.abs(o[i]); if (a > peak) peak = a; if (first < 0 && a > 1e-3) first = i; if (i > 0) jump = Math.max(jump, Math.abs(o[i] - o[i - 1])) }
            sb.append("Tono 1 kHz, 3 s, motor plano:\n")
            sb.append("• Cuadros: entran $inFrames, salen ${o.size} (diferencia ${o.size - inFrames})\n")
            sb.append("• Pico: " + String.format("%.2f", 20 * Math.log10(peak)) + " dBFS (entrada -6.02)\n")
            sb.append("• Mayor salto entre muestras: " + String.format("%.4f", jump) + " (ideal ~0.0654)\n")
            sb.append("• Primer sonido en el cuadro $first (" + String.format("%.1f", first / 48.0) + " ms)\n")
            val h = DspAudioProcessor(); h.bassBoostAmount = 1f; h.crystalizerAmount = 1f; h.bandGainsDb = floatArrayOf(12f, 6f, 0f, 0f, 6f)
            val o2 = run1(h, 0.999, 80.0, 2)
            var pk2 = 0.0; var over = 0
            for (x in o2) { val a = Math.abs(x); if (a > pk2) pk2 = a; if (a > 0.9999) over++ }
            sb.append("Señal fuerte (80 Hz casi a tope, graves y cristalizador al máximo, EQ +12 dB):\n")
            sb.append("• Pico a la salida: " + String.format("%.3f", pk2) + " (techo del limitador 0.97), muestras en el tope: $over\n")
            sb.append("Esto prueba el motor con señales sintéticas; no es tu música ni la unión entre pistas.")
        } catch (t: Throwable) { sb.append("La prueba falló: " + t.javaClass.simpleName) }
        return sb.toString()
    }
}


/** Flujo "Escanear toda la musica del telefono": aviso, permiso de musica (ya declarado) y escaneo. Devuelve la accion a llamar desde un boton. */
@Composable
fun rememberScanAll(prefs: SharedPreferences): () -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var ask by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) Extras.scanAll(ctx, prefs) else android.widget.Toast.makeText(ctx, "Sin el permiso de música no puedo escanear el teléfono. Puedes elegir una carpeta.", android.widget.Toast.LENGTH_LONG).show()
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Escanear toda la música del teléfono") },
        text = { Text("Teti va a buscar música en TODO el teléfono usando el índice de Android (sin internet) y sumará las pistas nuevas a tu biblioteca, sin repetir las de tus carpetas. Puede tardar un poco. Si prefieres decidir dónde busca, cancela y elige una carpeta.") },
        confirmButton = { TextButton(onClick = {
            ask = false
            val p = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
            if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, p) == android.content.pm.PackageManager.PERMISSION_GRANTED) Extras.scanAll(ctx, prefs) else perm.launch(p)
        }) { Text("Escanear todo") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancelar") } }
    )
    return { ask = true }
}


/** Boton rapido del reproductor: elegir por donde suena. Usa la misma preferencia (out_pref) y Out.apply de Ajustes. */
@Composable
fun rememberOutputPicker(prefs: SharedPreferences): () -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    if (open) {
        val devs = remember { Out.devices(ctx) }
        var chosen by remember { mutableStateOf(sS(prefs, "out_pref", "")) }
        fun pick(k: String) { chosen = k; prefs.edit().putString("out_pref", k).apply(); Out.apply(ctx, prefs) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Salida de audio") },
            text = {
                Column {
                    Text("Elige por dónde quieres que suene. Si tu audífono no aparece, conéctalo primero.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().clickable { pick("") }, verticalAlignment = Alignment.CenterVertically) { RadioButton(chosen.isBlank(), { pick("") }); Text("Automático (la que use Android)") }
                    for (d in devs) {
                        val key = d.type.toString() + "|" + d.productName
                        Row(Modifier.fillMaxWidth().clickable { pick(key) }, verticalAlignment = Alignment.CenterVertically) { RadioButton(chosen == key, { pick(key) }); Text(Out.label(d)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Listo") } }
        )
    }
    return { open = true }
}
