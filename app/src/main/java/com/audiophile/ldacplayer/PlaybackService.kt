package com.audiophile.ldacplayer

import android.content.Context
import android.os.Handler
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService

/** ReplayGain leido de las etiquetas de la pista (FLAC/Vorbis y ID3 TXXX). */
object Rg {
    @Volatile var trackDb: Float? = null
    @Volatile var albumDb: Float? = null
    @Volatile var found = false
    @Volatile var trackPeak: Float? = null
    @Volatile var albumPeak: Float? = null
    fun pick(mode: Int): Float = when (mode) {
        1 -> trackDb ?: albumDb ?: 0f
        2 -> albumDb ?: trackDb ?: 0f
        else -> 0f
    }
    /** Ganancia final: etiqueta + preamp, y tope por pico (anti-clipping) si esta activado. Sin etiqueta: 0 dB. */
    fun current(prefs: android.content.SharedPreferences): Float {
        val mode = sI(prefs, "rg_mode", 0)
        if (mode == 0) return 0f
        val tagged = (if (mode == 2) albumDb ?: trackDb else trackDb ?: albumDb) != null
        if (!tagged) return 0f
        var g = pick(mode) + sF(prefs, "rg_preamp", 0f).coerceIn(-12f, 12f)
        if (sB(prefs, "rg_noclip", true)) {
            val pk = (if (mode == 2) albumPeak ?: trackPeak else trackPeak ?: albumPeak)
            if (pk != null && pk > 0.0001f) g = Math.min(g, (-20.0 * Math.log10(pk / 0.99)).toFloat())
        }
        return g
    }
    private fun num(v: String?): Float? = try {
        v?.trim()?.lowercase()?.removeSuffix("db")?.trim()?.replace(',', '.')?.toFloat()?.takeIf { it > -40f && it < 30f }
    } catch (t: Throwable) { null }
    fun readFrom(tracks: Tracks) {
        var t: Float? = null; var a: Float? = null; var tp: Float? = null; var ap: Float? = null
        try {
            for (g in tracks.groups) {
                if (g.type != C.TRACK_TYPE_AUDIO) continue
                for (i in 0 until g.length) {
                    val md = g.getTrackFormat(i).metadata ?: continue
                    for (k in 0 until md.length()) {
                        val e = md.get(k)
                        var key: String? = null; var value: String? = null
                        if (e is VorbisComment) { key = e.key; value = e.value }
                        else if (e is TextInformationFrame && e.id == "TXXX") { key = e.description; value = e.values.firstOrNull() }
                        when (key?.uppercase()) {
                            "REPLAYGAIN_TRACK_GAIN" -> t = num(value) ?: t
                            "REPLAYGAIN_ALBUM_GAIN" -> a = num(value) ?: a
                            "REPLAYGAIN_TRACK_PEAK" -> tp = value?.trim()?.replace(',', '.')?.toFloatOrNull() ?: tp
                            "REPLAYGAIN_ALBUM_PEAK" -> ap = value?.trim()?.replace(',', '.')?.toFloatOrNull() ?: ap
                        }
                    }
                }
            }
        } catch (e: Throwable) { }
        trackDb = t; albumDb = a; trackPeak = tp; albumPeak = ap; found = t != null || a != null
    }
}

class PlaybackService : MediaLibraryService() {
    private var v29Listener: Any? = null
    private var mediaSession: MediaLibrarySession? = null
    private var player: ExoPlayer? = null
    private val handler = Handler(android.os.Looper.getMainLooper())
    private var fade: Runnable? = null
    private var tick = 0
    private var fxListenerRef: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null
    @Volatile private var fadeMul = 1f
    @Volatile private var lastBase = 1f

    override fun onCreate() {
        super.onCreate()
        AppLog.install(this)
        AppLog.i("Servicio: creando reproductor")
        val prefs = getSharedPreferences("pulseldac_ultra_prefs", 0)
        val hires = sB(prefs, "hires_float", true)
        val proc = DspAudioProcessor()
        proc.outFloat = hires
        DspBridge.processor = proc
        V29.sync(prefs, proc)
        val v29l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k != null && (k.startsWith("peq_") || k == "cf_amt" || k == "auto_mode" || k == "mono_on" || k == "bal")) V29.sync(prefs, proc) }
        prefs.registerOnSharedPreferenceChangeListener(v29l); v29Listener = v29l
        // buffer de salida mas corto: los cambios de EQ/efectos se oyen antes (el DSP va antes del buffer del AudioTrack)
        val fxBufProvider = androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(90_000).setMaxPcmBufferDurationUs(220_000).setPcmBufferMultiplicationFactor(2).build()
        val factory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
                val inner: AudioSink = if (hires) {
                    DspSink(DefaultAudioSink.Builder(context).setAudioTrackBufferSizeProvider(fxBufProvider).setEnableFloatOutput(true).setEnableAudioTrackPlaybackParams(true).build(), proc)
                } else {
                    DefaultAudioSink.Builder(context).setAudioTrackBufferSizeProvider(fxBufProvider).setAudioProcessors(arrayOf(proc)).build()
                }
                return ModeSink(context, prefs, inner)
            }
        }
        val attrs = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        val pb = ExoPlayer.Builder(this, factory).setAudioAttributes(attrs, true).setHandleAudioBecomingNoisy(true)
        YtHook.mediaSourceFactory(this)?.let { pb.setMediaSourceFactory(it) }
        val p = pb.build()
        YtHook.attach(p)
        // al cambiar EQ/efectos: espera a que termine el cambio y vacia lo ya procesado para oirlo de inmediato
        val fxKeys = listOf("eq_", "eq10_", "eq20_", "dsp_preset", "stereo_width", "spatial_3d", "crystalizer", "bass_boost", "preamp_db", "deep_bass", "harm_amt", "dsp_enabled", "peq_", "eq10_on", "eq20_on", "eq_on", "fx3d_on", "crystal_on", "bass_on", "harm_on", "deep_on", "preamp_on", "night_mode", "limiter_enabled")
        val fxRun = Runnable { try { if (p.isPlaying && sB(prefs, "fx_flush", true)) p.seekTo(p.currentPosition) } catch (t: Throwable) { } }
        val fxListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k != null && fxKeys.any { k.startsWith(it) }) { handler.removeCallbacks(fxRun); handler.postDelayed(fxRun, 160) } }
        prefs.registerOnSharedPreferenceChangeListener(fxListener); fxListenerRef = fxListener
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { AppLog.e("Servicio: error de reproduccion " + error.errorCodeName, error) }
            override fun onTracksChanged(tracks: Tracks) {
                Rg.readFrom(tracks)
                try { proc.rgDb = Rg.current(prefs) } catch (t: Throwable) { }
            }
        })
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { AbLoop.clear(); SleepTimer.onTransition(reason); try { proc.resetAuto() } catch (t: Throwable) { } }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && SleepTimer.tracksLeft.intValue > 0) SleepTimer.cancel()
            }
        })
        p.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
                DspMeter.trackEnc = audioTrackConfig.encoding; DspMeter.trackRate = audioTrackConfig.sampleRate
            }
            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: androidx.media3.common.Format, decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                BP.srcBits = when (format.pcmEncoding) { 21 -> 24; 22 -> 32; 4 -> 32; 2 -> 16; else -> 16 }
                DspMeter.srcInfo = (format.sampleMimeType ?: "?") + " " + (if (format.sampleRate > 0) (format.sampleRate / 1000.0).toString() + " kHz" else "")
            }
        })
        SleepTimer.player = p
        player = p
        Out.player = p
        Out.apply(this, prefs)
        try { (getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).registerAudioDeviceCallback(object : android.media.AudioDeviceCallback() {
            private val seen = HashSet<Int>()
            private var initDone = false
            private var lastBt = 0L
            override fun onAudioDevicesAdded(a: Array<out android.media.AudioDeviceInfo>?) {
                Out.apply(this@PlaybackService, prefs)
                try {
                    val news = (a?.toList() ?: emptyList()).filter { seen.add(it.id) }
                    if (initDone && sB(prefs, "bt_autoplay", false) && news.any { it.type in setOf(7, 8, 26, 27, 30) } && !p.isPlaying && p.mediaItemCount > 0 && System.currentTimeMillis() - lastBt > 15000) {
                        lastBt = System.currentTimeMillis(); p.play(); AppLog.i("Bluetooth conectado: reanudo la cola")
                    }
                    initDone = true
                } catch (t: Throwable) { }
            }
            override fun onAudioDevicesRemoved(a: Array<out android.media.AudioDeviceInfo>?) { Out.apply(this@PlaybackService, prefs) }
        }, handler) } catch (t: Throwable) { }
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { Resume.save(prefs, p); Resume.widget(this@PlaybackService, p) }
            override fun onIsPlayingChanged(isPlaying: Boolean) { Resume.save(prefs, p); Resume.widget(this@PlaybackService, p) }
        })
        try { p.skipSilenceEnabled = sB(prefs, "skip_silence", false) } catch (t: Throwable) { }
        prefs.registerOnSharedPreferenceChangeListener(android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == "skip_silence") try { p.skipSilenceEnabled = sB(prefs, "skip_silence", false) } catch (t: Throwable) { } })
        p.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady && sB(prefs, "fade_pause", true) && !BP.active) {
                    fadeMul = 0f
                    val step = object : Runnable { override fun run() { fadeMul = (fadeMul + 0.12f).coerceAtMost(1f); try { p.volume = lastBase * fadeMul } catch (t: Throwable) { }; if (fadeMul < 1f) handler.postDelayed(this, 35) } }
                    handler.post(step)
                }
            }
        })
        Resume.restore(this, prefs, p)
        fade = object : Runnable {
            override fun run() {
                try {
                    val cf = sI(prefs, "crossfade_s", 0)
                    var vol = 1f
                    if (BP.active) { vol = 1f } else if (cf > 0 && !SleepTimer.active() && p.isPlaying && p.duration > 0 && p.repeatMode != Player.REPEAT_MODE_ONE) {
                        val half = cf * 500L
                        val rem = p.duration - p.currentPosition
                        val pos = p.currentPosition
                        if (p.hasNextMediaItem() || p.repeatMode == Player.REPEAT_MODE_ALL) { if (rem < half) vol = (rem.toFloat() / half).coerceIn(0f, 1f) }
                        if (pos < half && p.duration > half * 4) vol = minOf(vol, (pos.toFloat() / half).coerceIn(0f, 1f))
                    }
                    lastBase = vol
                    val vv = vol * fadeMul
                    if (Math.abs(p.volume - vv) > 0.01f) p.volume = vv
                    if (p.isPlaying) {
                        tick++; if (tick % 20 == 0) Resume.save(prefs, p)
                        if (tick % 10 == 0) SafeVol.enforce(this@PlaybackService, prefs)
                        val la = AbLoop.a; val lb = AbLoop.b
                        if (la >= 0 && lb > la && p.currentPosition >= lb) p.seekTo(la)
                    }
                } catch (t: Throwable) { }
                handler.postDelayed(this, 100)
            }
        }
        handler.post(fade!!)
        val libCb = TetiLibraryCallback(this)
        libCb.currentQueue = { (0 until p.mediaItemCount).map { i -> val m = p.getMediaItemAt(i); MediaItem.Builder().setMediaId("now|" + (m.localConfiguration?.uri?.toString() ?: m.mediaId)).setUri(m.localConfiguration?.uri).setMediaMetadata(m.mediaMetadata).build() } }
        val fpl = object : androidx.media3.common.ForwardingPlayer(p) {
            private fun fadeThen(act: () -> Unit) {
                if (!sB(prefs, "fade_pause", true) || BP.active || !p.isPlaying) { act(); return }
                val step = object : Runnable { override fun run() {
                    fadeMul = (fadeMul - 0.15f).coerceAtLeast(0f); try { p.volume = lastBase * fadeMul } catch (t: Throwable) { }
                    if (fadeMul > 0f) handler.postDelayed(this, 35) else { act(); fadeMul = 1f }
                } }
                handler.post(step)
            }
            override fun pause() { fadeThen { p.pause() } }
            override fun setPlayWhenReady(playWhenReady: Boolean) { if (!playWhenReady) fadeThen { p.playWhenReady = false } else p.playWhenReady = true }
        }
        mediaSession = MediaLibrarySession.Builder(this, fpl, libCb).build()
        AppLog.i("Servicio: listo (salida " + (if (hires) "float + DSP previo" else "16 bit compatible") + ")")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onDestroy() {
        fade?.let { handler.removeCallbacks(it) }
        try { player?.let { Resume.save(getSharedPreferences("pulseldac_ultra_prefs", 0), it) } } catch (t: Throwable) { }
        SleepTimer.cancel()
        SleepTimer.player = null
        DspBridge.processor = null
        Out.player = null
        DspBridge.updateRhythmEnergy(0f, 0f, 0f)
        mediaSession?.let { it.player.release(); it.release() }
        mediaSession = null
        player = null
        super.onDestroy()
    }
}

/** Reanudar cola completa y estado del widget. */
object Resume {
    fun save(prefs: android.content.SharedPreferences, p: ExoPlayer) {
        try {
            if (!sB(prefs, "resume_queue", true)) return
            val n = p.mediaItemCount; if (n == 0) return
            val sb = StringBuilder()
            for (i in 0 until n) {
                val it = p.getMediaItemAt(i)
                val u = it.localConfiguration?.uri?.toString() ?: continue
                val md = it.mediaMetadata
                sb.append(u.replace("\n", " ")).append('\t').append((md.title ?: "").toString().replace("\n", " ").replace("\t", " ")).append('\t').append((md.artist ?: "").toString().replace("\n", " ").replace("\t", " ")).append('\n')
            }
            prefs.edit().putString("rq_items", sb.toString()).putInt("rq_idx", p.currentMediaItemIndex).putLong("rq_pos", p.currentPosition).apply()
        } catch (t: Throwable) { }
    }
    fun embeddedArt(ctx: Context, uri: String): ByteArray? = if (uri.startsWith("http")) null else try {
        val r = android.media.MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, android.net.Uri.parse(uri))
            val raw = r.embeddedPicture
            if (raw == null) null else {
                val bm = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size)
                if (bm == null) null else {
                    val sc = 512f / Math.max(bm.width, bm.height).toFloat()
                    val sm = if (sc < 1f) android.graphics.Bitmap.createScaledBitmap(bm, (bm.width * sc).toInt().coerceAtLeast(1), (bm.height * sc).toInt().coerceAtLeast(1), true) else bm
                    val o = java.io.ByteArrayOutputStream(); sm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, o); o.toByteArray()
                }
            }
        } finally { try { r.release() } catch (t: Throwable) { } }
    } catch (t: Throwable) { null }
    fun restore(ctx: Context, prefs: android.content.SharedPreferences, p: ExoPlayer) {
        try {
            if (!sB(prefs, "resume_queue", true) || p.mediaItemCount > 0) return
            val raw = sS(prefs, "rq_items", ""); if (raw.isBlank()) return
            val idx0 = sI(prefs, "rq_idx", 0)
            val items = raw.split('\n').filter { it.isNotBlank() }.mapIndexed { n, line ->
                val f = line.split('\t')
                val mb = androidx.media3.common.MediaMetadata.Builder().setTitle(f.getOrElse(1) { "" }.ifBlank { null }).setArtist(f.getOrElse(2) { "" }.ifBlank { null })
                if (n == idx0) { val art = embeddedArt(ctx, f[0]); if (art != null) mb.setArtworkData(art, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
                MediaItem.Builder().setUri(f[0]).setMediaMetadata(mb.build()).build()
            }
            if (items.isEmpty()) return
            val idx = idx0.coerceIn(0, items.size - 1)
            p.setMediaItems(items, idx, (try { prefs.getLong("rq_pos", 0L) } catch (t: Throwable) { 0L }))
            p.prepare(); p.playWhenReady = false
            AppLog.i("Cola restaurada: " + items.size + " pistas")
        } catch (t: Throwable) { AppLog.e("Resume.restore", t) }
    }
    fun widget(ctx: Context, p: ExoPlayer) {
        try {
            val md = p.mediaMetadata
            ctx.getSharedPreferences("pulseldac_ultra_prefs", 0).edit().putString("w_title", (md.title ?: "").toString()).putString("w_artist", (md.artist ?: "").toString()).putBoolean("w_playing", p.isPlaying).putString("w_uri", p.currentMediaItem?.localConfiguration?.uri?.toString() ?: "").apply()
            try {
                val data = md.artworkData
                val f = java.io.File(ctx.cacheDir, "w_art.png")
                if (data != null) {
                    val bm = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size)
                    val sm = android.graphics.Bitmap.createScaledBitmap(bm, 200, 200, true)
                    f.outputStream().use { sm.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
                    val c = ArtAccent.fromBitmap(bm)
                    ctx.getSharedPreferences("pulseldac_ultra_prefs", 0).edit().putInt("w_color", if (c != null) c.toArgb() else 0).apply()
                } else { f.delete(); ctx.getSharedPreferences("pulseldac_ultra_prefs", 0).edit().putInt("w_color", 0).apply() }
            } catch (t: Throwable) { }
            TetiWidget.refresh(ctx)
        } catch (t: Throwable) { }
    }
}


/** Seleccion de dispositivo de salida. */
object Out {
    @Volatile var player: ExoPlayer? = null
    fun devices(ctx: Context): List<android.media.AudioDeviceInfo> = try {
        (ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type in setOf(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER) }
    } catch (t: Throwable) { emptyList() }
    fun label(d: android.media.AudioDeviceInfo): String {
        val k = when (d.type) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Parlante"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Cable"
            android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
            else -> "Bluetooth"
        }
        if (d.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return "Parlante del teléfono"
        val n = d.productName?.toString() ?: ""
        return if (n.isBlank()) k else "$k: $n"
    }
    fun apply(ctx: Context, prefs: android.content.SharedPreferences) {
        try {
            val key = sS(prefs, "out_pref", "")
            val ds = devices(ctx)
            // Parlante del teléfono: se busca por tipo (no por nombre) para que nunca quede sin resolver ni caiga al auricular de llamadas
            val dev = if (key.isBlank()) null else if (key.startsWith(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER.toString() + "|")) ds.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } else ds.firstOrNull { it.type.toString() + "|" + it.productName == key }
            player?.setPreferredAudioDevice(dev)
        } catch (t: Throwable) { AppLog.e("Out.apply", t) }
    }
}
