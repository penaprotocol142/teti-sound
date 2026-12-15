package com.audiophile.ldacplayer

import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Biquad en doble precision (forma directa II transpuesta). */
private class Bq {
    var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
    var z1 = 0.0; var z2 = 0.0
    fun set(c: DoubleArray) { b0 = c[0]; b1 = c[1]; b2 = c[2]; a1 = c[3]; a2 = c[4] }
    fun p(x: Double): Double { val y = b0 * x + z1; z1 = b1 * x - a1 * y + z2 + 1e-24; z2 = b2 * x - a2 * y - 1e-24; return y }
    fun reset() { z1 = 0.0; z2 = 0.0 }
}

object Dz {
    private fun norm(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
        doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    fun peaking(fs: Double, f: Double, q: Double, g: Double): DoubleArray {
        val A = 10.0.pow(g / 40); val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q)
        return norm(1 + al * A, -2 * c, 1 - al * A, 1 + al / A, -2 * c, 1 - al / A)
    }
    fun lowShelf(fs: Double, f: Double, g: Double, s: Double): DoubleArray {
        val A = 10.0.pow(g / 40); val w = 2 * PI * f / fs; val c = cos(w)
        val al = sin(w) / 2 * sqrt((A + 1 / A) * (1 / s - 1) + 2); val t = 2 * sqrt(A) * al
        return norm(A * ((A + 1) - (A - 1) * c + t), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - t),
            (A + 1) + (A - 1) * c + t, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - t)
    }
    fun highShelf(fs: Double, f: Double, g: Double, s: Double): DoubleArray {
        val A = 10.0.pow(g / 40); val w = 2 * PI * f / fs; val c = cos(w)
        val al = sin(w) / 2 * sqrt((A + 1 / A) * (1 / s - 1) + 2); val t = 2 * sqrt(A) * al
        return norm(A * ((A + 1) + (A - 1) * c + t), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - t),
            (A + 1) - (A - 1) * c + t, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - t)
    }
    fun lowShelfQ(fs: Double, f: Double, g: Double, q: Double): DoubleArray {
        val A = 10.0.pow(g / 40); val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q); val t = 2 * sqrt(A) * al
        return norm(A * ((A + 1) - (A - 1) * c + t), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - t),
            (A + 1) + (A - 1) * c + t, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - t)
    }
    fun highShelfQ(fs: Double, f: Double, g: Double, q: Double): DoubleArray {
        val A = 10.0.pow(g / 40); val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q); val t = 2 * sqrt(A) * al
        return norm(A * ((A + 1) + (A - 1) * c + t), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - t),
            (A + 1) - (A - 1) * c + t, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - t)
    }
    fun lowPass(fs: Double, f: Double, q: Double): DoubleArray {
        val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q)
        return norm((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al)
    }
    fun bandPass(fs: Double, f: Double, q: Double): DoubleArray {
        val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q)
        return norm(al, 0.0, -al, 1 + al, -2 * c, 1 - al)
    }
    fun highPass(fs: Double, f: Double, q: Double): DoubleArray {
        val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q)
        return norm((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
    }
    /** Magnitud |H| a la frecuencia f. */
    fun notch(fs: Double, f: Double, q: Double): DoubleArray {
        val w = 2 * PI * f / fs; val c = cos(w); val al = sin(w) / (2 * q)
        return norm(1.0, -2 * c, 1.0, 1 + al, -2 * c, 1 - al)
    }
    fun mag(c: DoubleArray, fs: Double, f: Double): Double {
        val w = 2 * PI * f / fs
        val nr = c[0] + c[1] * cos(w) + c[2] * cos(2 * w); val ni = -(c[1] * sin(w) + c[2] * sin(2 * w))
        val dr = 1 + c[3] * cos(w) + c[4] * cos(2 * w); val di = -(c[3] * sin(w) + c[4] * sin(2 * w))
        return sqrt((nr * nr + ni * ni) / (dr * dr + di * di))
    }
}

/** Medidor de salida (lo lee la interfaz). */
object DspMeter {
    @Volatile var inRate = 0
    @Volatile var inEnc = 0
    @Volatile var outFloatNow = false
    @Volatile var state = "Sin datos todavía: reproduce una pista"
    @Volatile var processing = false
    @Volatile var sinkPath = false
    @Volatile var trackEnc = 0
    @Volatile var trackRate = 0
    @Volatile var srcInfo = ""
    @Volatile var peak = 0.0
    @Volatile var gainReductionDb = 0.0
    @Volatile var want = false
    val bands = DoubleArray(16)
    @Volatile var autoSugLow = 0.0
    @Volatile var autoSugHigh = 0.0
    @Volatile var autoReady = false
}

/**
 * Motor DSP 28.1: proceso en doble precision, headroom automatico, graves con armonicos
 * psicoacusticos, cristalizador real (realce de agudos y transitorios), 3D con ensanchado
 * por diafonia inversa, limitador con anticipacion (sin recortar) y dither TPDF a 16 bits.
 */
val EQ20_FREQS = doubleArrayOf(31.0, 44.0, 63.0, 88.0, 125.0, 180.0, 250.0, 355.0, 500.0, 710.0, 1000.0, 1400.0, 2000.0, 2800.0, 4000.0, 5600.0, 8000.0, 11000.0, 14000.0, 18000.0)

fun encName(e: Int) = when (e) { 2 -> "16 bit"; 4 -> "float"; 21 -> "24 bit"; 22 -> "32 bit"; 3 -> "8 bit"; else -> "formato $e" }

class DspAudioProcessor : AudioProcessor {
    companion object { const val REF_LM = 4.0; const val REF_HM = -14.0 }
    @Volatile var stereoWidth = 1.15f
    @Volatile var spatial3DAmount = 0.25f
    @Volatile var crystalizerAmount = 0.2f
    @Volatile var bassBoostAmount = 0.2f
    @Volatile var limiterEnabled = true
    @Volatile var monoOn = false
    @Volatile var balance = 0f
    @Volatile var dspEnabled = true
    @Volatile var bandGainsDb = floatArrayOf(0f, 0f, 0f, 0f, 0f)
    @Volatile var eq10 = false
    @Volatile var bands10 = FloatArray(10)
    @Volatile var outFloat = true
    @Volatile var rgDb = 0f
    @Volatile var eq20 = false
    @Volatile var bands20 = FloatArray(20)
    @Volatile var preampDb = 0f
    @Volatile var deepBass = 0f
    @Volatile var night = false
    @Volatile var harmOn = true
    @Volatile var harmAmt = 0.5f
    /** 29.0: EQ parametrico (8 bandas x [tipo,freq,Q,ganancia]), crossfeed y ajuste automatico por pista. */
    @Volatile var peqOn = false
    @Volatile var peqP = FloatArray(192)
    @Volatile var peqPre = 0f
    @Volatile var peqAuto = true
    @Volatile var crossfeed = 0f
    @Volatile var autoMode = 0
    private var autoLowCur = 0.0; private var autoHighCur = 0.0
    private var anLo = 0.0; private var anMid = 0.0; private var anHi = 0.0; private var anFrames = 0L
    fun resetAuto() { anLo = 0.0; anMid = 0.0; anHi = 0.0; anFrames = 0L; autoLowCur = 0.0; autoHighCur = 0.0; DspMeter.autoReady = false; DspMeter.autoSugLow = 0.0; DspMeter.autoSugHigh = 0.0 }

    private var inFmt = AudioProcessor.AudioFormat.NOT_SET
    private var outFmt = AudioProcessor.AudioFormat.NOT_SET
    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    private class Ch {
        val sub = Bq(); val low = Bq(); val eq = Array(5) { Bq() }; val e10 = Array(10) { Bq() }; val e20 = Array(20) { Bq() }; val deep = Bq()
        val bLp = Bq(); val bHp = Bq(); val bLp2 = Bq(); val bHp2 = Bq(); val bLp3 = Bq()
        val cLp = Bq(); val cShelf = Bq(); val sx = Bq()
        val xHp = Bq()
        val peq = Array(32) { Bq() }; var nPeq = 0; val aLo = Bq(); val aHi = Bq(); val cf = Bq()
        var usePeq = false; var useAuto = false
        var useE10 = false
        var useE20 = false
        var envF = 0.0; var envS = 0.0
        fun reset() {
            sub.reset(); low.reset(); eq.forEach { it.reset() }; e10.forEach { it.reset() }; e20.forEach { it.reset() }; deep.reset(); bLp.reset(); bHp.reset(); bLp2.reset(); bHp2.reset(); bLp3.reset()
            cLp.reset(); cShelf.reset(); sx.reset(); xHp.reset(); peq.forEach { it.reset() }; aLo.reset(); aHi.reset(); cf.reset(); envF = 0.0; envS = 0.0
        }
    }
    private val chs = arrayOf(Ch(), Ch())
    private val sideHp = Bq()
    private val sp = Array(16) { Bq() }
    private val spE = DoubleArray(16)
    private var spDecay = 0.999
    private var dAmt = 0.0
    private var hScale = 1.2
    private var envN = 0.0; private var attN = 0.0; private var relN = 0.0
    private var sd = DoubleArray(1024)

    private var key = ""
    private var pre = 1.0
    private var cAmt = 0.0; private var sAmt = 0.0; private var bAmt = 0.0; private var wid = 1.0
    private var xDelay = 8
    private var fs = 44100.0
    private var attF = 0.0; private var relF = 0.0; private var attS = 0.0; private var relS = 0.0

    // limitador con anticipacion
    private var N = 120
    private var M = 242
    private var aL = DoubleArray(M); private var aR = DoubleArray(M)
    private var gminBuf = DoubleArray(M); private var rBuf = DoubleArray(M)
    private var dq = LongArray(M); private var dqH = 0L; private var dqT = 0L
    private var n = 0L; private var gsum = 0.0; private var genv = 1.0; private var relCoef = 0.0
    private val ceil = 0.97
    private var xl = DoubleArray(1024); private var xr = DoubleArray(1024); private var xi = 0
    private var rng = 0x2545F491L
    private var wasOn = true

    // medidores de ritmo (igual que el motor anterior)
    private var mLp1 = 0.0; private var mLp2 = 0.0
    private var gBass = 0.05; private var gMid = 0.05; private var gTre = 0.05
    private var bassMeter = 0.0; private var midMeter = 0.0; private var trebleMeter = 0.0

    override fun configure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if ((f.encoding != 2 && f.encoding != 4 && f.encoding != 21 && f.encoding != 22) || f.channelCount < 2) {
            inFmt = AudioProcessor.AudioFormat.NOT_SET; outFmt = AudioProcessor.AudioFormat.NOT_SET
            DspMeter.inRate = f.sampleRate; DspMeter.inEnc = f.encoding; DspMeter.processing = false
            DspMeter.state = "SIN EFECTOS: formato no compatible (" + encName(f.encoding) + ", " + f.channelCount + " canal(es)). Solo se procesa estéreo en 16/24/32 bit o float."
            return AudioProcessor.AudioFormat.NOT_SET
        }
        inFmt = f
        outFmt = AudioProcessor.AudioFormat(f.sampleRate, 2, if (outFloat) 4 else 2)
        DspMeter.inRate = f.sampleRate; DspMeter.inEnc = f.encoding; DspMeter.outFloatNow = outFloat; DspMeter.processing = true
        DspMeter.state = "Efectos activos: entrada " + (f.sampleRate / 1000.0) + " kHz " + encName(f.encoding) + " estéreo, proceso en 64 bit, salida " + (if (outFloat) "float 32 bit" else "16 bit")
        fs = max(f.sampleRate.toDouble(), 8000.0)
        N = max(16, (fs * 0.0025).roundToInt()); M = 2 * N + 2
        aL = DoubleArray(M); aR = DoubleArray(M); gminBuf = DoubleArray(M) { 1.0 }; rBuf = DoubleArray(M) { 1.0 }
        dq = LongArray(M)
        relCoef = exp(-1.0 / (0.15 * fs))
        xDelay = max(2, (fs * 0.00028).roundToInt())
        attF = exp(-1.0 / (0.001 * fs)); relF = exp(-1.0 / (0.02 * fs))
        attS = exp(-1.0 / (0.03 * fs)); relS = exp(-1.0 / (0.1 * fs))
        attN = exp(-1.0 / (0.005 * fs)); relN = exp(-1.0 / (0.25 * fs)); spDecay = exp(-1.0 / (0.06 * fs))
        val sf = doubleArrayOf(40.0, 63.0, 100.0, 160.0, 250.0, 400.0, 630.0, 1000.0, 1600.0, 2500.0, 4000.0, 6300.0, 8000.0, 10000.0, 13000.0, 16500.0)
        for (i in 0..15) sp[i].set(Dz.bandPass(fs, min(sf[i], fs * 0.45), 6.0))
        flush(); key = ""
        return outFmt
    }

    override fun isActive() = outFmt != AudioProcessor.AudioFormat.NOT_SET

    private fun update() {
        val bands = bandGainsDb
        val use20 = eq20; val b20 = bands20; val use10 = eq10 && !use20; val b10 = bands10; val pa = preampDb.toDouble().coerceIn(-12.0, 12.0)
        val k = "$stereoWidth|$spatial3DAmount|$crystalizerAmount|$bassBoostAmount|${bands.joinToString(",")}|$fs|$use10|${b10.joinToString(",")}|$use20|${b20.joinToString(",")}|$pa|$deepBass|$harmOn|$harmAmt|$rgDb|$peqOn|${peqP.joinToString(",")}|$peqPre|$peqAuto|$crossfeed|${Math.round(autoLowCur * 10)}|${Math.round(autoHighCur * 10)}"
        if (k == key) return
        key = k
        wid = stereoWidth.toDouble().coerceIn(0.0, 2.5)
        sAmt = spatial3DAmount.toDouble().coerceIn(0.0, 1.0)
        cAmt = crystalizerAmount.toDouble().coerceIn(0.0, 1.0)
        bAmt = bassBoostAmount.toDouble().coerceIn(0.0, 1.0)
        dAmt = deepBass.toDouble().coerceIn(0.0, 1.0)
        val freqs = doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 14000.0)
        val shelf = Dz.lowShelf(fs, 95.0, bAmt * 9.0, 0.8)
        val sub = Dz.highPass(fs, 22.0, 0.707)
        val deepC = Dz.lowShelf(fs, 55.0, dAmt * 6.0, 0.8)
        val f10 = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        val e10C = Array(10) { i -> Dz.peaking(fs, min(f10[i], fs * 0.45), 1.41, (if (i < b10.size) b10[i] else 0f).toDouble().coerceIn(-12.0, 12.0)) }
        val f20 = EQ20_FREQS
        val e20C = Array(20) { i -> Dz.peaking(fs, min(f20[i], fs * 0.45), 2.2, (if (i < b20.size) b20[i] else 0f).toDouble().coerceIn(-12.0, 12.0)) }
        val eqC = Array(5) { i -> Dz.peaking(fs, freqs[i], 1.2, (if (i < bands.size) bands[i] else 0f).toDouble().coerceIn(-12.0, 12.0)) }
        val bLp = Dz.lowPass(fs, 120.0, 0.707); val bLp2 = Dz.lowPass(fs, 120.0, 0.707)
        val bHp = Dz.highPass(fs, 130.0, 0.707)
        val cLp = Dz.lowPass(fs, 2500.0, 0.707)
        val cSh = Dz.highShelf(fs, 6000.0, cAmt * 3.5, 0.7)
        hScale = if (harmOn) 0.4 + 1.6 * harmAmt.toDouble().coerceIn(0.0, 1.0) else 0.0
        val sx = Dz.highPass(fs, 1000.0, 0.707)
        val xh = Dz.highPass(fs, 400.0, 0.707)
        val pp = peqP
        val peqL = ArrayList<DoubleArray>(); val peqR = ArrayList<DoubleArray>()
        if (peqOn) for (i in 0 until 32) {
            val o = 6 * i
            if (o + 5 >= pp.size || pp[o + 5] < 0.5f) continue
            val t = pp[o].toInt(); val ch = pp[o + 4].toInt()
            val f = pp[o + 1].toDouble().coerceIn(20.0, 20000.0).let { min(it, fs * 0.45) }
            val q = pp[o + 2].toDouble().coerceIn(0.1, 12.0)
            val g = pp[o + 3].toDouble().coerceIn(-15.0, 15.0)
            if (t <= 2 && abs(g) < 0.05) continue
            val co = when (t) { 1 -> Dz.lowShelfQ(fs, f, g, q); 2 -> Dz.highShelfQ(fs, f, g, q); 3 -> Dz.lowPass(fs, f, q); 4 -> Dz.highPass(fs, f, q); 5 -> Dz.bandPass(fs, f, q); 6 -> Dz.notch(fs, f, q); else -> Dz.peaking(fs, f, q, g) }
            if (ch != 2) peqL.add(co)
            if (ch != 1) peqR.add(co)
        }
        val aL0 = autoLowCur.coerceIn(-3.0, 3.0); val aH0 = autoHighCur.coerceIn(-3.0, 3.0)
        val aLoC = Dz.lowShelf(fs, 150.0, aL0, 0.8); val aHiC = Dz.highShelf(fs, 6000.0, aH0, 0.7)
        val cfC = Dz.lowPass(fs, 700.0, 0.6)
        val useAutoNow = autoMode == 2 && (abs(aL0) > 0.05 || abs(aH0) > 0.05)
        for (c in chs) {
            val pl = if (c === chs[0]) peqL else peqR
            c.usePeq = pl.isNotEmpty(); c.useAuto = useAutoNow
            if (c.nPeq != pl.size) { c.nPeq = pl.size; c.peq.forEach { it.reset() } }
            for (i in pl.indices) c.peq[i].set(pl[i]); c.aLo.set(aLoC); c.aHi.set(aHiC); c.cf.set(cfC)
            c.sub.set(sub); c.low.set(shelf); c.deep.set(deepC); for (i in 0..4) c.eq[i].set(eqC[i]); for (i in 0..9) c.e10[i].set(e10C[i]); for (i in 0..19) c.e20[i].set(e20C[i])
            c.useE10 = use10; c.useE20 = use20
            c.bLp.set(bLp); c.bLp2.set(bLp2); c.bHp.set(bHp); c.bHp2.set(bHp); c.bLp3.set(Dz.lowPass(fs, 420.0, 0.707)); c.cLp.set(cLp); c.cShelf.set(cSh); c.sx.set(sx); c.xHp.set(xh)
        }
        sideHp.set(sx)
        // headroom automatico segun la respuesta combinada (EQ + graves)
        var maxDb = 0.0
        var f = 20.0
        while (f < min(20000.0, fs * 0.45)) {
            var m = Dz.mag(shelf, fs, f) * Dz.mag(deepC, fs, f)
            if (use20) { for (i in 0..19) m *= Dz.mag(e20C[i], fs, f) } else if (use10) { for (i in 0..9) m *= Dz.mag(e10C[i], fs, f) } else { for (i in 0..4) m *= Dz.mag(eqC[i], fs, f) }
            m *= Dz.mag(cSh, fs, f)
            if (peqOn) { var ml = 1.0; var mr = 1.0; for (co in peqL) ml *= Dz.mag(co, fs, f); for (co in peqR) mr *= Dz.mag(co, fs, f); m *= max(ml, mr) }
            if (useAutoNow) { m *= Dz.mag(aLoC, fs, f) * Dz.mag(aHiC, fs, f) }
            maxDb = max(maxDb, 20 * log10(m)); f *= 1.07
        }
        val h = (maxDb * (if (peqOn && peqAuto) 1.0 else 0.6) + cAmt * 2.0 + sAmt * 2.5 + bAmt * 1.5 + dAmt * 1.0).coerceIn(0.0, 14.0)
        pre = 10.0.pow((-h + pa + peqPre.toDouble().coerceIn(-24.0, 24.0) + rgDb.toDouble().coerceIn(-24.0, 12.0)) / 20)
    }

    private fun nextNoise(): Double { // TPDF en LSB
        rng = rng xor (rng shl 13) and 0xFFFFFFFFL; rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5) and 0xFFFFFFFFL
        val a = (rng and 0xFFFF).toDouble() / 65536.0
        val b = ((rng ushr 16) and 0xFFFF).toDouble() / 65536.0
        return a - b
    }

    /** Procesa un cuadro (l, r en [-1,1]) hasta antes del limitador. Devuelve en o0/o1. */
    private var o0 = 0.0; private var o1 = 0.0
    private var cfOn = false
    private fun chain(l: Double, r: Double) {
        val v = DoubleArray(2)
        v[0] = l; v[1] = r
        for (ci in 0..1) {
            val c = chs[ci]
            var x = v[ci] * pre
            if (bAmt > 0.001 || dAmt > 0.001) x = c.sub.p(x)
            x = c.low.p(x)
            if (dAmt > 0.001) x = c.deep.p(x)
            if (c.useE20) { for (i in 0..19) x = c.e20[i].p(x) } else if (c.useE10) { for (i in 0..9) x = c.e10[i].p(x) } else { for (i in 0..4) x = c.eq[i].p(x) }
            if (c.usePeq) { for (i in 0 until c.nPeq) x = c.peq[i].p(x) }
            if (c.useAuto) { x = c.aHi.p(c.aLo.p(x)) }
            if (bAmt > 0.001 || dAmt > 0.001) {
                val lo = c.bLp2.p(c.bLp.p(x))
                val sat = tanh(6.0 * lo)
                x += c.bLp3.p(c.bHp2.p(c.bHp.p(sat))) * (bAmt * 0.09 + dAmt * 0.07) * hScale
            }
            if (cAmt > 0.001) {
                x = c.cShelf.p(x)
                val lo = c.cLp.p(x); val hp = x - lo; val a = abs(hp)
                c.envF = if (a > c.envF) a + (c.envF - a) * attF else a + (c.envF - a) * relF
                c.envS = if (a > c.envS) a + (c.envS - a) * attS else a + (c.envS - a) * relS
                val tr = ((c.envF / (c.envS + 1e-5)) - 1.0).coerceIn(0.0, 2.0)
                val em = hp * cAmt * (0.45 + 0.55 * tr)
                x += 0.25 * tanh(em / 0.25)
            }
            v[ci] = x
        }
        var L = v[0]; var R = v[1]
        val m = (L + R) * 0.5; var s = (L - R) * 0.5 * wid
        if (sAmt > 0.001) {
            sd[xi] = s
            s += sd[(xi - 6 * xDelay + sd.size) % sd.size] * sAmt * 0.3
            s += sideHp.p(s) * sAmt * 1.4
            xl[xi] = chs[0].xHp.p(L); xr[xi] = chs[1].xHp.p(R)
            val di = (xi - xDelay + xl.size) % xl.size
            val g = sAmt * 0.6
            val lOut = m + s - g * xr[di]
            val rOut = m - s - g * xl[di]
            xi = (xi + 1) % xl.size
            L = lOut; R = rOut
        } else { L = m + s; R = m - s }
        if (cfOn) {
            val g = crossfeed.toDouble().coerceIn(0.0, 1.0) * 0.4
            val lpl = chs[0].cf.p(L); val lpr = chs[1].cf.p(R)
            L = (L + g * lpr) / (1 + g); R = (R + g * lpl) / (1 + g)
        }
        if (monoOn) { val mm = (L + R) * 0.5; L = mm; R = mm }
        val bb = balance.toDouble(); if (bb > 0.001) L *= (1.0 - bb) else if (bb < -0.001) R *= (1.0 + bb)
        o0 = L; o1 = R
        if (night) {
            val pk = max(abs(o0), abs(o1))
            envN = if (pk > envN) pk + (envN - pk) * attN else pk + (envN - pk) * relN
            val thr = 0.04
            val g = if (envN > thr) (thr * (envN / thr).pow(1.0 / 3.5)) / envN else 1.0
            o0 *= g * 2.2; o1 *= g * 2.2
        }
    }

    private fun emitFrame(l: Double, r: Double, out: ByteBuffer) {
        if (!limiterEnabled) { chain(l, r) } else chain(l, r)
        val idx = (n % M).toInt()
        aL[idx] = o0; aR[idx] = o1
        val req = if (limiterEnabled) { val pk = max(abs(o0), abs(o1)); if (pk > ceil) ceil / pk else 1.0 } else 1.0
        rBuf[idx] = req
        while (dqT > dqH && rBuf[(dq[((dqT - 1) % M).toInt()] % M).toInt()] >= req) dqT--
        dq[(dqT % M).toInt()] = n; dqT++
        val k = n - (N - 1)
        while (dq[(dqH % M).toInt()] < k) dqH++
        val gm = rBuf[(dq[(dqH % M).toInt()] % M).toInt()]
        val ki = (((k % M) + M) % M).toInt()
        val old = gminBuf[((((k - N) % M) + M) % M).toInt()]
        gminBuf[ki] = gm
        gsum += gm - old
        val gbox = gsum / N
        genv = min(gbox, 1.0 - (1.0 - genv) * relCoef)
        if (genv > gbox) genv = gbox
        val ko = (((k % M) + M) % M).toInt()
        var y0 = (if (k >= 0) aL[ko] else 0.0) * genv
        var y1 = (if (k >= 0) aR[ko] else 0.0) * genv
        if (outFmt.encoding == 4) {
            out.putFloat(y0.coerceIn(-1.0, 1.0).toFloat()); out.putFloat(y1.coerceIn(-1.0, 1.0).toFloat())
        } else {
            y0 = (y0 * 32768.0 + nextNoise()).coerceIn(-32768.0, 32767.0)
            y1 = (y1 * 32768.0 + nextNoise()).coerceIn(-32768.0, 32767.0)
            out.putShort(y0.roundToInt().toShort()); out.putShort(y1.roundToInt().toShort())
        }
        n++
    }

    private fun rd24(b: ByteBuffer): Double {
        val b0 = b.get().toInt() and 0xFF; val b1 = b.get().toInt() and 0xFF; val b2 = b.get().toInt()
        return ((b2 shl 16) or (b1 shl 8) or b0) / 8388608.0
    }

    override fun queueInput(input: ByteBuffer) {
        if (!isActive() || !input.hasRemaining()) return
        update()
        cfOn = crossfeed > 0.01f
        val on = dspEnabled
        if (on && !wasOn) resetState()
        wasOn = on
        val ch = inFmt.channelCount
        val ie = inFmt.encoding
        val inF = ie == 4
        val outF = outFmt.encoding == 4
        val bps = when (ie) { 4 -> 4; 21 -> 3; 22 -> 4; else -> 2 }
        val frames = input.remaining() / (ch * bps)
        val need = frames * (if (outF) 8 else 4)
        if (buffer.capacity() < need) buffer = ByteBuffer.allocateDirect(need).order(ByteOrder.nativeOrder()) else buffer.clear()
        val b = input.order(ByteOrder.nativeOrder())
        val e1 = exp(-1005.3096491487338 / fs); val e2 = exp(-15707.963267948966 / fs)
        val c1 = 1.0 - e1; val c2 = 1.0 - e2
        // El medidor de ritmo se calcula en ventanas de ~20 ms dentro del bloque, con la caida medida
        // en segundos. Antes la caida era "por bloque": con FLAC (bloques de 4096 muestras) el medidor
        // caia 3-4 veces mas despacio que con MP3 (1152) y se veia lento y desfasado.
        val winFrames = max(1, (fs * 0.020).roundToInt())
        var wN = 0; var pbW = 0.0; var pmW = 0.0; var ptW = 0.0
        val anOn = autoMode > 0; val anK = 1.0 / (6.0 * fs)
        for (i in 0 until frames) {
            val l: Double; val r: Double
            if (inF) { l = b.getFloat().toDouble(); r = b.getFloat().toDouble(); for (j in 2 until ch) b.getFloat() }
            else if (ie == 21) {
                l = rd24(b); r = rd24(b); for (j in 2 until ch) rd24(b)
            } else if (ie == 22) { l = b.getInt() / 2147483648.0; r = b.getInt() / 2147483648.0; for (j in 2 until ch) b.getInt() }
            else { l = b.getShort() / 32768.0; r = b.getShort() / 32768.0; for (j in 2 until ch) b.getShort() }
            val mono = (l + r) * 0.5
            mLp1 += (mono - mLp1) * c1; mLp2 += (mono - mLp2) * c2
            if (DspMeter.want) { for (bi in 0..15) { val y = abs(sp[bi].p(mono)); spE[bi] = if (y > spE[bi]) y else spE[bi] * spDecay } }
            if (anOn) { val kk = anK; anLo += (mLp1 * mLp1 - anLo) * kk; val md = mLp2 - mLp1; anMid += (md * md - anMid) * kk; val hh = mono - mLp2; anHi += (hh * hh - anHi) * kk }
            pbW = max(pbW, abs(mLp1)); pmW = max(pmW, abs(mLp2 - mLp1)); ptW = max(ptW, abs(mono - mLp2))
            wN++
            if (wN >= winFrames) { rhythmStep(pbW, pmW, ptW, wN / fs); pbW = 0.0; pmW = 0.0; ptW = 0.0; wN = 0 }
            if (!on) {
                var bl = l; var br = r
                if (monoOn) { val mm = (l + r) * 0.5; bl = mm; br = mm }
                val bb = balance.toDouble(); if (bb > 0.001) bl *= (1.0 - bb) else if (bb < -0.001) br *= (1.0 + bb)
                if (outF) { buffer.putFloat(bl.toFloat()); buffer.putFloat(br.toFloat()) }
                else { buffer.putShort((bl * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort()); buffer.putShort((br * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort()) }
            } else emitFrame(l, r, buffer)
        }
        while (b.hasRemaining()) b.get()
        if (DspMeter.want) for (bi in 0..15) DspMeter.bands[bi] = ((20 * log10(max(spE[bi] * 2.0, 1e-7)) + 60.0) / 60.0).coerceIn(0.0, 1.0)
        if (wN > 0) rhythmStep(pbW, pmW, ptW, wN / fs)
        buffer.flip()
        var pk = 0.0
        if (on) {
            val bp = buffer.duplicate().order(ByteOrder.nativeOrder())
            if (outF) { while (bp.remaining() >= 4) pk = max(pk, abs(bp.getFloat().toDouble())) }
            else { while (bp.remaining() >= 2) pk = max(pk, abs(bp.getShort().toDouble()) / 32768.0) }
        }
        if (anOn) {
            anFrames += frames
            if (anFrames > fs * 8 && anMid > 1e-9) {
                val lm = 10 * log10(max(anLo, 1e-12) / anMid); val hm = 10 * log10(max(anHi, 1e-12) / anMid)
                val sl = (-(lm - REF_LM) * 0.5).coerceIn(-3.0, 3.0); val sh = (-(hm - REF_HM) * 0.5).coerceIn(-3.0, 3.0)
                DspMeter.autoSugLow = sl; DspMeter.autoSugHigh = sh; DspMeter.autoReady = true
                if (autoMode == 2) {
                    autoLowCur += (sl - autoLowCur).coerceIn(-0.05, 0.05); autoHighCur += (sh - autoHighCur).coerceIn(-0.05, 0.05)
                }
            }
        }
        if (autoMode != 2 && (autoLowCur != 0.0 || autoHighCur != 0.0)) { autoLowCur = 0.0; autoHighCur = 0.0 }
        DspMeter.peak = max(pk, DspMeter.peak * 0.85)
        DspMeter.gainReductionDb = if (on) -20 * log10(max(genv, 1e-6)) else 0.0
    }

    /** Un paso del medidor de ritmo. La caida se mide en segundos, no por bloque, para que el efecto
     *  responda igual con MP3 (bloques de ~26 ms) que con FLAC (bloques de ~93 ms). */
    private fun rhythmStep(pb: Double, pm: Double, pt: Double, dt: Double) {
        if (dt <= 0.0) return
        val dec = exp(-dt / 0.117)   // la misma caida que el 0.8 por bloque de 26 ms a 44.1 kHz
        val decG = exp(-dt / 52.0)   // seguimiento lento del nivel, tambien en segundos
        gBass = max(pb, max(gBass * decG, 0.02))
        gMid = max(pm, max(gMid * decG, 0.02))
        gTre = max(pt, max(gTre * decG, 0.01))
        bassMeter = max((pb / gBass).coerceIn(0.0, 1.0), bassMeter * dec)
        midMeter = max((pm / gMid).coerceIn(0.0, 1.0), midMeter * dec)
        trebleMeter = max((pt / gTre).coerceIn(0.0, 1.0), trebleMeter * dec)
        LegacyBridge.rhythm(bassMeter.toFloat(), midMeter.toFloat(), trebleMeter.toFloat())
    }

    override fun queueEndOfStream() {
        inputEnded = true
        if (isActive() && dspEnabled && n > 0) {
            val tail = N - 1
            val bb = ByteBuffer.allocateDirect(tail * (if (outFmt.encoding == 4) 8 else 4)).order(ByteOrder.nativeOrder())
            for (i in 0 until tail) emitFrame(0.0, 0.0, bb)
            bb.flip()
            buffer = bb
        }
    }

    override fun getOutput(): ByteBuffer { val o = buffer; buffer = AudioProcessor.EMPTY_BUFFER; return o }
    override fun isEnded() = inputEnded && buffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        buffer = AudioProcessor.EMPTY_BUFFER; inputEnded = false
        resetState()
    }

    /** Limpia filtros y limitador SIN tocar el buffer de salida (se usa en pleno queueInput). */
    private fun resetState() {
        chs.forEach { it.reset() }; sideHp.reset(); envN = 0.0; java.util.Arrays.fill(sd, 0.0); sp.forEach { it.reset() }; java.util.Arrays.fill(spE, 0.0)
        java.util.Arrays.fill(aL, 0.0); java.util.Arrays.fill(aR, 0.0)
        java.util.Arrays.fill(gminBuf, 1.0); java.util.Arrays.fill(rBuf, 1.0)
        dqH = 0; dqT = 0; n = 0; gsum = N.toDouble(); genv = 1.0
        java.util.Arrays.fill(xl, 0.0); java.util.Arrays.fill(xr, 0.0); xi = 0
        bassMeter = 0.0; midMeter = 0.0; trebleMeter = 0.0
    }

    override fun reset() { flush(); inFmt = AudioProcessor.AudioFormat.NOT_SET; outFmt = AudioProcessor.AudioFormat.NOT_SET; key = "" }
}
