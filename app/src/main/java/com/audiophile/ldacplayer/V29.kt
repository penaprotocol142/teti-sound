package com.audiophile.ldacplayer

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.*

/** 29.0: EQ parametrico, crossfeed y ajuste automatico por pista. Claves nuevas, sin tocar las anteriores. */
object V29 {
    val TYPES = listOf("Pico", "Shelf grave", "Shelf agudo")
    val DEF_F = floatArrayOf(60f, 120f, 250f, 500f, 1000f, 2500f, 6000f, 12000f)
    fun read(prefs: SharedPreferences): FloatArray = Peq.read(prefs)
    fun sync(prefs: SharedPreferences, p: DspAudioProcessor) {
        p.peqP = read(prefs)
        p.peqOn = sB(prefs, "peq_on", false)
        p.peqPre = sF(prefs, "peq_pre", 0f).coerceIn(-24f, 24f)
        p.peqAuto = sB(prefs, "peq_apre", true)
        p.crossfeed = sF(prefs, "cf_amt", 0f).coerceIn(0f, 1f)
        p.monoOn = sB(prefs, "mono_on", false)
        p.balance = sF(prefs, "bal", 0f).coerceIn(-1f, 1f)
        val m = sI(prefs, "auto_mode", 0).coerceIn(0, 2)
        if (m != p.autoMode) p.resetAuto()
        p.autoMode = m
    }
    fun fToPos(f: Float) = (ln(f / 20f) / ln(1000f)).coerceIn(0f, 1f)
    fun posToF(x: Float): Float { val v = 20f * 1000f.pow(x); return (if (v < 1000f) (v / 5f).roundToInt() * 5f else (v / 50f).roundToInt() * 50f).coerceIn(20f, 20000f) }
}

@Composable
fun Peq29(prefs: SharedPreferences) {
    var on by remember { mutableStateOf(sB(prefs, "peq_on", false)) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(Icons.Rounded.Tune, "EQ paramétrico (8 bandas)")
        HelpI(Icons.Rounded.Info, "Cada banda tiene tipo, frecuencia, Q y ganancia. Va después del ecualizador gráfico. Apagado por defecto.")
        SwitchRowI(Icons.Rounded.PowerSettingsNew, "Activar paramétrico", "Apagarlo no borra tus valores", on) { on = it; prefs.edit().putBoolean("peq_on", it).apply() }
        if (on) {
            for (i in 0..7) {
                var t by remember { mutableStateOf(sI(prefs, "peq_${i}_t", 0).coerceIn(0, 2)) }
                var f by remember { mutableStateOf(sF(prefs, "peq_${i}_f", V29.DEF_F[i]).coerceIn(20f, 20000f)) }
                var q by remember { mutableStateOf(sF(prefs, "peq_${i}_q", 1f).coerceIn(0.2f, 10f)) }
                var g by remember { mutableStateOf(sF(prefs, "peq_${i}_g", 0f).coerceIn(-12f, 12f)) }
                Text("Banda ${i + 1}: ${V29.TYPES[t]}, ${f.roundToInt()} Hz, Q ${String.format("%.1f", q)}, ${String.format("%+.1f", g)} dB", style = MaterialTheme.typography.titleSmall)
                StyleChipSection("Tipo", V29.TYPES, t) { t = it; prefs.edit().putInt("peq_${i}_t", it).apply() }
                HelpI(Icons.Rounded.Category, "Pico: sube o baja una zona alrededor de la frecuencia. Shelf grave: mueve todo lo que está por debajo. Shelf agudo: mueve todo lo que está por encima.")
                HelpI(Icons.Rounded.GraphicEq, "Frecuencia: dónde actúa la banda. Graves abajo, agudos arriba.")
                Slider(value = V29.fToPos(f), onValueChange = { f = V29.posToF(it); prefs.edit().putFloat("peq_${i}_f", f).apply() })
                HelpI(Icons.Rounded.Straighten, "Q: qué tan angosta es la banda. Q alto = estrecha y precisa. Q bajo = ancha y suave. En shelf casi no cambia nada.")
                Slider(value = q, onValueChange = { q = (it * 10f).roundToInt() / 10f; prefs.edit().putFloat("peq_${i}_q", q).apply() }, valueRange = 0.2f..10f)
                HelpI(Icons.Rounded.VolumeUp, "Ganancia: cuánto sube (+) o baja (−) esa zona, de −12 a +12 dB.")
                Slider(value = g, onValueChange = { g = (it * 10f).roundToInt() / 10f; prefs.edit().putFloat("peq_${i}_g", g).apply() }, valueRange = -12f..12f)
            }
            TextButton(onClick = { val e = prefs.edit(); for (i in 0..7) e.putFloat("peq_${i}_g", 0f); e.apply() }) { Text("Poner todas las ganancias en 0 (reabre la pantalla para verlo)") }
            HelpI(Icons.Rounded.RestartAlt, "Este reinicio solo toca las ganancias del paramétrico. No toca el EQ gráfico ni el sonido 3D.")
        }
    }
}

@Composable
fun Cf29(prefs: SharedPreferences) {
    var cf by remember { mutableStateOf(sF(prefs, "cf_amt", 0f)) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(Icons.Rounded.Headphones, "Audífonos")
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Text("Crossfeed  (${(cf * 100).toInt()}%)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); TetiInfo("crossfeed") }
        HelpI(Icons.Rounded.Headphones, "Mezcla un poco del canal opuesto, filtrado en graves, para que con audífonos el sonido no quede pegado a cada oído. Es simple: sin retardo entre oídos. 0% = apagado.")
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Spacer(Modifier.weight(1f)); StepBar({ cf = (cf - 0.05f).coerceIn(0f, 1f); cf = (cf * 20f).roundToInt() / 20f; prefs.edit().putFloat("cf_amt", cf).apply() }, { cf = 0f; prefs.edit().putFloat("cf_amt", 0f).apply() }, { cf = (cf + 0.05f).coerceIn(0f, 1f); cf = (cf * 20f).roundToInt() / 20f; prefs.edit().putFloat("cf_amt", cf).apply() }) }
        Slider(value = cf, onValueChange = { cf = (it * 20f).roundToInt() / 20f; prefs.edit().putFloat("cf_amt", cf).apply() })
        AudioTools(prefs)
    }
}

@Composable
fun Auto29(prefs: SharedPreferences) {
    var am by remember { mutableStateOf(sI(prefs, "auto_mode", 0).coerceIn(0, 2)) }
    var sug by remember { mutableStateOf("") }
    LaunchedEffect(am) { while (true) { sug = if (am == 0) "" else if (DspMeter.autoReady) "Sugerencia para esta pista: graves " + String.format("%+.1f", DspMeter.autoSugLow) + " dB, agudos " + String.format("%+.1f", DspMeter.autoSugHigh) + " dB" else "Analizando la pista (necesita unos 8 s de reproducción)..."; delay(700) } }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(Icons.Rounded.AutoFixHigh, "Ajuste automático por pista")
        HelpI(Icons.Rounded.AutoFixHigh, "Mide el balance de graves y agudos mientras suena la pista y propone un ajuste suave (máximo ±3 dB). Los valores de referencia son una estimación mía, no un estándar. Apagado por defecto.")
        StyleChipSection("Modo", listOf("Apagado", "Solo sugerir", "Aplicar solo"), am) { am = it; prefs.edit().putInt("auto_mode", it).apply() }
        HelpI(Icons.Rounded.Lightbulb, "Solo sugerir: te muestra el número y no cambia el sonido. Aplicar solo: lo aplica sin preguntar.")
        if (sug.isNotEmpty()) Text(sug, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Text("Medir con el micrófono: no incluido", style = MaterialTheme.typography.titleSmall)
        HelpI(Icons.Rounded.MicOff, "Un micrófono de teléfono no está calibrado y Android puede procesarlo, así que solo daría una idea muy gruesa. Con audífonos no sirve. No lo agregué para no prometer lo que no puedo comprobar.")
    }
}
