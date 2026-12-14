package com.audiophile.ldacplayer

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes as PAttrs
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Estado y utilidades del modo Bit-perfect USB (Android 14+). */
object BP {
    @Volatile var status = "Bit-perfect apagado"
    @Volatile var srcBits = 16
    @Volatile var active = false
    @Volatile var deliver = ""
    @Volatile var usb: AudioDeviceInfo? = null
    @Volatile var target: AudioFormat? = null

    val attrs: PAttrs by lazy { PAttrs.Builder().setUsage(PAttrs.USAGE_MEDIA).setContentType(PAttrs.CONTENT_TYPE_MUSIC).build() }

    fun usbDevice(ctx: Context): AudioDeviceInfo? = try {
        (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
    } catch (t: Throwable) { null }

    fun encName(e: Int) = when (e) { 2 -> "16 bit"; 21 -> "24 bit"; 22 -> "32 bit"; 4 -> "float 32"; else -> "enc $e" }

    /** Orden de preferencia de formato del DAC segun los bits del archivo original. */
    fun wantEncs(bits: Int): List<Int> = when {
        bits <= 16 -> listOf(2, 21, 22)
        bits <= 24 -> listOf(21, 22, 4)
        else -> listOf(22, 4, 21)
    }

    /** Pide a Android el mezclador bit-perfect para esta tasa y formato. Devuelve el formato elegido o null (motivo en status). */
    @SuppressLint("NewApi")
    fun prepare(ctx: Context, prefs: SharedPreferences, rate: Int, channels: Int): AudioFormat? {
        if (Build.VERSION.SDK_INT < 34) { status = "Bit-perfect necesita Android 14 o más"; return null }
        if (!sB(prefs, "bitperfect", false)) { status = "Bit-perfect apagado"; clear(ctx); return null }
        val dev = usbDevice(ctx)
        if (dev == null) { status = "Bit-perfect activado: esperando un DAC USB conectado"; clear(ctx); return null }
        usb = dev
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val sup = am.getSupportedMixerAttributes(dev).filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT && it.format.sampleRate == rate && Integer.bitCount(it.format.channelMask) == channels }
            if (sup.isEmpty()) { status = "Este DAC no ofrece bit-perfect a $rate Hz; suena por la ruta normal"; clear(ctx); return null }
            for (e in wantEncs(srcBits)) {
                val m = sup.firstOrNull { it.format.encoding == e } ?: continue
                if (am.setPreferredMixerAttributes(attrs, dev, m)) {
                    target = m.format
                    status = "Bit-perfect ACTIVO: ${rate / 1000.0} kHz, ${encName(e)} hacia ${dev.productName} (Android aceptó el mezclador bit-perfect)"
                    return m.format
                }
            }
            status = "Android rechazó el mezclador bit-perfect para el formato del archivo (${srcBits} bit); suena por la ruta normal"
        } catch (t: Throwable) { status = "Bit-perfect falló: " + t.javaClass.simpleName; AppLog.e("BP.prepare", t) }
        clear(ctx)
        return null
    }

    @SuppressLint("NewApi")
    fun clear(ctx: Context) {
        active = false
        if (Build.VERSION.SDK_INT < 34) return
        try {
            val dev = usb ?: return
            (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).clearPreferredMixerAttributes(attrs, dev)
        } catch (t: Throwable) { }
    }

    /** float o int16 -> formato de salida exacto (redondeo, sin dither, sin ganancia). */
    fun convert(src: ByteBuffer, inEnc: Int, ch: Int, outEnc: Int): ByteBuffer {
        val s = src.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val inBytes = if (inEnc == 4) 4 else 2
        val n = s.remaining() / inBytes
        val outBytes = when (outEnc) { 2 -> 2; 21 -> 3; else -> 4 }
        val o = ByteBuffer.allocate(n * outBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            if (inEnc == 4) {
                val x = s.getFloat().toDouble()
                when (outEnc) {
                    2 -> o.putShort(Math.rint(x * 32768.0).coerceIn(-32768.0, 32767.0).toInt().toShort())
                    21 -> { val v = Math.rint(x * 8388608.0).coerceIn(-8388608.0, 8388607.0).toInt(); o.put(v.toByte()); o.put((v shr 8).toByte()); o.put((v shr 16).toByte()) }
                    22 -> o.putInt(Math.rint(x * 2147483648.0).coerceIn(-2147483648.0, 2147483647.0).toLong().toInt())
                    else -> o.putFloat(x.toFloat())
                }
            } else {
                val v = s.getShort().toInt()
                when (outEnc) {
                    2 -> o.putShort(v.toShort())
                    21 -> { val w = v shl 8; o.put(w.toByte()); o.put((w shr 8).toByte()); o.put((w shr 16).toByte()) }
                    22 -> o.putInt(v shl 16)
                    else -> o.putFloat(v / 32768f)
                }
            }
        }
        o.flip()
        return o
    }
}

/** AudioSink minimo: escribe PCM directo a un AudioTrack, sin DSP, sin ganancia, sin cambio de velocidad. */
class NativeSink : AudioSink {
    private var listener: AudioSink.Listener? = null
    private var track: AudioTrack? = null
    private var fmt: Format? = null
    private var tFmt: AudioFormat? = null
    private var inEnc = 4
    private var frameBytes = 4
    private var outBuf: ByteBuffer? = null
    private var written = 0L
    private var startUs = Long.MIN_VALUE
    private var wraps = 0L
    private var lastHead = 0L
    private var playing = false
    private var eos = false
    private var pref: AudioDeviceInfo? = null
    private var announced = false

    override fun setListener(l: AudioSink.Listener) { listener = l }
    override fun supportsFormat(format: Format) = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED
    override fun getFormatSupport(format: Format): Int =
        if ("audio/raw" == format.sampleMimeType && (format.pcmEncoding == 2 || format.pcmEncoding == 4) && format.channelCount in 1..2) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        val t = BP.target
        if (t == null || inputFormat.sampleRate != t.sampleRate) throw AudioSink.ConfigurationException("Sin formato bit-perfect elegido", inputFormat)
        releaseTrack()
        fmt = inputFormat; tFmt = t; inEnc = inputFormat.pcmEncoding
        frameBytes = when (t.encoding) { 2 -> 2; 21 -> 3; else -> 4 } * inputFormat.channelCount
        outBuf = null; written = 0; startUs = Long.MIN_VALUE; wraps = 0; lastHead = 0; eos = false; announced = false
    }

    private fun createTrack() {
        val f = fmt!!; val t = tFmt!!
        val minB = AudioTrack.getMinBufferSize(t.sampleRate, t.channelMask, t.encoding).coerceAtLeast(4096)
        val buf = Math.max(minB * 4, t.sampleRate * frameBytes / 4)
        try {
            val tr = AudioTrack.Builder().setAudioAttributes(BP.attrs).setAudioFormat(t).setBufferSizeInBytes(buf).setTransferMode(AudioTrack.MODE_STREAM).build()
            if (tr.state != AudioTrack.STATE_INITIALIZED) { tr.release(); throw AudioSink.InitializationException(tr.state, t.sampleRate, t.channelMask, buf, f, false, null) }
            (pref ?: BP.usb)?.let { try { tr.setPreferredDevice(it) } catch (e: Throwable) { } }
            tr.setVolume(1f)
            track = tr
            BP.active = true
            BP.deliver = "Entregado al DAC: " + BP.encName(t.encoding) + " " + (t.sampleRate / 1000.0) + " kHz"
            DspMeter.trackEnc = t.encoding; DspMeter.trackRate = t.sampleRate; DspMeter.sinkPath = false; DspMeter.processing = false
            DspMeter.state = "BIT-PERFECT: sin DSP, EQ, ReplayGain ni ganancia. " + BP.deliver
            listener?.onAudioTrackInitialized(AudioSink.AudioTrackConfig(t.encoding, t.sampleRate, t.channelMask, false, false, buf))
            if (playing) tr.play()
        } catch (e: AudioSink.InitializationException) { throw e }
        catch (e: Exception) { throw AudioSink.InitializationException(AudioTrack.STATE_UNINITIALIZED, t.sampleRate, t.channelMask, buf, f, false, e) }
    }

    private fun releaseTrack() {
        track?.let { try { it.pause(); it.flush() } catch (e: Throwable) { }; try { it.release() } catch (e: Throwable) { } }
        track = null
    }

    private fun played(): Long {
        val tr = track ?: return 0L
        val h = tr.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        if (h < lastHead && lastHead - h > 0x80000000L) wraps++
        lastHead = h
        return wraps * 0x100000000L + h
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (track == null || startUs == Long.MIN_VALUE) return AudioSink.CURRENT_POSITION_NOT_SET
        val r = tFmt!!.sampleRate.toLong()
        val p = Math.min(played(), written)
        if (!announced && p > 0) { announced = true; listener?.onPositionAdvancing(System.currentTimeMillis()) }
        return startUs + p * 1_000_000L / r
    }

    override fun play() { playing = true; try { track?.play() } catch (e: Throwable) { } }
    override fun handleDiscontinuity() { }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodingAccessUnitCount: Int): Boolean {
        if (track == null) createTrack()
        if (startUs == Long.MIN_VALUE) startUs = presentationTimeUs
        val tr = track!!
        if (outBuf == null) outBuf = BP.convert(buffer, inEnc, fmt!!.channelCount, tFmt!!.encoding)
        val o = outBuf!!
        if (o.hasRemaining()) {
            val n = tr.write(o, o.remaining(), AudioTrack.WRITE_NON_BLOCKING)
            if (n < 0) throw AudioSink.WriteException(n, fmt!!, n == AudioTrack.ERROR_DEAD_OBJECT)
            written += n / frameBytes
        }
        if (!o.hasRemaining()) { outBuf = null; buffer.position(buffer.limit()); return true }
        return false
    }

    override fun playToEndOfStream() { eos = true }
    override fun isEnded(): Boolean = eos && outBuf == null && (track == null || played() >= written)
    override fun hasPendingData(): Boolean = outBuf != null || (track != null && played() < written)
    override fun setPlaybackParameters(p: PlaybackParameters) { }
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
    override fun setSkipSilenceEnabled(b: Boolean) { }
    override fun getSkipSilenceEnabled() = false
    override fun setAudioAttributes(a: androidx.media3.common.AudioAttributes) { }
    override fun getAudioAttributes(): androidx.media3.common.AudioAttributes? = null
    override fun setAudioSessionId(id: Int) { }
    override fun setAuxEffectInfo(i: androidx.media3.common.AuxEffectInfo) { }
    override fun setPreferredDevice(d: AudioDeviceInfo?) { pref = d; try { track?.setPreferredDevice(d ?: BP.usb) } catch (e: Throwable) { } }
    override fun enableTunnelingV21() { }
    override fun disableTunneling() { }
    override fun setVolume(v: Float) { }
    override fun pause() { playing = false; try { track?.pause() } catch (e: Throwable) { } }
    override fun flush() { releaseTrack(); outBuf = null; written = 0; startUs = Long.MIN_VALUE; wraps = 0; lastHead = 0; eos = false; announced = false }
    override fun reset() { flush(); fmt = null }
    override fun release() { reset() }
}

/** Elige en cada pista entre la ruta normal (DSP) y la bit-perfect, segun el ajuste y si hay DAC USB. */
class ModeSink(private val ctx: Context, private val prefs: SharedPreferences, private val dsp: AudioSink) : AudioSink {
    private val nat = NativeSink()
    private var cur: AudioSink = dsp
    private fun both(f: (AudioSink) -> Unit) { f(dsp); f(nat) }

    override fun setListener(l: AudioSink.Listener) = both { it.setListener(l) }
    override fun setPlayerId(id: PlayerId?) = both { it.setPlayerId(id) }
    override fun setClock(c: androidx.media3.common.util.Clock) = both { it.setClock(c) }
    override fun supportsFormat(f: Format) = cur.supportsFormat(f)
    override fun getFormatSupport(f: Format): Int = dsp.getFormatSupport(f).let { if (it == AudioSink.SINK_FORMAT_UNSUPPORTED) nat.getFormatSupport(f) else it }
    override fun getFormatOffloadSupport(f: Format) = cur.getFormatOffloadSupport(f)
    override fun getCurrentPositionUs(e: Boolean) = cur.getCurrentPositionUs(e)
    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        var t: AudioFormat? = null
        if (Build.VERSION.SDK_INT >= 34 && sB(prefs, "bitperfect", false) && "audio/raw" == inputFormat.sampleMimeType && (inputFormat.pcmEncoding == 2 || inputFormat.pcmEncoding == 4) && inputFormat.channelCount == 2) {
            t = BP.prepare(ctx, prefs, inputFormat.sampleRate, inputFormat.channelCount)
        } else if (!sB(prefs, "bitperfect", false)) { BP.status = "Bit-perfect apagado"; if (BP.active) BP.clear(ctx) }
        else if (Build.VERSION.SDK_INT >= 34) { BP.status = "Bit-perfect: este formato (no es PCM estéreo de 16 bit o float) va por la ruta normal"; BP.clear(ctx) }
        val next = if (t != null) nat else dsp
        if (next !== cur) { cur.flush(); cur.reset(); cur = next }
        if (t == null) { BP.active = false; BP.deliver = "" }
        cur.configure(inputFormat, specifiedBufferSize, outputChannels)
    }
    override fun play() = cur.play()
    override fun handleDiscontinuity() = cur.handleDiscontinuity()
    override fun handleBuffer(b: ByteBuffer, pts: Long, n: Int) = cur.handleBuffer(b, pts, n)
    override fun playToEndOfStream() = cur.playToEndOfStream()
    override fun isEnded() = cur.isEnded()
    override fun hasPendingData() = cur.hasPendingData()
    override fun setPlaybackParameters(p: PlaybackParameters) = both { it.setPlaybackParameters(p) }
    override fun getPlaybackParameters(): PlaybackParameters = cur.playbackParameters
    override fun setSkipSilenceEnabled(b: Boolean) = both { it.skipSilenceEnabled = b }
    override fun getSkipSilenceEnabled() = cur.skipSilenceEnabled
    override fun setAudioAttributes(a: androidx.media3.common.AudioAttributes) = both { it.setAudioAttributes(a) }
    override fun getAudioAttributes() = dsp.audioAttributes
    override fun setAudioSessionId(id: Int) = both { it.setAudioSessionId(id) }
    override fun setAuxEffectInfo(i: androidx.media3.common.AuxEffectInfo) = both { it.setAuxEffectInfo(i) }
    override fun setPreferredDevice(d: AudioDeviceInfo?) = both { it.setPreferredDevice(d) }
    override fun setOutputStreamOffsetUs(o: Long) = both { it.setOutputStreamOffsetUs(o) }
    override fun enableTunnelingV21() = both { it.enableTunnelingV21() }
    override fun disableTunneling() = both { it.disableTunneling() }
    override fun setOffloadMode(m: Int) = both { it.setOffloadMode(m) }
    override fun setOffloadDelayPadding(a: Int, b: Int) = both { it.setOffloadDelayPadding(a, b) }
    override fun setVolume(v: Float) = both { it.setVolume(v) }
    override fun pause() = cur.pause()
    override fun flush() = cur.flush()
    override fun reset() { dsp.reset(); nat.reset(); BP.active = false }
    override fun release() { dsp.release(); nat.release(); BP.clear(ctx) }
}
