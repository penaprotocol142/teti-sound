package com.audiophile.ldacplayer

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Modo grabacion (solo sabor personal). Graba SOLO la ventana de Teti (PixelCopy: no incluye barra de estado, notificaciones ni otras apps)
 * y mezcla el audio: "sin efectos" = el archivo original recortado al tramo grabado (sin microfono, sin RECORD_AUDIO);
 * "con efectos" = captura de la salida de Teti con AudioPlaybackCapture (pide RECORD_AUDIO y la confirmacion del sistema).
 * No toca el motor de sonido: en modo "con efectos" solo se lee la salida.
 */
const val WM = "Teti Sound by Peña Protocol"

object RecEngine {
    var state by mutableIntStateOf(0)       // 0 libre, 1 grabando, 2 guardando
    var elapsed by mutableIntStateOf(0)
    var lastUri by mutableStateOf<Uri?>(null)
    @Volatile var livePos = 0L
    /** Ventana por encima de la actividad (Teti grande es un Dialog con ventana propia): si esta puesta, se graba esa. */
    @Volatile var altWindow: android.view.Window? = null

    class Pending(val act: Activity, val posMs: Long, val src: Uri?, val fx: Boolean, val maxSec: Int)
    @Volatile var pending: Pending? = null
    @Volatile var projCode = 0
    @Volatile var projData: Intent? = null

    private val main = Handler(Looper.getMainLooper())
    private var act: Activity? = null
    private var thread: HandlerThread? = null
    private var h: Handler? = null
    private var enc: MediaCodec? = null
    private var surf: android.view.Surface? = null
    private var drain: Thread? = null
    private var tmpV: File? = null
    private var tmpA: File? = null
    @Volatile private var running = false
    @Volatile private var lastPtsUs = 0L
    @Volatile private var firstFrameNs = 0L
    private var startPosMs = 0L
    private var src: Uri? = null
    private var fx = false
    private var proj: MediaProjection? = null
    private var rec: AudioRecord? = null
    private var recThread: Thread? = null
    private var sink: AacSink? = null
    @Volatile private var audioStartNs = 0L
    private var ow = 0
    private var oh = 0

    fun toast(ctx: Context, s: String) { main.post { Toast.makeText(ctx, s, Toast.LENGTH_LONG).show() } }

    fun notifOn(ctx: Context): Boolean = try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled() } catch (e: Throwable) { false }

    fun notification(ctx: Context): Notification {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("teti_rec", "Grabación de Teti", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, RecStopReceiver::class.java).setPackage(ctx.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(ctx, "teti_rec").setSmallIcon(ctx.applicationInfo.icon).setContentTitle("Grabando Teti").setContentText("Toca Detener para terminar y guardar el video")
            .setOngoing(true).addAction(Notification.Action.Builder(null, "Detener", stop).build()).build()
    }

    /** Sin efectos: arranca ya. Con efectos: el servicio llama a startFxFromService cuando el sistema da la proyeccion. */
    fun begin(p: Pending) {
        if (state != 0) return
        act = p.act
        if (p.fx) {
            pending = p
            val i = Intent(p.act, RecService::class.java)
            try { if (Build.VERSION.SDK_INT >= 26) p.act.startForegroundService(i) else p.act.startService(i) } catch (e: Throwable) { toast(p.act, "No pude iniciar la grabación: " + e.message) }
        } else {
            if (notifOn(p.act)) try { (p.act.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(77, notification(p.act)) } catch (e: Throwable) { }
            startCore(p)
        }
    }

    fun startFxFromService(svc: Service) {
        val p = pending ?: return
        try {
            val mpm = svc.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(projCode, projData!!)
            mp.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stop() } }, main)
            proj = mp
            startCore(p)
        } catch (e: Throwable) { toast(svc, "No pude iniciar la captura de audio: " + (e.message ?: e.javaClass.simpleName)); cleanup(); svc.stopSelf() }
    }

    private fun startCore(p: Pending) {
        val a = p.act
        act = a; src = p.src; fx = p.fx; startPosMs = p.posMs
        try {
            val w = a.window
            val dv = w.decorView
            val W = dv.width
            val H = dv.height
            if (W < 50 || H < 50) throw IllegalStateException("ventana no visible")
            val s = minOf(1f, 720f / minOf(W, H))
            ow = ((W * s).toInt() / 2) * 2
            oh = ((H * s).toInt() / 2) * 2
            val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ow, oh)
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            f.setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
            f.setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            val e = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            e.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surf = e.createInputSurface()
            e.start()
            enc = e
            val tv = File(a.cacheDir, "rec_v.mp4")
            tv.delete()
            tmpV = tv
            val mux = MediaMuxer(tv.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            lastPtsUs = 0L
            firstFrameNs = 0L
            running = true
            state = 1
            elapsed = 0
            lastUri = null
            drain = Thread { drainVideo(e, mux) }.also { it.start() }
            val th = HandlerThread("teti-rec").also { it.start() }
            thread = th
            val hh = Handler(th.looper)
            h = hh
            var bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val dst = Rect(0, 0, ow, oh)
            val wp = a.getSharedPreferences("pulseldac_ultra_prefs", Context.MODE_PRIVATE)
            val wmOn = wp.getBoolean("rec_wm_on", true)
            val wmSz = wp.getInt("rec_wm_size", 0)
            val wmCol = wp.getInt("rec_wm_color", 0)
            val wmPos = wp.getInt("rec_wm_pos", 0)
            val wmRgb = intArrayOf(0xFFFFFF, 0x000000, 0xFFC107, 0x00E5FF)[wmCol.coerceIn(0, 3)]
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (110 shl 24) or wmRgb
                textSize = oh * floatArrayOf(0.016f, 0.022f, 0.030f)[wmSz.coerceIn(0, 2)]
                textAlign = if (wmPos % 2 == 0) Paint.Align.RIGHT else Paint.Align.LEFT
                setShadowLayer(oh * 0.003f, 0f, 0f, android.graphics.Color.argb(90, if (wmRgb == 0) 255 else 0, if (wmRgb == 0) 255 else 0, if (wmRgb == 0) 255 else 0))
            }
            val wmX = if (wmPos % 2 == 0) ow - oh * 0.02f else oh * 0.02f
            val wmY = if (wmPos < 2) oh - oh * 0.02f else oh * 0.02f + wmPaint.textSize
            val tick = object : Runnable {
                override fun run() {
                    if (!running) return
                    val t0 = System.nanoTime()
                    try {
                        val win = altWindow ?: w
                        val dvw = win.decorView
                        val ww = dvw.width; val wh = dvw.height
                        if (ww < 50 || wh < 50) throw IllegalStateException("ventana no visible")
                        if (bmp.width != ww || bmp.height != wh) bmp = Bitmap.createBitmap(ww, wh, Bitmap.Config.ARGB_8888)
                        PixelCopy.request(win, bmp, { res ->
                            try {
                                if (running && res == PixelCopy.SUCCESS) {
                                    val sf = surf
                                    if (sf != null) {
                                        val c = sf.lockHardwareCanvas()
                                        c.drawBitmap(bmp, null, dst, paint)
                                        if (wmOn) c.drawText(WM, wmX, wmY, wmPaint)
                                        sf.unlockCanvasAndPost(c)
                                        if (firstFrameNs == 0L) { firstFrameNs = System.nanoTime(); startPosMs = livePos }
                                    }
                                }
                            } catch (x: Throwable) { }
                            val wait = 33 - (System.nanoTime() - t0) / 1_000_000
                            if (running) hh.postDelayed(this, maxOf(1L, wait))
                        }, hh)
                    } catch (x: Throwable) { if (running) hh.postDelayed(this, 50) }
                }
            }
            hh.post(tick)
            if (fx) {
                val mp = proj!!
                val cfg = AudioPlaybackCaptureConfiguration.Builder(mp).addMatchingUsage(AudioAttributes.USAGE_MEDIA).build()
                val af = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(44100).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
                val minB = AudioRecord.getMinBufferSize(44100, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
                val ar = AudioRecord.Builder().setAudioFormat(af).setAudioPlaybackCaptureConfig(cfg).setBufferSizeInBytes(maxOf(minB * 4, 65536)).build()
                val ta = File(a.cacheDir, "rec_a.m4a")
                ta.delete()
                tmpA = ta
                val sk = AacSink(44100, 2, ta)
                sink = sk
                rec = ar
                ar.startRecording()
                audioStartNs = System.nanoTime()
                recThread = Thread {
                    val buf = ByteArray(8192)
                    while (running) {
                        val n = ar.read(buf, 0, buf.size)
                        if (n > 0) sk.feed(buf, n) else if (n < 0) break
                    }
                }.also { it.start() }
            }
            val t1 = System.currentTimeMillis()
            val clock = object : Runnable {
                override fun run() {
                    if (state == 1) {
                        elapsed = ((System.currentTimeMillis() - t1) / 1000).toInt()
                        if (elapsed >= p.maxSec) stop() else main.postDelayed(this, 500)
                    }
                }
            }
            main.postDelayed(clock, 500)
        } catch (e: Throwable) {
            toast(a, "No pude empezar a grabar: " + (e.message ?: e.javaClass.simpleName))
            cleanup()
        }
    }

    private fun drainVideo(e: MediaCodec, mux: MediaMuxer) {
        val info = MediaCodec.BufferInfo()
        var tr = -1
        var started = false
        var first = -1L
        try {
            while (true) {
                val i = e.dequeueOutputBuffer(info, 10000)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    tr = mux.addTrack(e.outputFormat)
                    mux.start()
                    started = true
                } else if (i >= 0) {
                    val b = e.getOutputBuffer(i)
                    if (b != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && started) {
                        if (first < 0) first = info.presentationTimeUs
                        info.presentationTimeUs -= first
                        lastPtsUs = info.presentationTimeUs
                        b.position(info.offset)
                        b.limit(info.offset + info.size)
                        mux.writeSampleData(tr, b, info)
                    }
                    e.releaseOutputBuffer(i, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        } catch (x: Throwable) { }
        try { if (started) mux.stop() } catch (x: Throwable) { }
        try { mux.release() } catch (x: Throwable) { }
    }

    fun stop() {
        if (state != 1) return
        state = 2
        running = false
        val a = act ?: return
        main.removeCallbacksAndMessages(null)
        try { (a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(77) } catch (e: Throwable) { }
        Thread {
            try {
                h?.removeCallbacksAndMessages(null)
                thread?.quitSafely()
                try { enc?.signalEndOfInputStream() } catch (x: Throwable) { }
                drain?.join(4000)
                try { enc?.stop() } catch (x: Throwable) { }
                try { enc?.release() } catch (x: Throwable) { }
                try { surf?.release() } catch (x: Throwable) { }
                if (fx) {
                    try { rec?.stop() } catch (x: Throwable) { }
                    recThread?.join(1500)
                    try { rec?.release() } catch (x: Throwable) { }
                    sink?.finish()
                    try { proj?.stop() } catch (x: Throwable) { }
                    a.stopService(Intent(a, RecService::class.java))
                }
                val vdur = lastPtsUs
                if (vdur < 300_000 || firstFrameNs == 0L) throw IllegalStateException("no se grabaron fotogramas (¿saliste de Teti?)")
                var shift = 0L
                if (fx) shift = (firstFrameNs - audioStartNs) / 1000
                else {
                    val ta = File(a.cacheDir, "rec_a.m4a")
                    ta.delete()
                    tmpA = ta
                    val ok = Transcode.run(a, src!!, startPosMs * 1000, vdur, ta)
                    if (!ok) throw IllegalStateException("no pude leer el audio del archivo")
                }
                val u = saveFinal(a, tmpV!!, tmpA!!, shift, vdur)
                toast(a, "Video guardado en Movies/TetiSound")
                main.post { lastUri = u }
            } catch (x: Throwable) { toast(a, "No se pudo guardar el video: " + (x.message ?: x.javaClass.simpleName)) }
            finally { cleanup() }
        }.start()
    }

    private fun cleanup() {
        running = false
        try { thread?.quitSafely() } catch (x: Throwable) { }
        try { rec?.release() } catch (x: Throwable) { }
        try { proj?.stop() } catch (x: Throwable) { }
        try { enc?.release() } catch (x: Throwable) { }
        try { surf?.release() } catch (x: Throwable) { }
        enc = null; surf = null; rec = null; proj = null; sink = null; pending = null; projData = null
        act?.let { try { (it.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(77); it.stopService(Intent(it, RecService::class.java)) } catch (x: Throwable) { } }
        tmpV?.delete()
        tmpA?.delete()
        main.post { state = 0 }
    }

    private fun saveFinal(a: Activity, v: File, au: File, shiftUs: Long, vdurUs: Long): Uri {
        val name = "TetiSound_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        var uri: Uri? = null
        var pfd: android.os.ParcelFileDescriptor? = null
        var outFile: File? = null
        val mux: MediaMuxer
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/TetiSound"); put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            uri = a.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: throw IllegalStateException("MediaStore no respondió")
            pfd = a.contentResolver.openFileDescriptor(uri, "rw")!!
            mux = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            val d = a.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: a.filesDir
            d.mkdirs()
            outFile = File(d, name)
            mux = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
        try {
            val ev = MediaExtractor()
            ev.setDataSource(v.absolutePath)
            ev.selectTrack(0)
            val ea = MediaExtractor()
            ea.setDataSource(au.absolutePath)
            ea.selectTrack(0)
            val vt = mux.addTrack(ev.getTrackFormat(0))
            val at = mux.addTrack(ea.getTrackFormat(0))
            mux.start()
            val buf = ByteBuffer.allocate(2 * 1024 * 1024)
            val bi = MediaCodec.BufferInfo()
            while (true) {
                val n = ev.readSampleData(buf, 0)
                if (n < 0) break
                bi.set(0, n, ev.sampleTime, if ((ev.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                mux.writeSampleData(vt, buf, bi)
                ev.advance()
            }
            while (true) {
                val n = ea.readSampleData(buf, 0)
                if (n < 0) break
                val t = ea.sampleTime - shiftUs
                if (t > vdurUs) break
                if (t >= 0) { bi.set(0, n, t, 0); mux.writeSampleData(at, buf, bi) }
                ea.advance()
            }
            mux.stop()
            ev.release()
            ea.release()
        } finally {
            try { mux.release() } catch (x: Throwable) { }
            try { pfd?.close() } catch (x: Throwable) { }
        }
        if (uri != null) {
            val cv = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            a.contentResolver.update(uri, cv, null, null)
            return uri
        }
        return Uri.fromFile(outFile)
    }
}

/** Codifica PCM 16 bit a AAC dentro de un .m4a temporal. Los tiempos salen de la cuenta de muestras. */
class AacSink(private val sr: Int, private val ch: Int, out: File) {
    private val enc: MediaCodec
    private val mux = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var track = -1
    private var started = false
    private var frames = 0L
    private val info = MediaCodec.BufferInfo()
    init {
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, ch)
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        f.setInteger(MediaFormat.KEY_BIT_RATE, 192000)
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536)
        enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
    }
    private fun drainOut(): Boolean {
        while (true) {
            val i = enc.dequeueOutputBuffer(info, 0)
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = mux.addTrack(enc.outputFormat)
                mux.start()
                started = true
            } else if (i >= 0) {
                val b = enc.getOutputBuffer(i)
                if (b != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && started) {
                    b.position(info.offset)
                    b.limit(info.offset + info.size)
                    mux.writeSampleData(track, b, info)
                }
                enc.releaseOutputBuffer(i, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return true
            } else return false
        }
    }
    @Synchronized fun feed(pcm: ByteArray, size: Int) {
        var off = 0
        while (off < size) {
            val ii = enc.dequeueInputBuffer(10000)
            if (ii < 0) { drainOut(); continue }
            val ib = enc.getInputBuffer(ii)!!
            ib.clear()
            val n = minOf(ib.capacity(), size - off)
            ib.put(pcm, off, n)
            enc.queueInputBuffer(ii, 0, n, frames * 1_000_000L / sr, 0)
            frames += (n / (2 * ch)).toLong()
            off += n
            drainOut()
        }
    }
    @Synchronized fun finish() {
        try {
            var ii = enc.dequeueInputBuffer(10000)
            while (ii < 0) { drainOut(); ii = enc.dequeueInputBuffer(10000) }
            enc.queueInputBuffer(ii, 0, 0, frames * 1_000_000L / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            var tries = 0
            while (!drainOut() && tries++ < 300) Thread.sleep(10)
        } catch (x: Throwable) { }
        try { enc.stop() } catch (x: Throwable) { }
        try { enc.release() } catch (x: Throwable) { }
        try { if (started) mux.stop() } catch (x: Throwable) { }
        try { mux.release() } catch (x: Throwable) { }
    }
}

/** Audio directo del archivo (sin efectos): decodifica el tramo [startUs, startUs+durUs] y lo recodifica a AAC. */
object Transcode {
    fun run(ctx: Context, uri: Uri, startUs: Long, durUs: Long, out: File): Boolean {
        val ex = MediaExtractor()
        var dec: MediaCodec? = null
        var sk: AacSink? = null
        try {
            ex.setDataSource(ctx, uri, null)
            var ti = -1
            for (i in 0 until ex.trackCount) if ((ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { ti = i; break }
            if (ti < 0) return false
            ex.selectTrack(ti)
            val inF = ex.getTrackFormat(ti)
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val d = MediaCodec.createDecoderByType(inF.getString(MediaFormat.KEY_MIME)!!)
            d.configure(inF, null, null, 0)
            d.start()
            dec = d
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var eos = false
            while (!eos) {
                if (!inDone) {
                    val ii = d.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val b = d.getInputBuffer(ii)!!
                        val n = ex.readSampleData(b, 0)
                        val st = ex.sampleTime
                        if (n < 0 || st > startUs + durUs + 300_000) { d.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { d.queueInputBuffer(ii, 0, n, st, 0); ex.advance() }
                    }
                }
                val o = d.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = d.outputFormat
                    if (sk == null) sk = AacSink(of.getInteger(MediaFormat.KEY_SAMPLE_RATE), of.getInteger(MediaFormat.KEY_CHANNEL_COUNT), out)
                } else if (o >= 0) {
                    if (sk == null) { val of = d.outputFormat; sk = AacSink(of.getInteger(MediaFormat.KEY_SAMPLE_RATE), of.getInteger(MediaFormat.KEY_CHANNEL_COUNT), out) }
                    val b = d.getOutputBuffer(o)
                    val pts = info.presentationTimeUs
                    if (b != null && info.size > 0 && pts >= startUs && pts - startUs <= durUs) {
                        b.position(info.offset)
                        b.limit(info.offset + info.size)
                        val arr = ByteArray(info.size)
                        b.get(arr)
                        sk!!.feed(arr, arr.size)
                    }
                    d.releaseOutputBuffer(o, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || pts - startUs > durUs) eos = true
                }
            }
            sk?.finish()
            sk = null
            return out.exists() && out.length() > 0
        } catch (x: Throwable) { return false }
        finally {
            try { dec?.stop() } catch (x: Throwable) { }
            try { dec?.release() } catch (x: Throwable) { }
            try { ex.release() } catch (x: Throwable) { }
            try { sk?.finish() } catch (x: Throwable) { }
        }
    }
}

class RecService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(78, RecEngine.notification(this), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            else startForeground(78, RecEngine.notification(this))
        } catch (e: Throwable) { RecEngine.toast(this, "No pude iniciar el servicio de captura: " + e.message); stopSelf(); return START_NOT_STICKY }
        RecEngine.startFxFromService(this)
        return START_NOT_STICKY
    }
}

class RecStopReceiver : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { RecEngine.stop() } }

object RecHook {
    @Composable
    fun chip(t: AudioTrackItem?, posMs: Long) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var a: Context = ctx
        while (a is ContextWrapper && a !is Activity) a = a.baseContext
        val act = a as? Activity ?: return
        SideEffect { RecEngine.livePos = posMs }
        var dlg by remember { mutableStateOf(false) }
        var mode by remember { mutableIntStateOf(0) }
        var maxSec by remember { mutableIntStateOf(60) }
        val wprefs = remember { ctx.getSharedPreferences("pulseldac_ultra_prefs", Context.MODE_PRIVATE) }
        var wmOn by remember { mutableStateOf(wprefs.getBoolean("rec_wm_on", true)) }
        var wmSz by remember { mutableIntStateOf(wprefs.getInt("rec_wm_size", 0)) }
        var wmCol by remember { mutableIntStateOf(wprefs.getInt("rec_wm_color", 0)) }
        var wmPos by remember { mutableIntStateOf(wprefs.getInt("rec_wm_pos", 0)) }
        val local = t != null && t.uri.scheme != "ytm"
        var share by remember { mutableStateOf<Uri?>(null) }
        val st = RecEngine.state
        val lu = RecEngine.lastUri
        LaunchedEffect(lu) { if (lu != null) { share = lu; RecEngine.lastUri = null } }
        val lifeOwner = LocalLifecycleOwner.current
        DisposableEffect(lifeOwner) {
            val ob = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP && RecEngine.state == 1) RecEngine.stop() }
            lifeOwner.lifecycle.addObserver(ob)
            onDispose { lifeOwner.lifecycle.removeObserver(ob) }
        }
        fun go(fx: Boolean, code: Int, data: Intent?) {
            RecEngine.projCode = code
            RecEngine.projData = data
            RecEngine.begin(RecEngine.Pending(act, posMs, t?.uri, fx, maxSec))
        }
        val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == Activity.RESULT_OK && r.data != null) go(true, r.resultCode, r.data) else Toast.makeText(ctx, "Grabación cancelada", Toast.LENGTH_SHORT).show()
        }
        fun askProjection() {
            val mpm = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projLauncher.launch(mpm.createScreenCaptureIntent())
        }
        val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) askProjection() else Toast.makeText(ctx, "Sin permiso de audio no se puede grabar con efectos", Toast.LENGTH_LONG).show()
        }
        val hide = st == 1 && RecEngine.notifOn(ctx)
        AssistChip(
            onClick = { if (st == 1) RecEngine.stop() else if (st == 0 && t != null) { mode = if (local) 0 else 1; dlg = true } },
            enabled = (st == 1 && !hide) || (st == 0 && t != null),
            modifier = Modifier.graphicsLayer { alpha = if (hide) 0f else 1f },
            label = { Text(if (st == 1) "Detener " + (RecEngine.elapsed / 60) + ":" + (RecEngine.elapsed % 60).toString().padStart(2, '0') else if (st == 2) "Guardando..." else "Grabar") },
            leadingIcon = { Icon(if (st == 1) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord, null, Modifier.size(16.dp), tint = Color(0xFFE53935)) }
        )
        if (dlg) AlertDialog(
            onDismissRequest = { dlg = false },
            title = { Text("Grabar video de Teti") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Graba solo la pantalla de Teti (sin barra de estado ni notificaciones) y lo guarda en Movies/TetiSound. Mantén Teti abierta mientras graba; para parar, usa la notificación \"Detener\".", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().clickable(enabled = local) { mode = 0 }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(mode == 0, { mode = 0 }, enabled = local)
                        Column { Text("Sin efectos"); Text(if (local) "Audio directo del archivo, sin micrófono ni permiso de audio." else "Solo para canciones del teléfono (Teti Play usa \"Con efectos\").", style = MaterialTheme.typography.labelSmall) }
                    }
                    Row(Modifier.fillMaxWidth().clickable { mode = 1 }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(mode == 1, { mode = 1 })
                        Column { Text("Con efectos"); Text("Graba lo que suena ya con tu EQ y efectos. Android pide permiso de audio y una confirmación.", style = MaterialTheme.typography.labelSmall) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Máximo:", style = MaterialTheme.typography.labelMedium)
                        listOf(30, 60, 90).forEach { s -> FilterChip(selected = maxSec == s, onClick = { maxSec = s }, label = { Text(s.toString() + " s") }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Marca de agua", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        Switch(wmOn, { wmOn = it })
                    }
                    if (wmOn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Tamaño:", style = MaterialTheme.typography.labelMedium)
                            listOf("Chica", "Media", "Grande").forEachIndexed { i, n -> FilterChip(selected = wmSz == i, onClick = { wmSz = i }, label = { Text(n) }) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Color:", style = MaterialTheme.typography.labelMedium)
                            listOf("Blanco", "Negro", "Dorado", "Cian").forEachIndexed { i, n -> FilterChip(selected = wmCol == i, onClick = { wmCol = i }, label = { Text(n) }) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Lugar:", style = MaterialTheme.typography.labelMedium)
                            listOf("Abajo der.", "Abajo izq.", "Arriba der.", "Arriba izq.").forEachIndexed { i, n -> FilterChip(selected = wmPos == i, onClick = { wmPos = i }, label = { Text(n) }) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dlg = false
                    wprefs.edit().putBoolean("rec_wm_on", wmOn).putInt("rec_wm_size", wmSz).putInt("rec_wm_color", wmCol).putInt("rec_wm_pos", wmPos).apply()
                    if (mode == 0) { if (local) go(false, 0, null) }
                    else if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) askProjection()
                    else permLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                }) { Text("Empezar") }
            },
            dismissButton = { TextButton(onClick = { dlg = false }) { Text("Cancelar") } }
        )
        val sh = share
        if (sh != null) AlertDialog(
            onDismissRequest = { share = null },
            title = { Text("Video guardado") },
            text = { Text("Quedó en Movies/TetiSound. ¿Lo compartes ahora?") },
            confirmButton = {
                TextButton(onClick = {
                    share = null
                    try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, sh).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) } catch (e: Throwable) { }
                }) { Text("Compartir") }
            },
            dismissButton = { TextButton(onClick = { share = null }) { Text("Cerrar") } }
        )
    }
}
