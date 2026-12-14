package com.audiophile.ldacplayer

import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * Pone el DSP ANTES del sink de Media3 para poder usar salida float sin recortar a 16 bit.
 * (DefaultAudioSink se salta sus procesadores cuando la salida es float o la pista es de alta resolucion.)
 * Entra PCM 16/24/32 bit o float, sale float 32 bit estereo hacia el sink.
 */
class DspSink(inner: AudioSink, private val proc: DspAudioProcessor) : ForwardingAudioSink(inner) {
    private var active = false
    private var pending: ByteBuffer? = null
    private var pendingPts = 0L
    private var tail: ByteBuffer? = null
    private var eosQueued = false

    private fun supported(f: Format) = "audio/raw" == f.sampleMimeType && (f.pcmEncoding == 2 || f.pcmEncoding == 4 || f.pcmEncoding == 21 || f.pcmEncoding == 22) && f.channelCount >= 2

    override fun getFormatSupport(format: Format): Int {
        if (supported(format) && format.pcmEncoding != 2) return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        return super.getFormatSupport(format)
    }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        pending = null; tail = null; eosQueued = false
        if (supported(inputFormat)) {
            var ok = true
            try {
                proc.outFloat = true
                val o = proc.configure(AudioProcessor.AudioFormat(inputFormat.sampleRate, inputFormat.channelCount, inputFormat.pcmEncoding))
                ok = o != AudioProcessor.AudioFormat.NOT_SET && proc.isActive
            } catch (t: Throwable) { ok = false }
            if (ok) {
                active = true
                DspMeter.sinkPath = true
                val f2 = inputFormat.buildUpon().setPcmEncoding(4).setChannelCount(2).build()
                super.configure(f2, specifiedBufferSize, null)
                return
            }
        }
        active = false
        DspMeter.sinkPath = false
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodingAccessUnitCount: Int): Boolean {
        if (!active) return super.handleBuffer(buffer, presentationTimeUs, encodingAccessUnitCount)
        if (pending == null) {
            proc.queueInput(buffer)
            pending = proc.output
            pendingPts = presentationTimeUs
        }
        val p = pending!!
        if (p.hasRemaining()) super.handleBuffer(p, pendingPts, 1)
        return if (p.hasRemaining()) false else { pending = null; true }
    }

    override fun playToEndOfStream() {
        if (active) {
            if (!eosQueued) { proc.queueEndOfStream(); tail = proc.output; eosQueued = true }
            val t = tail
            if (t != null && t.hasRemaining()) { super.handleBuffer(t, pendingPts, 1); if (t.hasRemaining()) return }
            tail = null
        }
        super.playToEndOfStream()
    }

    override fun hasPendingData(): Boolean = (pending?.hasRemaining() == true) || (tail?.hasRemaining() == true) || super.hasPendingData()

    override fun flush() {
        pending = null; tail = null; eosQueued = false
        if (active) proc.flush()
        super.flush()
    }

    override fun reset() {
        pending = null; tail = null; eosQueued = false; active = false
        super.reset()
    }
}
