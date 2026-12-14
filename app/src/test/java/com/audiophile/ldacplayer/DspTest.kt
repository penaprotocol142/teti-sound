package com.audiophile.ldacplayer

import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.assertTrue
import org.junit.Test

class DspTest {
    private val fs = 48000
    private fun run(p: DspAudioProcessor, l: DoubleArray, r: DoubleArray): Pair<DoubleArray, DoubleArray> {
        p.configure(AudioProcessor.AudioFormat(fs, 2, 2))
        p.flush()
        val ol = ArrayList<Double>(); val orr = ArrayList<Double>()
        var i = 0
        fun drain() { val o = p.output; o.order(ByteOrder.nativeOrder()); while (o.remaining() >= 4) { ol.add(o.getShort() / 32768.0); orr.add(o.getShort() / 32768.0) } }
        while (i < l.size) {
            val n = min(1024, l.size - i)
            val b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
            for (k in 0 until n) { b.putShort((l[i + k] * 32768).roundToInt().coerceIn(-32768, 32767).toShort()); b.putShort((r[i + k] * 32768).roundToInt().coerceIn(-32768, 32767).toShort()) }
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
    private fun proc(w: Float = 1f, s: Float = 0f, c: Float = 0f, b: Float = 0f, lim: Boolean = true, eq: FloatArray = FloatArray(5)) =
        DspAudioProcessor().also { it.stereoWidth = w; it.spatial3DAmount = s; it.crystalizerAmount = c; it.bassBoostAmount = b; it.limiterEnabled = lim; it.bandGainsDb = eq; it.outFloat = false }
    private fun noise(n: Int, seed: Long): DoubleArray { val r = java.util.Random(seed); var y = 0.0; return DoubleArray(n) { y = 0.7 * y + r.nextGaussian() * 0.1; y } }
    private fun rms(x: DoubleArray) = sqrt(x.sumOf { it * it } / x.size)
    private fun hp(x: DoubleArray): DoubleArray { val o = DoubleArray(x.size); for (i in 1 until x.size) o[i] = x[i] - x[i - 1]; return o }

    @Test fun report() {
        val n = fs * 2
        // A plano
        val (a, _) = run(proc(), sine(1000.0, 0.5, n), sine(1000.0, 0.5, n))
        val fund = amp(a, 1000.0, 20000)
        println("DSP_A flat 1k: ganancia=${"%.2f".format(db(fund / 0.5))} dB, frames_out=${a.size} (in=$n)")
        // B limiter con senal caliente
        val (b, _) = run(proc(b = 1f, c = 1f, s = 1f, eq = floatArrayOf(12f, 6f, 0f, 0f, 6f)), sine(80.0, 0.999, n), sine(80.0, 0.999, n))
        println("DSP_B hot 80Hz max boost: pico=${"%.4f".format(b.maxOf { abs(it) })} (max 1.0)")
        assertTrue(b.maxOf { abs(it) } <= 1.0)
        // C graves 50Hz -6 dBFS: armonicos
        for (bass in listOf(0f, 0.5f, 1f)) {
            val (c, _) = run(proc(b = bass), sine(50.0, 0.5, n), sine(50.0, 0.5, n))
            val f1 = amp(c, 50.0, 20000)
            val hs = (2..6).map { amp(c, 50.0 * it, 20000) }
            val thd = sqrt(hs.sumOf { it * it }) / f1
            println("DSP_C 50Hz in=-6dBFS bass=$bass: fund_out=${"%.2f".format(db(f1 / 0.5))} dB vs in, armonicos(2-6)=${"%.2f".format(100 * thd)} %, pico=${"%.3f".format(c.maxOf { abs(it) })}")
        }
        // C2 graves a 40Hz fuerte con limitador: THD
        run {
            val (c, _) = run(proc(b = 1f, eq = floatArrayOf(6f, 0f, 0f, 0f, 0f)), sine(40.0, 0.9, n), sine(40.0, 0.9, n))
            val f1 = amp(c, 40.0, 20000); val hs = (2..8).map { amp(c, 40.0 * it, 20000) }
            println("DSP_C2 40Hz in=-0.9 bass=1 EQ60=+6: fund=${"%.2f".format(db(f1))} dBFS, armonicos=${"%.2f".format(100 * sqrt(hs.sumOf { it * it }) / f1)} %, pico=${"%.3f".format(c.maxOf { abs(it) })}")
        }
        // D cristalizador
        val nl = noise(n, 1); val nr = noise(n, 2)
        for (c in listOf(0f, 0.5f, 1f)) {
            val (o, _) = run(proc(c = c), nl, nr)
            val h0 = rms(hp(hp(nl))); val h1 = rms(hp(hp(o.copyOfRange(0, n - 200))))
            println("DSP_D crystal=$c: cambio en agudos (2da derivada) = ${"%.2f".format(db(h1 / h0))} dB")
        }
        // E 3D / ancho: energia lado/mid
        for ((w, s) in listOf(Pair(1f, 0f), Pair(1f, 0.5f), Pair(1f, 1f), Pair(1.5f, 0f), Pair(2f, 0f))) {
            val (o1, o2) = run(proc(w = w, s = s), nl, nr)
            val side = DoubleArray(o1.size) { (o1[it] - o2[it]) / 2 }; val mid = DoubleArray(o1.size) { (o1[it] + o2[it]) / 2 }
            println("DSP_E width=$w 3D=$s: lado/mid = ${"%.2f".format(db(rms(side) / rms(mid)))} dB")
        }
        // F EQ preciso
        val (q, _) = run(proc(eq = floatArrayOf(0f, 0f, 6f, 0f, 0f)), sine(910.0, 0.1, n), sine(910.0, 0.1, n))
        println("DSP_F EQ 910Hz +6: salida=${"%.2f".format(db(amp(q, 910.0, 20000) / 0.1))} dB (pre-headroom aplicado, pico del sistema)")
    }

    @Test fun eq10() {
        val n = fs * 2
        val p = proc(); p.eq10 = true; p.bands10 = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 6f, 0f, 0f); p.bandGainsDb = floatArrayOf(0f, 0f, 0f, 0f, 0f)
        val (a, _) = run(p, sine(4000.0, 0.1, n), sine(4000.0, 0.1, n))
        val (b, _) = run(proc().also { it.eq10 = true }, sine(4000.0, 0.1, n), sine(4000.0, 0.1, n))
        println("DSP_G 10 bandas, 4k +6 dB: salida=${"%.2f".format(db(amp(a, 4000.0, 20000) / 0.1))} dB (plana: ${"%.2f".format(db(amp(b, 4000.0, 20000) / 0.1))} dB); 1k con 4k +6: ${"%.2f".format(db(amp(run(p, sine(1000.0, 0.1, n), sine(1000.0, 0.1, n)).first, 1000.0, 20000) / 0.1))} dB")
        for (pa in listOf(-6f, 0f, 6f, 12f)) {
            val q = proc(); q.preampDb = pa
            val (c, _) = run(q, sine(1000.0, 0.5, n), sine(1000.0, 0.5, n))
            println("DSP_H preamp=$pa dB: ganancia=${"%.2f".format(db(amp(c, 1000.0, 20000) / 0.5))} dB, pico=${"%.3f".format(c.maxOf { abs(it) })}, medidor pico=${"%.3f".format(DspMeter.peak)}, GR=${"%.1f".format(DspMeter.gainReductionDb)} dB")
            assertTrue(c.maxOf { abs(it) } <= 0.9701)
        }
    }

    @Test fun tanda2() {
        val n = fs * 2
        for ((sp, w) in listOf(Pair(0f, 1f), Pair(0.5f, 1f), Pair(1f, 1f))) {
            val (o1, o2) = run(proc(w = w, s = sp), noise(n, 1), noise(n, 2))
            val side = DoubleArray(o1.size) { (o1[it] - o2[it]) / 2 }; val mid = DoubleArray(o1.size) { (o1[it] + o2[it]) / 2 }
            println("DSP_I 3D=$sp: lado/mid = ${"%.2f".format(db(rms(side) / rms(mid)))} dB")
        }
        // correlacion/mono: L=R no debe cambiar mucho el nivel
        val m = noise(n, 5); val (m1, m2) = run(proc(s = 1f), m, m)
        println("DSP_J mono con 3D=1: nivel salida vs entrada = ${"%.2f".format(db(rms(m1) / rms(m)))} dB")
        for (dp in listOf(0f, 0.5f, 1f)) {
            val q = proc(); q.deepBass = dp
            val (c, _) = run(q, sine(40.0, 0.5, n), sine(40.0, 0.5, n))
            val f1 = amp(c, 40.0, 20000); val hs = (2..6).map { amp(c, 40.0 * it, 20000) }
            println("DSP_K deep=$dp 40Hz -6dBFS: fund=${"%.2f".format(db(f1 / 0.5))} dB vs in, armonicos=${"%.2f".format(100 * sqrt(hs.sumOf { it * it }) / f1)} %, pico=${"%.3f".format(c.maxOf { abs(it) })}")
        }
        val q = proc(); q.deepBass = 1f; q.bassBoostAmount = 1f; q.spatial3DAmount = 1f
        val (h, _) = run(q, sine(45.0, 0.999, n), sine(45.0, 0.999, n))
        println("DSP_L deep=1+bass=1+3D=1 hot 45Hz: pico=${"%.3f".format(h.maxOf { abs(it) })}")
        assertTrue(h.maxOf { abs(it) } <= 0.9701)
        // modo noche
        for (nt in listOf(false, true)) {
            val lo = sine(1000.0, 0.02, n); val hi = sine(1000.0, 0.5, n)
            val a = proc().also { it.night = nt }; val b = proc().also { it.night = nt }
            val (ol, _) = run(a, lo, lo); val (oh, _) = run(b, hi, hi)
            println("DSP_M night=$nt: suave ${"%.1f".format(db(amp(ol, 1000.0, 40000) / 0.02))} dB, fuerte ${"%.1f".format(db(amp(oh, 1000.0, 40000) / 0.5))} dB, diferencia fuerte-suave: ${"%.1f".format(db(amp(oh, 1000.0, 40000)) - db(amp(ol, 1000.0, 40000)))} dB (entrada 28.0 dB)")
        }
        // espectro real
        DspMeter.want = true
        val (_, _) = run(proc(), sine(1000.0, 0.5, n), sine(1000.0, 0.5, n))
        println("DSP_N espectro con seno 1 kHz: " + DspMeter.bands.joinToString(" ") { "%.2f".format(it) })
        DspMeter.want = false
    }

    @Test fun tanda3() {
        val n = fs * 2
        for ((hm, ha) in listOf(Triple(false, 0.5f, 0), Triple(true, 0.5f, 0), Triple(true, 1f, 0)).map { Pair(it.first, it.second) }) {
            val q = proc(b = 0.6f); q.harmOn = hm; q.harmAmt = ha
            val (c, _) = run(q, sine(50.0, 0.5, n), sine(50.0, 0.5, n))
            val f1 = amp(c, 50.0, 20000); val h2 = amp(c, 100.0, 20000); val h3 = amp(c, 150.0, 20000); val h5 = amp(c, 250.0, 20000)
            println("DSP_O bass=0.6 armonicos on=$hm cant=$ha: 2a=${"%.2f".format(100 * h2 / f1)}% 3a=${"%.2f".format(100 * h3 / f1)}% 5a=${"%.2f".format(100 * h5 / f1)}% pico=${"%.3f".format(c.maxOf { abs(it) })}")
        }
        for (cr in listOf(0f, 0.5f, 1f)) {
            val (o, _) = run(proc(c = cr), noise(n, 1), noise(n, 2))
            println("DSP_P crystal=$cr: agudos ${"%.2f".format(db(rms(hp(hp(o.copyOfRange(0, n - 200)))) / rms(hp(hp(noise(n, 1))))))} dB, pico=${"%.3f".format(o.maxOf { abs(it) })}")
        }
    }

    @Test fun toggleAndEq20() {
        // 1) apagar y volver a encender el motor a mitad de flujo no debe lanzar excepcion
        val p = proc(c = 0.5f, b = 0.5f)
        p.configure(AudioProcessor.AudioFormat(fs, 2, 2)); p.flush()
        var ok = true
        try {
            for (round in 0 until 6) {
                p.dspEnabled = round % 2 == 0
                val b = ByteBuffer.allocateDirect(4096 * 4).order(ByteOrder.nativeOrder())
                for (k in 0 until 4096) { val v = (sin(2 * PI * 440 * k / fs) * 8000).roundToInt().toShort(); b.putShort(v); b.putShort(v) }
                b.flip(); p.queueInput(b); p.output
            }
            p.dspEnabled = true
            val b = ByteBuffer.allocateDirect(2048 * 4).order(ByteOrder.nativeOrder()); for (k in 0 until 4096) b.putShort(1000); b.flip()
            p.queueInput(b); p.queueEndOfStream(); p.output
        } catch (t: Throwable) { ok = false; println("TOGGLE_FAIL $t") }
        println("TOGGLE_OK=$ok")
        assertTrue(ok)
        // 2) EQ de 20 bandas: +6 dB en 1 kHz (banda 10) y 0 en el resto
        val n = fs * 2
        val g = FloatArray(20); g[10] = 6f
        for (f in listOf(250.0, 1000.0, 4000.0)) {
            val q = proc(); q.eq20 = true; q.bands20 = g
            val (o, _) = run(q, sine(f, 0.2, n), sine(f, 0.2, n))
            println("EQ20 f=$f ganancia=${"%.2f".format(db(amp(o, f, 20000) / 0.2))} dB")
        }
        val q0 = proc(); q0.eq20 = true; q0.bands20 = FloatArray(20)
        val (o0, _) = run(q0, sine(1000.0, 0.2, n), sine(1000.0, 0.2, n))
        println("EQ20 plano 1k ganancia=${"%.2f".format(db(amp(o0, 1000.0, 20000) / 0.2))} dB")
        // 3) todas las bandas +12 con limitador: no pasa de 1.0
        val qa = proc(); qa.eq20 = true; qa.bands20 = FloatArray(20) { 12f }
        val (oa, _) = run(qa, noise(n, 3), noise(n, 4))
        println("EQ20 todas +12: pico=${"%.4f".format(oa.maxOf { abs(it) })}")
        assertTrue(oa.maxOf { abs(it) } <= 1.0)
    }

    @Test fun floatPath() {
        val n = fs
        // float in, float out, 1 kHz -6 dBFS, plano: ganancia ~0
        fun runF(p: DspAudioProcessor, enc: Int, amp: Double, f: Double): DoubleArray {
            p.outFloat = true
            val o = p.configure(AudioProcessor.AudioFormat(fs, 2, enc)); p.flush()
            val bps = when (enc) { 4 -> 4; 21 -> 3; 22 -> 4; else -> 2 }
            val out = ArrayList<Double>()
            var i = 0
            while (i < n) {
                val m = min(1024, n - i)
                val b = ByteBuffer.allocateDirect(m * 2 * bps).order(ByteOrder.nativeOrder())
                for (k in 0 until m) { val v = amp * sin(2 * PI * f * (i + k) / fs)
                    repeat(2) { when (enc) { 4 -> b.putFloat(v.toFloat()); 22 -> b.putInt((v * 2147483647.0).toInt()); 21 -> { val x = (v * 8388607.0).toInt(); b.put((x and 0xFF).toByte()); b.put(((x shr 8) and 0xFF).toByte()); b.put(((x shr 16) and 0xFF).toByte()) }; else -> b.putShort((v * 32767).toInt().toShort()) } } }
                b.flip(); p.queueInput(b); val ob = p.output; ob.order(ByteOrder.nativeOrder()); while (ob.remaining() >= 8) { out.add(ob.getFloat().toDouble()); ob.getFloat() }
                i += m
            }
            p.queueEndOfStream(); val ob = p.output; ob.order(ByteOrder.nativeOrder()); while (ob.remaining() >= 8) { out.add(ob.getFloat().toDouble()); ob.getFloat() }
            return out.toDoubleArray()
        }
        for (enc in listOf(4, 22, 21, 2)) {
            val p = DspAudioProcessor(); p.stereoWidth = 1f; p.spatial3DAmount = 0f; p.crystalizerAmount = 0f; p.bassBoostAmount = 0f
            val o = runF(p, enc, 0.5, 1000.0)
            val g = db(amp(o, 1000.0, 20000) / 0.5)
            println("FLOAT enc=$enc frames=${o.size} ganancia=${"%.2f".format(g)} dB pico=${"%.3f".format(o.maxOf { abs(it) })} estado=${DspMeter.state}")
            assertTrue(abs(g) < 0.3)
        }
        // senal de 24 bit muy baja (-100 dBFS) no se pierde en float (en 16 bit seria ruido de cuantizacion)
        val p = DspAudioProcessor(); p.stereoWidth = 1f; p.spatial3DAmount = 0f; p.crystalizerAmount = 0f; p.bassBoostAmount = 0f
        val o = runF(p, 4, 1e-5, 1000.0)
        val g = db(amp(o, 1000.0, 20000) / 1e-5)
        println("FLOAT senal -100 dBFS: ganancia=${"%.2f".format(g)} dB (en 16 bit no se podria)")
        assertTrue(abs(g) < 0.5)
        // ReplayGain: -6 dB
        val q = DspAudioProcessor(); q.stereoWidth = 1f; q.spatial3DAmount = 0f; q.crystalizerAmount = 0f; q.bassBoostAmount = 0f; q.rgDb = -6f
        val o2 = runF(q, 4, 0.5, 1000.0)
        println("RG -6 dB: ganancia=${"%.2f".format(db(amp(o2, 1000.0, 20000) / 0.5))} dB")
        assertTrue(abs(db(amp(o2, 1000.0, 20000) / 0.5) + 6) < 0.3)
        // limitador en float con senal caliente
        val h = DspAudioProcessor(); h.bassBoostAmount = 1f; h.crystalizerAmount = 1f; h.bandGainsDb = floatArrayOf(12f, 6f, 0f, 0f, 6f)
        val o3 = runF(h, 4, 0.999, 80.0)
        println("FLOAT hot pico=${"%.4f".format(o3.maxOf { abs(it) })}")
        assertTrue(o3.maxOf { abs(it) } <= 1.0)
    }
}

class BpTest {
    @org.junit.Test fun convertExact() {
        // 24 bit -> float -> 24 bit empaquetado debe ser exacto
        val vals = intArrayOf(0, 1, -1, 8388607, -8388608, 123456, -654321)
        val bb = java.nio.ByteBuffer.allocate(vals.size * 2 * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (v in vals) { bb.putFloat(v / 8388608f); bb.putFloat(v / 8388608f) }
        bb.flip()
        val o = BP.convert(bb, 4, 2, 21)
        var ok = true
        for (v in vals) for (c in 0..1) {
            val b0 = o.get().toInt() and 0xff; val b1 = o.get().toInt() and 0xff; val b2 = o.get().toInt()
            val r = (b2 shl 16) or (b1 shl 8) or b0
            if (r != v) { ok = false; println("MISMATCH24 $v -> $r") }
        }
        println("BP24_EXACT=$ok")
        org.junit.Assert.assertTrue(ok)
        // 16 bit
        val s = java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN); s.putShort(-32768); s.putShort(32767); s.putShort(5); s.putShort(-5); s.flip()
        val o32 = BP.convert(s, 2, 2, 22)
        val a = o32.int; val b = o32.int
        println("BP16to32=" + a + "," + b)
        org.junit.Assert.assertEquals(-32768 shl 16, a); org.junit.Assert.assertEquals(32767 shl 16, b)
    }
}
