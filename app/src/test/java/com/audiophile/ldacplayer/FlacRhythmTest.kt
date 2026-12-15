package com.audiophile.ldacplayer

import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El medidor de barras tiene que responder a la misma velocidad con MP3 y con FLAC.
 * La diferencia entre los dos no es el sonido: es el tamaño del bloque que entrega el decodificador.
 * MP3 entrega tramas de 1152 muestras (~26 ms a 44.1 kHz); FLAC entrega bloques de 4096 (~93 ms).
 * Aqui se pasa el MISMO audio por el procesador en bloques de 1152 y de 4096 y se compara el medidor.
 */
class FlacRhythmTest {
    private val fs = 44100

    /** 2 s de bombo a 120 BPM: un golpe cada 500 ms. */
    private fun kicks(): DoubleArray {
        val n = fs * 2
        val out = DoubleArray(n)
        var t = 0.0
        while (t < 2.0) {
            val start = (t * fs).toInt()
            val len = (fs * 0.25).toInt()
            for (i in 0 until len) {
                if (start + i >= n) break
                val x = i.toDouble() / fs
                out[start + i] += 0.9 * exp(-x / 0.045) * sin(2 * PI * 55.0 * x)
            }
            t += 0.5
        }
        return out
    }

    /** Devuelve el medidor de graves muestreado cada 50 ms, que es lo que ve la pantalla. */
    private fun meter(block: Int, pcm: DoubleArray): DoubleArray {
        val p = DspAudioProcessor().also { it.outFloat = false }
        p.configure(AudioProcessor.AudioFormat(fs, 2, 2))
        p.flush()
        val out = ArrayList<Double>()
        var i = 0
        var next = 0.0
        while (i < pcm.size) {
            val n = min(block, pcm.size - i)
            val b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
            for (k in 0 until n) {
                val v = (pcm[i + k] * 32768).roundToInt().coerceIn(-32768, 32767).toShort()
                b.putShort(v); b.putShort(v)
            }
            b.flip()
            p.queueInput(b)
            val tEnd = (i + n).toDouble() / fs
            while (next < tEnd) { out.add(DspBridge.rhythmEnergy.bass.toDouble()); next += 0.05 }
            i += n
        }
        return out.toDoubleArray()
    }

    /** Milisegundos que tarda el medidor en bajar de 0.5 despues del golpe que cae en 0.5 s. */
    private fun caida(v: DoubleArray): Int {
        var k = 11
        while (k < v.size && v[k] > 0.5) k++
        return k * 50
    }

    @Test
    fun mp3YFlacRespondenIgual() {
        val pcm = kicks()
        val mp3 = meter(1152, pcm)   // lo que entrega el decodificador de MP3
        val flac = meter(4096, pcm)  // lo que entrega el decodificador de FLAC
        println("t(ms)   MP3    FLAC")
        for (k in 0 until min(mp3.size, flac.size)) println(String.format("%5d  %.2f   %.2f", k * 50, mp3[k], flac[k]))
        val a = caida(mp3)
        val b = caida(flac)
        println("caida tras el golpe: MP3=${a}ms  FLAC=${b}ms")
        assertTrue("el medidor va a otra velocidad: MP3 tarda ${a}ms y FLAC ${b}ms", abs(a - b) <= 60)
    }
}
