package com.audiophile.ldacplayer

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Musica en linea: Audius (catalogo abierto, sin cuenta) y radio por internet (Radio Browser). Reproduce por el mismo reproductor y motor de siempre. */
class OTrack(val id: String, val title: String, val artist: String, val art: String?, val url: String, val sub: String, val plays: Int = -1, val favs: Int = -1, val kbps: Int = 0)

object Online {
    private const val APP = "TetiSound"
    private val radioHosts = listOf("de1.api.radio-browser.info", "nl1.api.radio-browser.info", "at1.api.radio-browser.info")
    private fun get(url: String): String {
        var u = url
        for (hop in 0 until 4) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "TetiSound/29.30"); c.setRequestProperty("Accept", "application/json")
            val code = c.responseCode
            if (code in 300..399) { val l = c.getHeaderField("Location") ?: throw RuntimeException("redirect"); u = URL(URL(u), l).toString(); c.disconnect(); continue }
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        }
        throw RuntimeException("redirect")
    }
    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    fun audius(query: String, genre: String?): List<OTrack> {
        val url = if (query.isNotBlank()) "https://api.audius.co/v1/tracks/search?app_name=$APP&limit=60&query=${q(query)}"
        else "https://api.audius.co/v1/tracks/trending?app_name=$APP&limit=60" + (if (genre != null) "&genre=${q(genre)}" else "")
        val arr: JSONArray = JSONObject(get(url)).getJSONArray("data")
        val out = ArrayList<OTrack>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optBoolean("is_streamable", true).not() || o.optBoolean("is_delete", false)) continue
            val id = o.optString("id"); if (id.isBlank()) continue
            // la caratula mas grande que haya: en el reproductor la de 150 se ve borrosa
            val artwork = o.optJSONObject("artwork")
            val art = listOf("480x480", "150x150", "1000x1000").firstNotNullOfOrNull { k -> artwork?.optString(k)?.takeIf { it.isNotBlank() } }
            val dur = o.optInt("duration", 0)
            out.add(OTrack(id, o.optString("title", "Sin título"), o.optJSONObject("user")?.optString("name") ?: "Audius", art,
                "https://api.audius.co/v1/tracks/$id/stream?app_name=$APP", (o.optString("genre").takeIf { it.isNotBlank() } ?: "Audius") + (if (dur > 0) " · " + (dur / 60) + ":" + (dur % 60).toString().padStart(2, '0') else "") + " · ▶ " + o.optInt("play_count", 0) + " · ★ " + o.optInt("favorite_count", 0), o.optInt("play_count", 0), o.optInt("favorite_count", 0)))
        }
        return out
    }

    fun radio(query: String, cc: String?, tag: String?): List<OTrack> {
        val p = StringBuilder("/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=60")
        if (query.isNotBlank()) p.append("&name=").append(q(query))
        if (cc != null) p.append("&countrycode=").append(cc)
        if (tag != null) p.append("&tag=").append(q(tag))
        var last: Throwable? = null
        for (h in radioHosts) {
            try {
                val arr = JSONArray(get("https://$h$p"))
                val out = ArrayList<OTrack>(); val seen = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val u = o.optString("url_resolved").ifBlank { o.optString("url") }
                    if (u.isBlank() || o.optInt("hls", 0) == 1 || !seen.add(u)) continue
                    val name = o.optString("name").trim().ifBlank { "Emisora" }
                    val br = o.optInt("bitrate", 0)
                    out.add(OTrack(o.optString("stationuuid"), name, o.optString("country").ifBlank { "Radio" }, o.optString("favicon").takeIf { it.startsWith("http") },
                        u, listOf(o.optString("codec"), if (br > 0) "$br kbps" else "").filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "En vivo" }, kbps = br))
                }
                return out
            } catch (t: Throwable) { last = t }
        }
        throw last ?: RuntimeException("sin servidor")
    }

    private var controller: MediaController? = null
    fun play(ctx: Context, list: List<OTrack>, idx: Int, live: Boolean) {
        val app = ctx.applicationContext
        val items = list.map { t ->
            val mb = MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setAlbumTitle(if (live) "Radio en línea" else if (t.url.startsWith("ytm://")) "Teti Play" else "Audius")
            t.art?.let { mb.setArtworkUri(Uri.parse(it)) }
            MediaItem.Builder().setMediaId(t.url).setUri(t.url).setMediaMetadata(mb.build()).build()
        }
        // para que el reproductor principal muestre la pista, se suma (sin duplicar) a la lista actual.
        // Con el contexto de la aplicacion la lista no se encuentra (se busca en la pantalla), asi que
        // la pista no entraba y el reproductor se quedaba sin titulo ni caratula.
        var tl: SnapshotStateList<AudioTrackItem>? = null
        try {
            tl = Extras.trackList(ctx)
            if (tl != null) {
                val have = tl.map { it.uri.toString() }.toHashSet()
                tl.addAll(list.filter { it.url !in have }.map { AudioTrackItem(Uri.parse(it.url), it.title, it.artist, if (live) "Radio en línea" else if (it.url.startsWith("ytm://")) "Teti Play" else "Audius", it.title, null) })
            }
        } catch (t: Throwable) { }
        try { list.getOrNull(idx)?.let { YtHook.remember(app, listOf(it)) }; YtHook.prefetchCovers(ctx, list, idx) } catch (t: Throwable) { }
        val go = { c: MediaController -> c.setMediaItems(items, idx.coerceIn(0, items.size - 1), 0L); c.prepare(); c.play(); covers(app, c, tl, list, idx, live) }
        val c0 = controller
        if (c0 != null && c0.isConnected) { go(c0); return }
        val f = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        f.addListener({ try { val c = f.get(); controller = c; go(c) } catch (t: Throwable) { Extras.msg.value = "No se pudo conectar con el reproductor" } }, androidx.core.content.ContextCompat.getMainExecutor(app))
    }

    /** Baja la caratula de la pista que suena (y de las siguientes) y la deja puesta en el reproductor,
     *  en la notificacion y en la pantalla de bloqueo. La pista que ve el sistema lleva la imagen
     *  dentro (artworkData), igual que la caratula sacada de un archivo del telefono. */
    private fun covers(app: Context, c: MediaController, tl: SnapshotStateList<AudioTrackItem>?, list: List<OTrack>, idx: Int, live: Boolean) {
        Thread {
            val main = Handler(Looper.getMainLooper())
            for (i in idx until minOf(list.size, idx + 12)) {
                val t = list[i]
                val url = t.art
                var bytes = if (url != null && url.startsWith("http")) OnlineArt.bytes(app, url) else null
                // radio: si la emisora no trae logo, o el enlace esta caido, se arma uno con su inicial
                if (bytes == null && live) bytes = OnlineArt.placeholder(t.title)
                if (bytes == null) continue
                val bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                main.post {
                    try {
                        if (tl != null) {
                            val k = tl.indexOfFirst { it.uri.toString() == t.url }
                            if (k >= 0 && tl[k].artwork == null) tl[k] = tl[k].copy(artwork = bm)
                        }
                    } catch (e: Throwable) { }
                    try {
                        if (c.isConnected) {
                            val j = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == t.url }
                            val cur = if (j != null) c.getMediaItemAt(j) else null
                            if (j != null && cur != null && cur.mediaMetadata.artworkData == null) {
                                val md = cur.mediaMetadata.buildUpon().setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
                                c.replaceMediaItem(j, cur.buildUpon().setMediaMetadata(md).build())
                            }
                        }
                    } catch (e: Throwable) { }
                }
            }
        }.start()
    }
}

/** Caratula de una pista en linea (Audius): se baja una vez, se guarda en disco y se reutiliza. */
object OnlineArt {
    private val mem = HashMap<String, ByteArray>()
    private fun file(ctx: Context, url: String) = java.io.File(java.io.File(ctx.cacheDir, "oart").also { it.mkdirs() }, Integer.toHexString(url.hashCode()) + "-" + url.length + ".jpg")
    fun bytes(ctx: Context, url: String): ByteArray? {
        synchronized(mem) { mem[url]?.let { return it } }
        val f = file(ctx, url)
        if (f.exists()) {
            val b = try { f.readBytes() } catch (t: Throwable) { null }
            if (b != null && b.isNotEmpty()) { synchronized(mem) { mem[url] = b }; return b }
        }
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 12000
            c.setRequestProperty("User-Agent", "TetiSound/29.51")
            if (c.responseCode !in 200..299) { AppLog.i("Caratula en linea: HTTP " + c.responseCode + " en " + url); return null }
            val raw = c.inputStream.use { it.readBytes() }
            val bm = BitmapFactory.decodeByteArray(raw, 0, raw.size)
            if (bm == null) { AppLog.i("Caratula en linea: no se pudo decodificar " + url); return null }
            val m = Math.max(bm.width, bm.height)
            val small = if (m > 512) Bitmap.createScaledBitmap(bm, bm.width * 512 / m, bm.height * 512 / m, true) else bm
            val o = java.io.ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 88, o)
            val out = o.toByteArray()
            try { f.writeBytes(out) } catch (t: Throwable) { }
            synchronized(mem) { if (mem.size > 40) mem.clear(); mem[url] = out }
            AppLog.i("Caratula en linea: ok " + url)
            out
        } catch (t: Throwable) { AppLog.i("Caratula en linea: " + t.javaClass.simpleName + " " + (t.message ?: "") + " en " + url); null }
    }

    /** Respaldo para una emisora que no trae logo (o lo trae caido): su inicial sobre un color
     *  sacado del nombre, con dos ondas de radio de fondo. Va por el mismo camino que una caratula
     *  de verdad, asi que llega al reproductor, a la notificacion y a la pantalla de bloqueo. */
    fun placeholder(name: String): ByteArray? = try {
        val bm = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bm)
        val pal = intArrayOf(0xFF1E3A5F.toInt(), 0xFF4A2C6D.toInt(), 0xFF14524B.toInt(), 0xFF6B2D2D.toInt(), 0xFF2F4858.toInt(), 0xFF5A4A1E.toInt())
        cv.drawColor(pal[Math.abs(name.hashCode()) % pal.size])
        val ondas = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 12f; color = 0x26FFFFFF }
        cv.drawCircle(256f, 256f, 215f, ondas); cv.drawCircle(256f, 256f, 160f, ondas)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 290f; textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        val ini = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "R"
        cv.drawText(ini, 256f, 256f - (p.descent() + p.ascent()) / 2f, p)
        val o = java.io.ByteArrayOutputStream()
        bm.compress(Bitmap.CompressFormat.JPEG, 88, o)
        o.toByteArray()
    } catch (t: Throwable) { AppLog.i("Caratula de radio: " + t.javaClass.simpleName + " " + (t.message ?: "")); null }
}

private val artCache = HashMap<String, Bitmap?>()

@Composable
private fun OCover(url: String?, fallback: androidx.compose.ui.graphics.vector.ImageVector) {
    val bm by produceState<Bitmap?>(artCache[url], url) {
        if (url != null && !artCache.containsKey(url)) value = withContext(Dispatchers.IO) {
            try { val c = URL(url).openConnection() as HttpURLConnection; c.connectTimeout = 8000; c.readTimeout = 8000
                c.inputStream.use { BitmapFactory.decodeStream(it) } } catch (t: Throwable) { null }
        }.also { artCache[url] = it }
    }
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val b = bm
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(fallback, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Devuelve la accion para abrir "Musica en linea" y dibuja su pantalla. */
@Composable
fun rememberOnline(): () -> Unit {
    var open by remember { mutableStateOf(false) }
    if (open) OnlineDialog(onClose = { open = false })
    return { open = true }
}

private val audiusGenres = listOf("Tendencias" to null, "Latino" to "Latin", "Hip-Hop/Rap" to "Hip-Hop/Rap", "Electrónica" to "Electronic", "Pop" to "Pop", "Reggae" to "Reggae", "Alternativo" to "Alternative")
private val radioFilters = listOf("Venezuela" to Pair("VE", null as String?), "Éxitos" to Pair(null as String?, "pop"), "Reguetón" to Pair(null as String?, "reggaeton"), "Salsa" to Pair(null as String?, "salsa"), "Rock" to Pair(null as String?, "rock"), "Noticias" to Pair("VE", "news"))

@Composable
fun OnlineDialog(onClose: () -> Unit, initialQuery: String = "") {
    val ctx = LocalContext.current
    var mode by remember { mutableIntStateOf(if (YtHook.enabled) 2 else 0) }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var ytType by remember { mutableIntStateOf(0) }
    var ytSort by remember { mutableIntStateOf(0) }
    var sugg by remember { mutableStateOf<List<String>>(emptyList()) }
    var addTo by remember { mutableStateOf<OTrack?>(null) }
    val dlOnline = YtHook.rememberDownloader()
    var newName by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(mode) { if (mode == 2) { try { kotlinx.coroutines.delay(250); searchFocus.requestFocus() } catch (t: Throwable) { } } }
    var query by remember { mutableStateOf(initialQuery) }
    val hsp = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
    var hist by remember { mutableStateOf((hsp.getString("yt_hist", "") ?: "").split("\n").filter { it.isNotBlank() }) }
    var confirmClearHist by remember { mutableStateOf(false) }
    var delListName by remember { mutableStateOf<String?>(null) }
    var paraHide by remember { mutableStateOf((hsp.getString("yt_para_clear", "") ?: "").split("\n").filter { it.isNotBlank() }.toSet()) }
    val paraTi0 = remember { try { (Extras.trackList(ctx) ?: emptyList<AudioTrackItem>()).filter { it.uri.scheme == "ytm" && it.artist.isNotBlank() && (it.artist != "YouTube" && it.artist != "Teti Play") }.groupingBy { it.artist }.eachCount().entries.sortedByDescending { it.value }.take(8).map { it.key } } catch (t: Throwable) { emptyList() } }
    val paraTi = paraTi0.filter { it !in paraHide }
    LaunchedEffect(query, mode) { if (mode == 2) { kotlinx.coroutines.delay(350); sugg = withContext(Dispatchers.IO) { YtHook.suggest(query) } } else sugg = emptyList() }
    var filter by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var items0 by remember { mutableStateOf<List<OTrack>>(emptyList()) }
    var sort by remember { mutableIntStateOf(0) }
    var minKbps by remember { mutableIntStateOf(0) }
    val items = remember(items0, sort, mode, minKbps) { if (mode == 2) items0 else if (mode != 0) items0.filter { minKbps == 0 || it.kbps >= minKbps } else when (sort) { 1 -> items0.sortedByDescending { it.plays }; 2 -> items0.sortedBy { it.plays }; 3 -> items0.sortedByDescending { it.favs }; 4 -> items0.sortedBy { it.favs }; else -> items0 } }
    LaunchedEffect(mode, filter, reload, ytType, ytSort) {
        loading = true; error = null
        try {
            items0 = withContext(Dispatchers.IO) {
                if (mode == 2) { if (query.isNotBlank()) { val nh = (listOf(query.trim()) + hist.filter { !it.equals(query.trim(), true) }).take(30); hist = nh; hsp.edit().putString("yt_hist", nh.joinToString("\n")).apply() }; YtHook.search(query.trim(), ytType, ytSort) }
                else if (mode == 0) Online.audius(query.trim(), audiusGenres[filter.coerceIn(0, audiusGenres.size - 1)].second)
                else { val f = radioFilters[filter.coerceIn(0, radioFilters.size - 1)].second; if (query.isNotBlank()) Online.radio(query.trim(), null, null) else Online.radio("", f.first, f.second) }
            }
        } catch (t: Throwable) { items0 = emptyList(); error = "No se pudo cargar. Revisa tu conexión a internet y reintenta." }
        loading = false
    }
    if (confirmClearHist) AlertDialog(onDismissRequest = { confirmClearHist = false }, title = { Text("¿Borrar el historial de búsqueda?") }, text = { Text("Se borran todas las búsquedas recientes de Teti Play. No toca tus listas ni tu biblioteca.") },
        confirmButton = { TextButton(onClick = { hsp.edit().remove("yt_hist").apply(); hist = emptyList(); confirmClearHist = false }) { Text("Borrar todo") } },
        dismissButton = { TextButton(onClick = { confirmClearHist = false }) { Text("Cancelar") } })
    delListName?.let { n -> AlertDialog(onDismissRequest = { delListName = null }, title = { Text("¿Borrar la lista?") }, text = { Text("\"$n\" se elimina. Las canciones no se borran.") },
        confirmButton = { TextButton(onClick = { Playlists.delete(hsp, n); delListName = null }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { delListName = null }) { Text("Cancelar") } }) }
    addTo?.let { t ->
        val sp = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
        if (Playlists.lists.isEmpty()) { try { Playlists.load(sp) } catch (e: Throwable) { } }
        AlertDialog(onDismissRequest = { addTo = null }, title = { Text("Agregar a una lista") },
            text = { Column {
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Playlists.lists.keys.toList().forEach { n -> Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = { delListName = n }) { Icon(Icons.Rounded.Delete, "Borrar lista") }; TextButton(onClick = { YtHook.remember(ctx, listOf(t)); Playlists.addTrack(sp, n, t.url); android.widget.Toast.makeText(ctx, "Agregada a $n", android.widget.Toast.LENGTH_SHORT).show(); addTo = null }) { Text(n) } } }
                TextButton(onClick = { newName = "" }) { Text("+ Nueva lista") }
            } },
            confirmButton = {}, dismissButton = { TextButton(onClick = { addTo = null }) { Text("Cancelar") } })
    }
    newName?.let { nm ->
        val sp = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
        AlertDialog(onDismissRequest = { newName = null }, title = { Text("Nueva lista") },
            text = { OutlinedTextField(nm, { newName = it }, singleLine = true, placeholder = { Text("Nombre") }) },
            confirmButton = { TextButton(onClick = {
                val n = nm.trim(); val t = addTo
                if (n.isNotEmpty() && t != null) { YtHook.remember(ctx, listOf(t)); Playlists.create(sp, n, listOf(t.url)); android.widget.Toast.makeText(ctx, "Lista creada: $n", android.widget.Toast.LENGTH_SHORT).show() }
                newName = null; addTo = null }) { Text("Crear") } },
            dismissButton = { TextButton(onClick = { newName = null }) { Text("Cancelar") } })
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().navigationBarsPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Música en línea", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onClose) { Text("Cerrar") }
                }
                Text("Gratis y sin cuenta. Usa internet solo en esta sección. Suena por tu mismo reproductor, con tus efectos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(mode == 0, { if (mode != 0) { mode = 0; filter = 0; query = "" } }, { Text("Audius (música)") }, leadingIcon = { Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(18.dp)) })
                    FilterChip(mode == 1, { if (mode != 1) { mode = 1; filter = 0; query = "" } }, { Text("Radio") }, leadingIcon = { Icon(Icons.Rounded.Radio, null, Modifier.size(18.dp)) })
                    if (YtHook.enabled) FilterChip(mode == 2, { if (mode != 2) { mode = 2; filter = 0; query = ""; items0 = emptyList() } }, { Text("Teti Play") }, leadingIcon = { Icon(Icons.Rounded.SmartDisplay, null, Modifier.size(18.dp)) })
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 6.dp).focusRequester(searchFocus), singleLine = true,
                    placeholder = { Text(if (mode == 1) "Buscar emisora" else "Buscar canción o artista") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { IconButton(onClick = { reload++ }) { Icon(Icons.Rounded.Refresh, "Buscar") } },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { reload++ }))
                val names = if (mode == 2) emptyList() else if (mode == 0) audiusGenres.map { it.first } else radioFilters.map { it.first }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEachIndexed { i, n -> FilterChip(filter == i && query.isBlank(), { query = ""; filter = i; reload++ }, { Text(n) }) }
                }
                if (mode == 0) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Sort, "Ordenar", Modifier.size(20.dp))
                    listOf("Por defecto", "Más escuchadas", "Menos escuchadas", "Más estrellas", "Menos estrellas").forEachIndexed { i, n -> FilterChip(sort == i, { sort = i }, { Text(n) }) }
                }
                if (mode == 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, "Calidad", Modifier.size(20.dp))
                    listOf("Toda calidad" to 0, "64+ kbps" to 64, "128+ kbps" to 128, "192+ kbps" to 192).forEach { (n, v) -> FilterChip(minKbps == v, { minKbps = v }, { Text(n) }) }
                }
                if (mode == 2) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("Canciones", "Videos", "Artistas").forEachIndexed { i, n -> FilterChip(ytType == i, { ytType = i; if (i != 1) ytSort = 0 }, { Text(n) }) }
                    }
                    if (ytType == 1) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Sort, "Ordenar", Modifier.size(20.dp))
                            listOf("Relevancia", "Más vistos", "Más recientes", "Este año").forEachIndexed { i, n -> FilterChip(ytSort == i, { ytSort = i }, { Text(n) }) }
                        }
                        Text("Ordena solo los resultados cargados (la búsqueda no ofrece orden por fecha ni vistas). Las fechas son aproximadas.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 4.dp))
                    }
                    if (query.isBlank()) {
                        if (paraTi.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Para ti (según artistas de tu biblioteca Teti Play)", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium); TextButton(onClick = { val nh = paraHide + paraTi; paraHide = nh; hsp.edit().putString("yt_para_clear", nh.joinToString("\n")).apply() }) { Text("Limpiar Para ti") } }
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { paraTi.forEach { a -> AssistChip(onClick = { query = a; ytType = 0; reload++ }, label = { Text(a) }) } }
                        }
                        if (hist.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Búsquedas recientes", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium); TextButton(onClick = { confirmClearHist = true }) { Text("Borrar historial") } }
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { hist.forEach { h -> AssistChip(onClick = { query = h; reload++ }, label = { Text(h) }) } }
                        }
                    }
                    if (sugg.isNotEmpty() && query.isNotBlank()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        sugg.forEach { sg -> AssistChip(onClick = { query = sg; sugg = emptyList(); reload++ }, label = { Text(sg) }) }
                    }
                    var yq by remember { mutableIntStateOf(YtHook.quality(ctx)) }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, "Calidad", Modifier.size(20.dp))
                        listOf("Alta" to 0, "Media" to 1, "Baja (ahorra datos)" to 2).forEach { (n, v) -> FilterChip(yq == v, { yq = v; YtHook.setQuality(ctx, v) }, { Text(n) }) }
                    }
                    Text("Calidad de Teti Play: se aplica al siguiente tema que empiece.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 4.dp))
                }
                if (mode == 2) Text("Teti Play (experimental): puede dejar de funcionar si la fuente cambia algo; se arregla actualizando la app. Escribe qué buscar y toca la lupa. La URL de audio se pide justo al reproducir.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 4.dp))
                if (mode == 0) Text("Calidad: Audius entrega un solo formato por canción (sin variantes que elegir).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 4.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        error != null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { Text(error!!); Button(onClick = { reload++ }) { Text("Reintentar") } }
                        mode == 2 && query.isBlank() -> Text("Escribe qué quieres buscar en Teti Play.", Modifier.align(Alignment.Center))
                        items.isEmpty() -> Text("No encontré resultados.", Modifier.align(Alignment.Center))
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            itemsIndexed(items) { i, t ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                    if (t.url.startsWith("yta://")) { query = t.title; ytType = 0; reload++; return@clickable }
                                    if (mode != 1) Online.play(ctx, items, i, false) else Online.play(ctx, items, i, true)
                                    android.widget.Toast.makeText(ctx, "Reproduciendo: " + t.title, android.widget.Toast.LENGTH_SHORT).show()
                                }.padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OCover(t.art, if (mode != 1) Icons.Rounded.MusicNote else Icons.Rounded.Radio)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                        Text(t.artist + " · " + t.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                    }
                                    if (mode == 2 && !t.url.startsWith("yta://")) {
                                        var menu by remember { mutableStateOf(false) }
                                        val vid = t.url.substringAfterLast("/")
                                        val web = "https://www.youtube.com/watch?v=" + vid
                                        Box {
                                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
                                            DropdownMenu(menu, { menu = false }) {
                                                if (YtHook.personal) DropdownMenuItem(text = { Text(DlHook.dl) }, leadingIcon = { Icon(Icons.Rounded.Download, null) }, onClick = { menu = false; dlOnline(listOf(t)) })
                                                DropdownMenuItem(text = { Text("Guardar en mi biblioteca Teti Play") }, leadingIcon = { Icon(Icons.Rounded.Bookmark, null) }, onClick = { menu = false; YtHook.remember(ctx, listOf(t)); android.widget.Toast.makeText(ctx, "Guardada en tu biblioteca Teti Play", android.widget.Toast.LENGTH_SHORT).show() })
                                                DropdownMenuItem(text = { Text("Agregar a una lista") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) }, onClick = { menu = false; addTo = t })
                                                DropdownMenuItem(text = { Text("Compartir enlace") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false
                                                    try { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, t.title + " - " + web), null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Throwable) { } })
                                                DropdownMenuItem(text = { Text("Copiar enlace") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menu = false
                                                    try { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Teti Play", web)); android.widget.Toast.makeText(ctx, "Enlace copiado", android.widget.Toast.LENGTH_SHORT).show() } catch (e: Throwable) { } })
                                                DropdownMenuItem(text = { Text(if (YtHook.personal) "Abrir en Teti Play" else "Abrir en el navegador") }, leadingIcon = { Icon(Icons.Rounded.OpenInNew, null) }, onClick = { menu = false
                                                    try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(web)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Throwable) { android.widget.Toast.makeText(ctx, "No hay app para abrirlo", android.widget.Toast.LENGTH_SHORT).show() } })
                                            }
                                        }
                                    }
                                    Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
