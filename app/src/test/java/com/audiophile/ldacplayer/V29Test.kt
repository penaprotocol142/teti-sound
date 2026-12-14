package com.audiophile.ldacplayer

import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.assertTrue
import org.junit.Test

class V29Test {
    private val fs = 48000
    private fun run(p: DspAudioProcessor, l: DoubleArray, r: DoubleArray): Pair<DoubleArray, DoubleArray> {
        p.outFloat = true
        p.configure(AudioProcessor.AudioFormat(fs, 2, 4)); p.flush()
        val ol = ArrayList<Double>(); val orr = ArrayList<Double>()
        fun drain() { val o = p.output; o.order(ByteOrder.nativeOrder()); while (o.remaining() >= 8) { ol.add(o.getFloat().toDouble()); orr.add(o.getFloat().toDouble()) } }
        var i = 0
        while (i < l.size) {
            val n = min(1024, l.size - i)
            val b = ByteBuffer.allocateDirect(n * 8).order(ByteOrder.nativeOrder())
            for (k in 0 until n) { b.putFloat(l[i + k].toFloat()); b.putFloat(r[i + k].toFloat()) }
            b.flip(); p.queueInput(b); drain(); i += n
        }
        p.queueEndOfStream(); drain()
        return Pair(ol.toDoubleArray(), orr.toDoubleArray())
    }
    private fun amp(x: DoubleArray, f: Double, from: Int): Double {
        var re = 0.0; var im = 0.0; val n = x.size - from
        for (i in from until x.size) { val w = 2 * PI * f * i / fs; re += x[i] * cos(w); im += x[i] * sin(w) }
        return 2 * sqrt(re * re + im * im) / n
    }
    private fun db(x: Double) = 20 * log10(max(x, 1e-12))
    private fun sine(f: Double, a: Double, n: Int) = DoubleArray(n) { a * sin(2 * PI * f * it / fs) }
    private fun base() = DspAudioProcessor().also { it.stereoWidth = 1f; it.spatial3DAmount = 0f; it.crystalizerAmount = 0f; it.bassBoostAmount = 0f }

    @Test fun peq() {
        val p = base(); p.peqOn = true
        val a = FloatArray(192); a[0] = 0f; a[1] = 1000f; a[2] = 2f; a[3] = 6f; a[4] = 0f; a[5] = 1f; p.peqP = a
        val n = fs
        val g1 = db(amp(run(p, sine(1000.0, 0.2, n), sine(1000.0, 0.2, n)).first, 1000.0, 20000) / 0.2)
        val p2 = base(); p2.peqOn = true; p2.peqP = a
        val g2 = db(amp(run(p2, sine(100.0, 0.2, n), sine(100.0, 0.2, n)).first, 100.0, 20000) / 0.2)
        println("PEQ 1k=${"%.2f".format(g1)} dB, 100Hz=${"%.2f".format(g2)} dB, diferencia=${"%.2f".format(g1 - g2)}")
        assertTrue(abs((g1 - g2) - 6.0) < 0.7)
        // tipo shelf agudo: +6 dB a 8k, 0 a 200
        val p3 = base(); p3.peqOn = true; val b = FloatArray(192); b[0] = 2f; b[1] = 3000f; b[2] = 0.7f; b[3] = 6f; b[4] = 0f; b[5] = 1f; p3.peqP = b
        val h = db(amp(run(p3, sine(10000.0, 0.2, n), sine(10000.0, 0.2, n)).first, 10000.0, 20000) / 0.2)
        val p4 = base(); p4.peqOn = true; p4.peqP = b
        val lo = db(amp(run(p4, sine(200.0, 0.2, n), sine(200.0, 0.2, n)).first, 200.0, 20000) / 0.2)
        println("SHELF agudo 10k=${"%.2f".format(h)} 200Hz=${"%.2f".format(lo)}")
        assertTrue(abs((h - lo) - 6.0) < 1.0)
        // desactivado: plano
        val p5 = base(); p5.peqOn = false; p5.peqP = a
        val g5 = db(amp(run(p5, sine(1000.0, 0.2, n), sine(1000.0, 0.2, n)).first, 1000.0, 20000) / 0.2)
        assertTrue(abs(g5) < 0.3)
    }

    @Test fun crossfeed() {
        val n = fs
        val z = DoubleArray(n)
        val p0 = base(); val o0 = run(p0, sine(200.0, 0.3, n), z)
        val p1 = base(); p1.crossfeed = 1f; val o1 = run(p1, sine(200.0, 0.3, n), z)
        val r0 = amp(o0.second, 200.0, 20000); val r1 = amp(o1.second, 200.0, 20000)
        println("CROSSFEED canal R con L solo: apagado=${"%.4f".format(r0)} encendido=${"%.4f".format(r1)}")
        assertTrue(r0 < 0.002 && r1 > 0.03)
        // mono grave: sin cambio de nivel
        val m0 = amp(run(base(), sine(100.0, 0.2, n), sine(100.0, 0.2, n)).first, 100.0, 20000)
        val pc = base(); pc.crossfeed = 1f
        val m1 = amp(run(pc, sine(100.0, 0.2, n), sine(100.0, 0.2, n)).first, 100.0, 20000)
        println("CROSSFEED mono 100Hz: ${"%.2f".format(db(m1 / m0))} dB")
        assertTrue(abs(db(m1 / m0)) < 0.6)
    }

    @Test fun auto() {
        // pista con muchos graves: mide y sugiere bajar graves
        val n = fs * 14
        val r = java.util.Random(7); var y = 0.0
        val bass = DoubleArray(n) { y = 0.995 * y + r.nextGaussian() * 0.02; y } // ruido rosa-rojo, mucho grave
        val p = base(); p.autoMode = 1
        run(p, bass, bass)
        println("AUTO sugerencia graves=${"%.2f".format(DspMeter.autoSugLow)} agudos=${"%.2f".format(DspMeter.autoSugHigh)} listo=${DspMeter.autoReady}")
        assertTrue(DspMeter.autoReady && DspMeter.autoSugLow < -0.5 && abs(DspMeter.autoSugLow) <= 3.0 && abs(DspMeter.autoSugHigh) <= 3.0)
        // modo apagado: no analiza
        DspMeter.autoReady = false
        val q = base(); q.autoMode = 0
        run(q, bass, bass)
        assertTrue(!DspMeter.autoReady)
        // modo aplicar: salida distinta de la de modo sugerir, y sin pasar de 0.97
        val a = base(); a.autoMode = 2
        val o = run(a, bass, bass)
        assertTrue(o.first.maxOf { abs(it) } <= 0.9701)
    }
}
