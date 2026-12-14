@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.audiophile.ldacplayer

import android.content.Context
import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Variante personal "Teti YT" (NO se distribuye: NewPipeExtractor es GPL-3.0).
 * Los items de YouTube son "ytm://x/<videoId>". La URL real de audio se resuelve justo cuando el reproductor abre el item
 * (ResolvingDataSource, fuera del motor de sonido) y se vuelve a resolver si falla o esta por caducar.
 */
object YtHook {
    const val enabled = true
    private class Dl : Downloader() {
        override fun execute(r: Request): Response {
            val c = URL(r.url()).openConnection() as HttpURLConnection
            c.requestMethod = r.httpMethod(); c.connectTimeout = 20000; c.readTimeout = 25000
            for ((k, vs) in r.headers()) for (v in vs) c.addRequestProperty(k, v)
            r.dataToSend()?.let { c.doOutput = true; c.outputStream.use { o -> o.write(it) } }
            val code = c.responseCode
            val body = (if (code >= 400) c.errorStream else c.inputStream)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            if (code == 429) throw ReCaptchaException("429", r.url())
            val h = HashMap<String, List<String>>()
            for ((k, v) in c.headerFields) if (k != null) h[k] = v
            return Response(code, c.responseMessage, h, body, c.url.toString())
        }
    }
    @Volatile private var inited = false
    @Synchronized private fun init() { if (!inited) { NewPipe.init(Dl(), Localization("es", "VE"), ContentCountry("VE")); inited = true } }

    @Volatile private var appCtx: Context? = null
    private const val PREFS = "pulseldac_ultra_prefs"
    /** 0 = alta, 1 = media, 2 = baja. Clave nueva yt_quality; por defecto alta (como en 29.33). */
    fun quality(ctx: Context): Int = try { appCtx = ctx.applicationContext; ctx.applicationContext.getSharedPreferences(PREFS, 0).getInt("yt_quality", 0).coerceIn(0, 2) } catch (t: Throwable) { 0 }
    fun setQuality(ctx: Context, q: Int) { try { ctx.applicationContext.getSharedPreferences(PREFS, 0).edit().putInt("yt_quality", q.coerceIn(0, 2)).apply() } catch (t: Throwable) { } }
    private fun pick(list: List<org.schabi.newpipe.extractor.stream.AudioStream>, q: Int): org.schabi.newpipe.extractor.stream.AudioStream {
        val s = list.sortedBy { it.averageBitrate }
        return when (q) { 1 -> s.minByOrNull { Math.abs(it.averageBitrate - 128) }!!; 2 -> s.first(); else -> s.last() }
    }

    private class Res(val url: String, val until: Long)
    private val cache = ConcurrentHashMap<String, Res>()
    fun invalidate(id: String) { cache.keys.filter { it.startsWith("$id#") }.forEach { cache.remove(it) } }

    private fun resolve(id: String): String {
        val q = appCtx?.let { quality(it) } ?: 0
        val key = "$id#$q"
        val c = cache[key]
        if (c != null && c.until > System.currentTimeMillis() + 300_000) return c.url
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        val cands = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank() }
        if (cands.isEmpty()) throw IOException("YouTube no entregó audio directo para este video")
        val best = pick(cands, q)
        val u = best.content
        val exp = Regex("[?&]expire=(\\d+)").find(u)?.groupValues?.get(1)?.toLongOrNull()?.times(1000) ?: (System.currentTimeMillis() + 3_600_000)
        cache[key] = Res(u, exp)
        return u
    }
    class DlPick(val url: String, val opus: Boolean, val kbps: Int, val suffix: String)
    /** Para descargar: el mejor Opus disponible; si no hay, el mejor m4a/AAC. Siempre resuelve de nuevo (sin cache). */
    fun resolveForDownload(id: String): DlPick {
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        val cands = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank() }
        if (cands.isEmpty()) throw IOException("YouTube no entregó audio directo para este video")
        fun br(s: org.schabi.newpipe.extractor.stream.AudioStream) = maxOf(s.averageBitrate, s.bitrate)
        val opus = cands.filter { it.format == org.schabi.newpipe.extractor.MediaFormat.WEBMA_OPUS || (it.codec ?: "").contains("opus", true) }.maxByOrNull { br(it) }
        val best = opus ?: cands.filter { it.format == org.schabi.newpipe.extractor.MediaFormat.M4A }.maxByOrNull { br(it) } ?: cands.maxByOrNull { br(it) }!!
        return DlPick(best.content, best === opus, br(best), best.format?.suffix ?: "m4a")
    }
    private fun idOf(uri: Uri): String? = if (uri.scheme == "ytm") uri.lastPathSegment else null

    /** Pide una version grande de la miniatura (las de googleusercontent traen el tamaño en la URL: =w60-h60 -> =w544-h544). */
    private fun bigArt(u: String?): String? = u?.let { Regex("=w\\d+-h\\d+").replace(it, "=w544-h544") }
    private val artById = ConcurrentHashMap<String, String>()
    private val durById = ConcurrentHashMap<String, Int>()

    /** Carátula en el reproductor: baja la miniatura del tema (se guarda en disco por videoId). Con diagnostico en el registro de la app. */
    fun cover(ctx: Context, uri: String): android.graphics.Bitmap? {
        if (!uri.startsWith("ytm://")) return null
        val id = Uri.parse(uri).lastPathSegment ?: run { AppLog.i("YT carátula: sin id en $uri"); return null }
        val app = ctx.applicationContext
        val dir = java.io.File(app.filesDir, "ytcovers").also { it.mkdirs() }
        val f = java.io.File(dir, "$id.jpg")
        if (f.exists()) { val b = android.graphics.BitmapFactory.decodeFile(f.path); if (b != null) return b; f.delete() }
        val urls = ArrayList<String>()
        (artById[id] ?: app.getSharedPreferences(PREFS, 0).getString("yt_art_$id", null))?.let { urls.add(it) }
        urls.add("https://i.ytimg.com/vi/$id/hqdefault.jpg")
        for (u in urls) {
            try {
                val c = URL(u).openConnection() as HttpURLConnection; c.connectTimeout = 10000; c.readTimeout = 15000
                if (c.responseCode !in 200..299) { AppLog.i("YT carátula: HTTP ${c.responseCode} en $u"); continue }
                val bytes = c.inputStream.use { it.readBytes() }
                val bm = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bm == null) { AppLog.i("YT carátula: no se pudo decodificar ($u, ${bytes.size} bytes)"); continue }
                f.writeBytes(bytes); AppLog.i("YT carátula: ok $id"); return bm
            } catch (t: Throwable) { AppLog.i("YT carátula: error " + t.javaClass.simpleName + " " + (t.message ?: "") + " en $u") }
        }
        return null
    }

    /** Guarda titulo/artista/carátula de cada tema de YouTube usado (reproducido o en una lista), para poder rearmar listas tras reiniciar. */
    fun remember(ctx: Context, list: List<OTrack>) {
        try {
            val e = ctx.applicationContext.getSharedPreferences(PREFS, 0).edit()
            for (t in list) {
                if (!t.url.startsWith("ytm://")) continue
                val o = org.json.JSONObject().put("t", t.title).put("a", t.artist).put("art", t.art ?: "").put("d", durById[t.id] ?: 0)
                e.putString("yt_m_" + t.id, o.toString())
                t.art?.let { artById[t.id] = it; e.putString("yt_art_" + t.id, it) }
            }
            e.apply()
        } catch (t: Throwable) { }
    }

    val personal = DlHook.available
    @androidx.compose.runtime.Composable
    fun rememberDownloader(): (List<OTrack>) -> Unit = DlHook.remember()

    private fun inLists(ctx: Context): Set<String> = try {
        val sp = ctx.applicationContext.getSharedPreferences(PREFS, 0)
        if (Playlists.lists.isEmpty()) Playlists.load(sp)
        Playlists.lists.values.flatten().toSet()
    } catch (t: Throwable) { emptySet() }

    /** Quita de la biblioteca de la app un tema de YouTube (url) o todos (null). NO toca los temas que estan en tus listas (esos solo se quitan desde la lista), ni los archivos del telefono ni los descargados. Devuelve cuantos se conservaron por estar en listas. */
    fun forget(ctx: Context, url: String?): Int {
        var kept = 0
        try {
            val protectedUrls = inLists(ctx)
            val sp = ctx.applicationContext.getSharedPreferences(PREFS, 0); val e = sp.edit()
            val all = if (url != null) listOf(Uri.parse(url).lastPathSegment ?: "") else sp.all.keys.filter { it.startsWith("yt_m_") }.map { it.removePrefix("yt_m_") }
            val ids = all.filter { id -> val keep = "ytm://x/$id" in protectedUrls; if (keep) kept++; !keep }
            for (id in ids) { if (id.isBlank()) continue; e.remove("yt_m_$id").remove("yt_art_$id").remove("yt_dur_$id"); java.io.File(java.io.File(ctx.applicationContext.filesDir, "ytcovers"), "$id.jpg").delete() }
            e.apply()
            Extras.trackList(ctx)?.let { tl -> val rm = ids.map { "ytm://x/$it" }.toSet(); tl.removeAll { it.uri.toString() in rm } }
        } catch (t: Throwable) { }
        return kept
    }

    /** Borra ABSOLUTAMENTE TODO lo de YouTube: biblioteca, temas dentro de listas, historial, Para ti, carátulas guardadas. No borra archivos descargados ni tu musica del telefono. */
    fun forgetEverything(ctx: Context) {
        try {
            val app = ctx.applicationContext; val sp = app.getSharedPreferences(PREFS, 0)
            if (Playlists.lists.isEmpty()) Playlists.load(sp)
            for ((n, l) in Playlists.lists.toMap()) for (u in l.toList()) if (u.startsWith("ytm://")) Playlists.removeTrack(sp, n, u)
            val e = sp.edit()
            for (k in sp.all.keys.toList()) if (k.startsWith("yt_m_") || k.startsWith("yt_art_") || k.startsWith("yt_dur_") || k == "yt_hist" || k == "yt_para_clear") e.remove(k)
            e.apply()
            java.io.File(app.filesDir, "ytcovers").deleteRecursively()
            Extras.trackList(ctx)?.let { tl -> tl.removeAll { it.uri.scheme == "ytm" } }
        } catch (t: Throwable) { }
    }

    /** Vuelve a poner en la lista de la app los temas de YouTube guardados (para que las listas puedan mostrarlos). */
    fun restoreTracks(ctx: Context) {
        val tl = Extras.trackList(ctx) ?: return
        val have = tl.map { it.uri.toString() }.toHashSet()
        val sp = ctx.applicationContext.getSharedPreferences(PREFS, 0)
        val add = ArrayList<AudioTrackItem>()
        for ((k, v) in sp.all) {
            if (!k.startsWith("yt_m_") || v !is String) continue
            val id = k.removePrefix("yt_m_"); val url = "ytm://x/$id"
            if (url in have) continue
            try {
                val o = org.json.JSONObject(v); o.optString("art").takeIf { it.isNotBlank() }?.let { artById[id] = it }
                add.add(AudioTrackItem(Uri.parse(url), o.optString("t", "Teti Play"), o.optString("a", "Teti Play"), "Teti Play", o.optString("t", id), null))
            } catch (t: Throwable) { }
        }
        if (add.isNotEmpty()) tl.addAll(add)
        loadLibCovers(ctx)
    }

    private var coverJob: Thread? = null
    private fun small(b: android.graphics.Bitmap): android.graphics.Bitmap { val m = maxOf(b.width, b.height); return if (m <= 320) b else android.graphics.Bitmap.createScaledBitmap(b, b.width * 320 / m, b.height * 320 / m, true) }

    /** Pone carátula (cache en disco, o descarga) a TODOS los temas de YouTube de la biblioteca que no la tengan. Una por una, en segundo plano. */
    fun loadLibCovers(ctx: Context) {
        if (coverJob?.isAlive == true) return
        val app = ctx.applicationContext
        val tl = Extras.trackList(ctx) ?: return
        val todo = tl.filter { it.uri.scheme == "ytm" && it.artwork == null }.map { it.uri.toString() }.take(400)
        if (todo.isEmpty()) return
        coverJob = Thread {
            for (u in todo) {
                val bm = try { cover(app, u)?.let { small(it) } } catch (t: Throwable) { null } ?: continue
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    try { val i = tl.indexOfFirst { it.uri.toString() == u }; if (i >= 0 && tl[i].artwork == null) tl[i] = tl[i].copy(artwork = bm) } catch (e: Throwable) { }
                }
            }
        }.also { it.start() }
    }

    /** Descarga la carátula de las primeras pistas y se la pone a la pista de la biblioteca (para cualquier pantalla que use track.artwork). */
    fun prefetchCovers(ctx: Context, list: List<OTrack>, idx: Int) {
        val app = ctx.applicationContext
        Thread {
            for (t in list.drop(idx).take(15)) {
                if (!t.url.startsWith("ytm://")) continue
                val bm = cover(app, t.url)?.let { small(it) } ?: continue
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    try { val tl = Extras.trackList(ctx); if (tl != null) { val i = tl.indexOfFirst { it.uri.toString() == t.url }; if (i >= 0) tl[i] = tl[i].copy(artwork = bm) } } catch (e: Throwable) { }
                }
            }
        }.start()
    }

    private fun cleanTitle(t: String): String = t.replace(Regex("(?i)[\\(\\[][^\\)\\]]*(official|video|audio|lyric|visuali[sz]er|hd|4k|remaster)[^\\)\\]]*[\\)\\]]"), "").replace(Regex("\\s+"), " ").trim()
    private fun cleanArtist(a: String): String = a.replace(Regex("(?i)\\s*-\\s*topic$"), "").replace(Regex("(?i)vevo$"), "").trim()

    /** Letra desde LRCLIB (lrclib.net, API publica sin cuenta). Si hay sincronizada la guarda como .lrc (la lee el codigo de siempre); si no, la plana. */
    fun lyrics(ctx: Context, uri: android.net.Uri, title: String?, artist: String?): String? {
        if (uri.scheme != "ytm" || title.isNullOrBlank()) return null
        return try {
            val id = uri.lastPathSegment ?: ""
            val dur = ctx.applicationContext.getSharedPreferences(PREFS, 0).getInt("yt_dur_$id", 0)
            val tt = cleanTitle(title); val aa = cleanArtist(artist ?: "")
            fun q(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
            val c = URL("https://lrclib.net/api/search?track_name=${q(tt)}&artist_name=${q(aa)}").openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000; c.setRequestProperty("User-Agent", "TetiYT/29.35")
            if (c.responseCode !in 200..299) { AppLog.i("YT letra: HTTP ${c.responseCode}"); return null }
            val arr = org.json.JSONArray(c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
            var best: org.json.JSONObject? = null; var bestScore = Double.MAX_VALUE
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val has = o.optString("syncedLyrics").isNotBlank() || o.optString("plainLyrics").isNotBlank()
                if (!has || o.optBoolean("instrumental", false)) continue
                var sc = if (o.optString("syncedLyrics").isNotBlank()) 0.0 else 1000.0
                if (dur > 0) sc += Math.abs(o.optDouble("duration", 0.0) - dur)
                if (sc < bestScore) { bestScore = sc; best = o }
            }
            val o = best ?: run { AppLog.i("YT letra: sin resultados para '$tt' / '$aa'"); return null }
            val text = o.optString("syncedLyrics").ifBlank { o.optString("plainLyrics") }
            TetiFiles.lrcFile(ctx.applicationContext, uri).writeText(text)
            AppLog.i("YT letra: ok (" + (if (o.optString("syncedLyrics").isNotBlank()) "sincronizada" else "plana") + ")")
            text
        } catch (t: Throwable) { AppLog.i("YT letra: error " + t.javaClass.simpleName + " " + (t.message ?: "")); null }
    }

    /** Autocompletar de la busqueda de YouTube (sugerencias del propio buscador). */
    fun suggest(q: String): List<String> = try {
        if (q.trim().length < 2) emptyList() else { init(); ServiceList.YouTube.suggestionExtractor.suggestionList(q.trim()).take(10) }
    } catch (t: Throwable) { emptyList() }

    /** type: 0 canciones, 1 videos, 2 artistas. sort (solo videos, sobre lo ya cargado): 0 relevancia, 1 mas vistos, 2 mas recientes, 3 este año. */
    fun search(q: String, type: Int = 0, sort: Int = 0): List<OTrack> {
        if (q.isBlank()) return emptyList()
        init()
        val yt = ServiceList.YouTube
        val filter = when (type) { 1 -> YoutubeSearchQueryHandlerFactory.VIDEOS; 2 -> "music_artists"; else -> YoutubeSearchQueryHandlerFactory.MUSIC_SONGS }
        val h = yt.searchQHFactory.fromQuery(q, listOf(filter), "")
        val out = ArrayList<OTrack>(); val seen = HashSet<String>()
        val raw = SearchInfo.getInfo(yt, h).relatedItems
        if (type == 2) {
            for (it in raw) { val n = it.name ?: continue; if (seen.add(n)) out.add(OTrack("a_$n", n, "Artista", bigArt(it.thumbnails.lastOrNull()?.url), "yta://$n", "Toca para ver sus canciones")) }
            return out
        }
        var items = raw.filterIsInstance<StreamInfoItem>()
        if (type == 1) {
            val now = System.currentTimeMillis()
            items = when (sort) {
                1 -> items.sortedByDescending { it.viewCount }
                2 -> items.sortedByDescending { it.uploadDate?.instant?.toEpochMilli() ?: 0L }
                3 -> items.filter { (it.uploadDate?.instant?.toEpochMilli() ?: 0L) >= now - 365L * 86_400_000L }
                else -> items
            }
        }
        for (it in items) {
            val id = Regex("[?&]v=([\\w-]{11})").find(it.url)?.groupValues?.get(1) ?: continue
            if (!seen.add(id)) continue
            val d = it.duration.toInt(); durById[id] = d
            val extra = if (type == 1) (if (it.viewCount > 0) " · " + fmtViews(it.viewCount) + " vistas" else "") + (it.textualUploadDate?.let { u -> " · $u" } ?: "") else ""
            out.add(OTrack(id, it.name, it.uploaderName ?: "Teti Play", bigArt(it.thumbnails.lastOrNull()?.url), "ytm://x/$id",
                "Teti Play" + (if (d > 0) " · " + (d / 60) + ":" + (d % 60).toString().padStart(2, '0') else "") + extra))
        }
        val c = appCtx
        for (t in out) t.art?.let { artById[t.id] = it }
        if (c != null) try { val e = c.getSharedPreferences(PREFS, 0).edit(); for (t in out) { t.art?.let { e.putString("yt_art_" + t.id, it) }; durById[t.id]?.let { e.putInt("yt_dur_" + t.id, it) } }; e.apply() } catch (t: Throwable) { }
        return out
    }
    private fun fmtViews(n: Long): String = when { n >= 1_000_000_000 -> String.format("%.1f mil M", n / 1e9); n >= 1_000_000 -> String.format("%.1f M", n / 1e6); n >= 1_000 -> (n / 1000).toString() + " mil"; else -> n.toString() }

    fun mediaSourceFactory(ctx: Context): MediaSource.Factory {
        appCtx = ctx.applicationContext
        val up = DefaultDataSource.Factory(ctx)
        val res = ResolvingDataSource.Factory(up, ResolvingDataSource.Resolver { spec: DataSpec ->
            val id = idOf(spec.uri)
            if (id == null) spec else try { spec.withUri(Uri.parse(resolve(id))) } catch (t: Throwable) { throw IOException("YouTube: " + (t.message ?: t.javaClass.simpleName), t) }
        })
        return DefaultMediaSourceFactory(res)
    }

    /** Si un item de YouTube falla (URL vencida, etc.) se re-resuelve y se reintenta hasta 2 veces por pista. */
    fun attach(p: ExoPlayer) {
        var tries = 0
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) { tries = 0 }
            override fun onPlayerError(error: PlaybackException) {
                val u = p.currentMediaItem?.localConfiguration?.uri ?: return
                val id = idOf(u) ?: return
                if (tries++ < 2) { invalidate(id); try { p.prepare() } catch (t: Throwable) { } }
            }
        })
    }
}
