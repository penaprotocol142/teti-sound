package com.audiophile.ldacplayer

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class DspState(
    enabled: Boolean, limiter: Boolean, width: Float, spatial: Float, crystal: Float, bass: Float, eq: List<Float>, preset: String,
    eq10On: Boolean = false, eq10v: List<Float> = List(10) { 0f }, preamp: Float = 0f,
    eqOn: Boolean = true, preampOn: Boolean = true, d3On: Boolean = true, deep: Float = 0f, night: Boolean = false, profiles: Boolean = false,
    crystalOn: Boolean = true, bassOn: Boolean = true, harmOn: Boolean = true, deepOn: Boolean = true, harm: Float = 0.5f,
    eq20On: Boolean = false, eq20v: List<Float> = List(20) { 0f }
) {
    var eq20 by mutableStateOf(eq20On)
    val e20 = mutableStateListOf<Float>().also { it.addAll(eq20v) }
    var enabled by mutableStateOf(enabled)
    var limiter by mutableStateOf(limiter)
    var width by mutableStateOf(width)
    var spatial by mutableStateOf(spatial)
    var crystal by mutableStateOf(crystal)
    var bass by mutableStateOf(bass)
    val eq = mutableStateListOf<Float>().also { it.addAll(eq) }
    var preset by mutableStateOf(preset)
    var eq10 by mutableStateOf(eq10On)
    val e10 = mutableStateListOf<Float>().also { it.addAll(eq10v) }
    var preamp by mutableStateOf(preamp)
    var bypass by mutableStateOf(false)
    var eqOn by mutableStateOf(eqOn)
    var preampOn by mutableStateOf(preampOn)
    var d3On by mutableStateOf(d3On)
    var deep by mutableStateOf(deep)
    var night by mutableStateOf(night)
    var profiles by mutableStateOf(profiles)
    var route by mutableStateOf(0)
    var crystalOn by mutableStateOf(crystalOn)
    var bassOn by mutableStateOf(bassOn)
    var harmOn by mutableStateOf(harmOn)
    var deepOn by mutableStateOf(deepOn)
    var harm by mutableStateOf(harm)
}

val dspPresets = listOf(
    DspPreset("Plano Estudio", 1.0f, 0f, 0f, 0f, floatArrayOf(0f, 0f, 0f, 0f, 0f)),
    DspPreset("Aire 3D", 1.35f, 0.45f, 0.3f, 0.15f, floatArrayOf(1f, 0f, 0f, 2f, 3f)),
    DspPreset("Sub-Bass Impact", 1.15f, 0.2f, 0.15f, 0.7f, floatArrayOf(5f, 3f, -1f, 0f, 1f)),
    DspPreset("Crystal Vocal", 1.1f, 0.25f, 0.55f, 0.05f, floatArrayOf(-1f, 1f, 3f, 4f, 2f)),
)

class UserPreset(val name: String, val ten: Boolean, val v: List<Float>, val twenty: Boolean = false)

private fun parseUser(raw: String): List<UserPreset> = raw.split("\n").mapNotNull { line ->
    val f = line.split("|")
    try {
        if (f.size >= 3 && (f[1] == "5" || f[1] == "10" || f[1] == "20")) {
            val ten = f[1] == "10"; val tw = f[1] == "20"
            val v = f.drop(2).map { it.toFloat() }
            if (v.size == 5 + (if (tw) 20 else if (ten) 10 else 5)) UserPreset(f[0], ten, v, tw) else null
        } else null
    } catch (e: Throwable) { null }
}

fun loadUserPresets(p: android.content.SharedPreferences?): List<UserPreset> {
    val raw2 = try { p?.getString("eq_user_presets2", null) } catch (e: Throwable) { null }
    if (raw2 != null) return parseUser(raw2)
    // migrar los de 28.0 (nombre|ancho|3D|cristal|graves|5 bandas)
    val raw = try { p?.getString("eq_user_presets", "") ?: "" } catch (e: Throwable) { "" }
    val old = raw.split("\n").mapNotNull { line ->
        val f = line.split("|")
        if (f.size != 10) null else try { val v = f.drop(1).map { it.toFloat() }; UserPreset(f[0], false, v.take(4) + listOf(0f) + v.drop(4)) } catch (e: Throwable) { null }
    }
    if (old.isNotEmpty()) saveUserPresets(p, old)
    return old
}

fun saveUserPresets(p: android.content.SharedPreferences?, l: List<UserPreset>) {
    p?.edit()?.putString("eq_user_presets2", l.joinToString("\n") { it.name.replace("|", " ").replace("\n", " ") + "|" + (if (it.twenty) "20" else if (it.ten) "10" else "5") + "|" + it.v.joinToString("|") })?.apply()
}

fun dspSnap(d: DspState): String = (listOf(d.width, d.spatial, d.crystal, d.bass, d.deep, d.preamp, if (d.eq10) 1f else 0f, if (d.eqOn) 1f else 0f, if (d.preampOn) 1f else 0f, if (d.d3On) 1f else 0f, if (d.night) 1f else 0f) + d.eq.toList() + d.e10.toList() + listOf(d.harm, if (d.crystalOn) 1f else 0f, if (d.bassOn) 1f else 0f, if (d.harmOn) 1f else 0f, if (d.deepOn) 1f else 0f) + listOf(if (d.eq20) 1f else 0f) + d.e20.toList()).joinToString("|")

fun dspLoad(d: DspState, s: String) {
    try {
        val v = s.split("|").map { it.toFloat() }
        if (v.size != 26 && v.size != 31 && v.size != 52) return
        d.width = v[0]; d.spatial = v[1]; d.crystal = v[2]; d.bass = v[3]; d.deep = v[4]; d.preamp = v[5]
        d.eq10 = v[6] > 0.5f; d.eqOn = v[7] > 0.5f; d.preampOn = v[8] > 0.5f; d.d3On = v[9] > 0.5f; d.night = v[10] > 0.5f
        for (i in 0..4) d.eq[i] = v[11 + i]
        for (i in 0..9) d.e10[i] = v[16 + i]
        if (v.size == 31) { d.harm = v[26]; d.crystalOn = v[27] > 0.5f; d.bassOn = v[28] > 0.5f; d.harmOn = v[29] > 0.5f; d.deepOn = v[30] > 0.5f }
        if (v.size == 52) { d.eq20 = v[31] > 0.5f; for (i in 0..19) d.e20[i] = v[32 + i] }
    } catch (t: Throwable) { }
}

fun presetToText(u: UserPreset): String = "TETI-PRESET1;" + u.name.replace(";", " ") + ";" + (if (u.twenty) "20" else if (u.ten) "10" else "5") + ";" + u.v.joinToString(",")

fun presetFromText(t: String): UserPreset? = try {
    val f = t.trim().split(";")
    if (f.size == 4 && f[0] == "TETI-PRESET1") {
        val ten = f[2] == "10"; val tw = f[2] == "20"; val v = f[3].split(",").map { it.toFloat() }
        if (v.size == 5 + (if (tw) 20 else if (ten) 10 else 5) && f[1].isNotBlank()) UserPreset(f[1].take(40), ten, v, tw) else null
    } else null
} catch (t: Throwable) { null }

class TenPreset(val name: String, val b: List<Float>)
val tenPresets = listOf(
    TenPreset("Plano 10", List(10) { 0f }),
    TenPreset("Graves profundos", listOf(6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 1f, 2f)),
    TenPreset("Voz clara", listOf(-2f, -1f, 0f, 1f, 2f, 3f, 3f, 2f, 1f, 0f)),
    TenPreset("Loudness", listOf(5f, 4f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 3f)),
)

private val f10log = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
fun tenTo20(b: List<Float>): List<Float> = EQ20_FREQS.map { f ->
    val x = Math.log(f / 31.0) / Math.log(2.0)
    val lo = Math.floor(x).toInt().coerceIn(0, 8)
    val t = (x - lo).coerceIn(0.0, 1.0)
    (b[lo] + (b[lo + 1] - b[lo]) * t).toFloat()
}
val twentyPresets = tenPresets.map { TenPreset(it.name.replace(" 10", " 20"), tenTo20(it.b)) }

private val f20 = EQ20_FREQS.map { if (it >= 1000) (if (it % 1000 == 0.0) "${(it / 1000).toInt()} kHz" else "${it / 1000} kHz") else "${it.toInt()} Hz" }
private val d20 = listOf(
    "🌋 Sub-grave: se siente más que se oye", "🌋 Sub-grave alto: retumbo del bombo", "🔊 Bajo profundo: bombo", "🔊 Bajo: cuerpo del bajo eléctrico",
    "🥁 Bajo-medio: calidez", "🥁 Cuerpo: plenitud; si sobra se oye turbio", "🎸 Medio-bajo: pesadez de guitarras", "🎸 Medio-bajo alto: si sobra tapa la voz",
    "📻 Medios: cuerpo de la voz", "📻 Medios: sonido nasal si sobra", "🎤 Medios altos: voz al frente", "🎤 Medios altos: instrumentos principales",
    "🗣 Presencia baja: claridad", "🗣 Presencia: inteligibilidad de la voz", "🎯 Ataque: definición de golpes", "🎯 Ataque alto: si sobra se oye duro",
    "🔔 Brillo: platillos", "🔔 Brillo alto: siseo si sobra", "🌬 Aire: apertura", "🌬 Aire extremo: brillo muy fino")

private val f5 = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
private val d5 = listOf("🔊 Bajo profundo: bombo y bajo, se siente en el pecho", "🎸 Cuerpo y calidez; si sobra se oye turbio", "🎤 Medios: voz e instrumentos principales", "✨ Presencia y definición; si sobra se oye duro", "🔔 Aire y brillo fino de platillos")
private val f10 = listOf("31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz")
private val d10 = listOf(
    "🌋 Sub-grave: retumbo, más que oírse se siente",
    "🔊 Bajo profundo: bombo y bajo eléctrico",
    "🥁 Bajo: cuerpo y calidez",
    "🎸 Medio-bajo: pesadez; si sobra se oye turbio",
    "📻 Medios: sonido de caja o nasal si sobra",
    "🎤 Medios altos: voz e instrumentos",
    "🗣 Presencia: claridad de la voz",
    "🎯 Ataque y definición; si sobra se oye duro",
    "🔔 Brillo: platillos y siseo",
    "🌬 Aire: apertura y brillo fino",
)

@Composable
fun EffectsTab(d: DspState) {
    val prefs = LocalPrefs.current
    var users by remember { mutableStateOf(loadUserPresets(prefs)) }
    var saveOpen by remember { mutableStateOf(false) }
    var importOpen by remember { mutableStateOf(false) }
    var wizard by remember { mutableStateOf(-1) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var peak by remember { mutableStateOf(0.0) }
    var gr by remember { mutableStateOf(0.0) }
    var st by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(80); peak = DspMeter.peak; gr = DspMeter.gainReductionDb; st = DspMeter.state } }
    val bands = if (d.eq20) d.e20 else if (d.eq10) d.e10 else d.eq
    val freqs = if (d.eq20) f20 else if (d.eq10) f10 else f5
    val descs = if (d.eq20) d20 else if (d.eq10) d10 else d5
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Efectos de audio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        // comparar con/sin efectos
        Button(onClick = { d.bypass = !d.bypass }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Compare, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            Text(if (d.bypass) "Sonando SIN efectos (toca para volver)" else "Comparar: quitar efectos un momento")
        }
        // estado: aviso si el DSP no esta procesando
        run {
            val warn = !d.enabled || d.bypass || st.startsWith("SIN EFECTOS")
            val txt = when { !d.enabled -> "Motor DSP apagado: el audio suena sin efectos."; d.bypass -> "Comparando: ahora suena SIN efectos."; else -> st }
            SCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (warn) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle, null, tint = if (warn) androidx.compose.ui.graphics.Color(0xFFFFB74D) else skinAccent(), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(txt, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (users.isNotEmpty()) {
            Text("Rápidos", style = MaterialTheme.typography.labelLarge, color = skinAccent())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                AssistChip(onClick = { d.eq10 = false; d.eq20 = false; for (i in 0 until 5) d.eq[i] = 0f; d.preamp = 0f; d.width = 1f; d.spatial = 0f; d.crystal = 0f; d.bass = 0f; d.preset = "Plano Estudio" }, label = { Text("Plano") })
                users.forEach { u -> AssistChip(onClick = {
                    d.preset = "u:" + u.name; d.width = u.v[0]; d.spatial = u.v[1]; d.crystal = u.v[2]; d.bass = u.v[3]; d.preamp = u.v[4]
                    d.eq10 = u.ten; d.eq20 = u.twenty
                    val n = if (u.twenty) 20 else if (u.ten) 10 else 5
                    for (i in 0 until n) { if (u.twenty) d.e20[i] = u.v[5 + i] else if (u.ten) d.e10[i] = u.v[5 + i] else d.eq[i] = u.v[5 + i] }
                    prefs?.getString(FullPreset.key(u.name), null)?.let { FullPreset.apply(d, prefs, it); d.preset = "u:" + u.name }
                }, label = { Text(u.name) }) }
            }
        }
        // medidor de salida
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val dbv = if (peak <= 0.00001) -90.0 else 20 * Math.log10(peak)
                Text("Medidor de salida", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { ((dbv + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth().height(8.dp), color = if (dbv > -1.0) androidx.compose.ui.graphics.Color(0xFFFF5252) else skinAccent())
                Text("Pico: ${if (dbv <= -90.0) "silencio" else String.format("%.1f dBFS", dbv)}  ·  Limitador bajando: ${String.format("%.1f", gr)} dB", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) { Text(if (gr > 0.1) "⚠ LIMITADOR ACTIVO: el sonido llegó al máximo" else "Limitador en reposo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (gr > 0.1) androidx.compose.ui.graphics.Color(0xFFFFB74D) else skinAccent(), modifier = Modifier.weight(1f)); TetiInfo("limitador") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Presets", style = MaterialTheme.typography.labelLarge, color = skinAccent()); TetiInfo("presets") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            dspPresets.forEach { p ->
                FilterChip(selected = d.preset == p.name, onClick = {
                    d.eq10 = false; d.eq20 = false
                    d.preset = p.name; d.width = p.stereoWidth; d.spatial = p.spatial3D; d.crystal = p.crystalizer; d.bass = p.bassBoost
                    p.bandsDb.forEachIndexed { i, v -> d.eq[i] = v }
                }, label = { Text(p.name) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            tenPresets.forEach { p ->
                FilterChip(selected = d.preset == "t:" + p.name, onClick = {
                    d.eq10 = true; d.eq20 = false; d.preset = "t:" + p.name; p.b.forEachIndexed { i, v -> d.e10[i] = v }
                }, label = { Text(p.name + " (10)") })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            twentyPresets.forEach { p ->
                FilterChip(selected = d.preset == "v:" + p.name, onClick = {
                    d.eq20 = true; d.eq10 = false; d.preset = "v:" + p.name; p.b.forEachIndexed { i, v -> d.e20[i] = v }
                }, label = { Text(p.name) })
            }
        }
        Text("Tus presets", style = MaterialTheme.typography.labelLarge, color = skinAccent())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            users.forEach { u ->
                FilterChip(selected = d.preset == "u:" + u.name, onClick = {
                    d.preset = "u:" + u.name; d.width = u.v[0]; d.spatial = u.v[1]; d.crystal = u.v[2]; d.bass = u.v[3]; d.preamp = u.v[4]
                    d.eq10 = u.ten; d.eq20 = u.twenty
                    val n = if (u.twenty) 20 else if (u.ten) 10 else 5
                    for (i in 0 until n) { if (u.twenty) d.e20[i] = u.v[5 + i] else if (u.ten) d.e10[i] = u.v[5 + i] else d.eq[i] = u.v[5 + i] }
                    prefs?.getString(FullPreset.key(u.name), null)?.let { FullPreset.apply(d, prefs, it); d.preset = "u:" + u.name }
                }, label = { Text(u.name + if (u.twenty) " (20)" else if (u.ten) " (10)" else "") })
            }
            AssistChip(onClick = { saveOpen = true }, label = { Text("+ Guardar actual") })
        }
        if (d.preset.startsWith("u:")) TextButton(onClick = {
            val n = d.preset.removePrefix("u:"); users = users.filter { it.name != n }; saveUserPresets(prefs, users); d.preset = "Plano Estudio"
        }) { Text("Borrar \"${d.preset.removePrefix("u:")}\"") }
        if (d.preset.startsWith("u:")) {
            val cur = users.firstOrNull { it.name == d.preset.removePrefix("u:") }
            if (cur != null) OutlinedButton(onClick = {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, presetToText(cur))
                try { ctx.startActivity(android.content.Intent.createChooser(i, "Compartir preset").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (t: Throwable) { }
            }) { Text("Compartir este preset") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { TetiInfo("a/b"); Text("Qué es A/B", style = MaterialTheme.typography.labelMedium, color = skinAccent()) }
        OutlinedButton(onClick = {
            val cur = dspSnap(d); val other = try { prefs?.getString("ab_other", null) } catch (t: Throwable) { null } ?: cur
            dspLoad(d, other); prefs?.edit()?.putString("ab_other", cur)?.apply()
        }) { Text("A/B: alternar con el ajuste anterior") }
        Text("Cada vez que lo tocas guardas lo actual y cargas lo anterior: sirve para comparar dos ajustes o dos perfiles de audífono.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { importOpen = true }) { Text("Importar preset (pegar texto)") }
        OutlinedButton(onClick = { wizard = 0; d.eq10 = false; d.eq20 = false; d.eqOn = true }) { Text("Asistente de ajuste (A/B)") }
        Fold(prefs, "dsp", "Motor y salida") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoLine("efectos", "Interruptor general: para qué sirve")
                SwitchRowI(Icons.Rounded.Memory, "Motor DSP", "Procesamiento propio sobre el audio", d.enabled) { d.enabled = it }
                SwitchRowI(Icons.Rounded.Shield, "Limitador", "Evita saturación con los realces", d.limiter) { d.limiter = it }
                InfoLine("modo noche", "Modo noche: para qué sirve")
                SwitchRowI(Icons.Rounded.NightsStay, "Modo noche", "Comprime los golpes fuertes y sube lo suave: volumen parejo para escuchar bajito", d.night) { d.night = it }
                InfoLine("perfil por salida", "Perfil por salida: para qué sirve")
                SwitchRowI(Icons.Rounded.Headphones, "Perfil por salida", "Guarda y aplica sola una configuración distinta para parlante, audífonos con cable y Bluetooth. Salida ahora: " + listOf("parlante", "audífonos con cable", "Bluetooth")[d.route.coerceIn(0, 2)], d.profiles) { d.profiles = it }
                var blankNew by remember { mutableStateOf((prefs?.let { sB(it, "dev_blank_new", true) } ?: true)) }
                SwitchRowI(Icons.Rounded.Headphones, "Audífonos nuevos arrancan en blanco", "Cuando conectas unos audífonos Bluetooth que Teti nunca ha visto, los efectos empiezan apagados y planos para ese dispositivo; tú los prendes. Cada audífono guarda lo suyo y al desconectar vuelve el ajuste del parlante. " + (if (RouteKey.name.isNotBlank()) "Conectado: " + RouteKey.name.substringBefore("#") else "Ningún Bluetooth conectado."), blankNew && d.profiles) { blankNew = it; prefs?.edit()?.putBoolean("dev_blank_new", it)?.apply() }
            }
        }
        Fold(prefs, "d3", "Sistema 3D") {
            Column(Modifier.padding(14.dp)) {
                SwitchRowI(Icons.Rounded.Explore, "Sistema 3D (ON/OFF)", "Ancho estéreo y espacial", d.d3On) { d.d3On = it }
                FxSlider("Ancho estéreo  (${String.format("%.2f", d.width)})", d.width, 0.5f..2f, 1f, 0.05f, info = "ancho estéreo") { d.width = it }
                HelpI(Icons.Rounded.SwapHoriz, "Separa más izquierda y derecha. 1.00 es el original. Arriba de 1.5 puede sonar hueco si se oye en mono.")
                FxSlider("Espacial 3D  (${(d.spatial * 100).toInt()}%)", d.spatial, 0f..1f, 0f, 0.05f, info = "espacial 3d") { d.spatial = it }
                HelpI(Icons.Rounded.Explore, "Saca los sonidos hacia los lados y adelante: cancela la mezcla entre oídos (tipo AM3D) y añade un eco corto que da sensación de sala. Se nota más con audífonos.")
                OutlinedButton(onClick = { d.width = 1f; d.spatial = 0f; d.preset = "Plano Estudio" }) { Text("Restablecer 3D") }
            }
        }
        Fold(prefs, "bass", "Cristalizador y graves") {
            Column(Modifier.padding(14.dp)) {
                Text("Cristalizador y graves", fontWeight = FontWeight.SemiBold)
                SwitchRowI(Icons.Rounded.AutoAwesome, "Cristalizador (ON/OFF)", "Nitidez en agudos y ataques", d.crystalOn) { d.crystalOn = it }
                FxSlider("Cristalizador  (${(d.crystal * 100).toInt()}%)", d.crystal, 0f..1f, 0f, 0.05f, info = "cristalizador") { d.crystal = it }
                HelpI(Icons.Rounded.AutoAwesome, "Realza agudos y ataques (platillos, voces) con límite suave para que no suene áspero.")
                SwitchRowI(Icons.Rounded.Speaker, "Graves (ON/OFF)", "Refuerzo del cuerpo del bajo", d.bassOn) { d.bassOn = it }
                FxSlider("Refuerzo de graves  (${(d.bass * 100).toInt()}%)", d.bass, 0f..1f, 0f, 0.05f, info = "graves") { d.bass = it }
                HelpI(Icons.Rounded.Speaker, "Sube los graves (shelf a 95 Hz) con margen de volumen automático.")
                SwitchRowI(Icons.Rounded.Waves, "Graves armónicos (ON/OFF)", "Armónicos afinados para sentir el grave en parlantes chicos", d.harmOn) { d.harmOn = it }
                FxSlider("Cantidad de armónicos  (${(d.harm * 100).toInt()}%)", d.harm, 0f..1f, 0.5f, 0.05f, info = "armónicos") { d.harm = it }
                HelpI(Icons.Rounded.Waves, "Añade armónicos de 130 a 400 Hz generados del grave: el oído completa la nota grave. Más cantidad = más presencia, pero menos limpio.")
                SwitchRowI(Icons.Rounded.Vibration, "Graves expansivos (ON/OFF)", "Sub-grave profundo", d.deepOn) { d.deepOn = it }
                FxSlider("Graves expansivos  (${(d.deep * 100).toInt()}%)", d.deep, 0f..1f, 0f, 0.05f, info = "expansivos") { d.deep = it }
                HelpI(Icons.Rounded.Vibration, "Refuerza el sub-grave (55 Hz) con margen de volumen y limitador para que retumbe sin distorsionar. Cuidado en parlantes pequeños.")
                OutlinedButton(onClick = { d.crystal = 0f; d.bass = 0f; d.harm = 0.5f; d.deep = 0f }) { Text("Restablecer cristalizador, graves y armónicos") }
            }
        }
        Fold(prefs, "eq", "Ecualizador") {
            Column(Modifier.padding(14.dp)) {
                SwitchRowI(Icons.Rounded.Equalizer, "Ecualizador (ON/OFF)", "Bandas y preamplificador", d.eqOn) { d.eqOn = it }
                EqCurve(freqsHz(d), bands.toList(), d.eq20, d.eqOn)
                StyleChipSection("Bandas", listOf("5 bandas", "10 bandas", "20 bandas"), if (d.eq20) 2 else if (d.eq10) 1 else 0) { d.eq10 = it == 1; d.eq20 = it == 2 }
                SwitchRowI(Icons.Rounded.VolumeUp, "Preamplificador (ON/OFF)", "Va antes del limitador", d.preampOn) { d.preampOn = it }
                FxSlider("Preamplificador  (${String.format("%+.1f", d.preamp)} dB)", d.preamp, -12f..12f, 0f, 0.5f, info = "preamp") { d.preamp = (Math.round(it * 2f) / 2f) }
                HelpI(Icons.Rounded.VolumeUp, "Sube o baja la señal antes de los efectos. Con el limitador activo no recorta; si lo apagas, sí puede saturar.")
                var eqStyle by remember { mutableStateOf(if (prefs != null) sI(prefs, "eq_style", 0).coerceIn(0, 1) else 0) }
                StyleChipSection("Estilo del ecualizador", listOf("Lista con descripción", "Vertical compacto"), eqStyle) { eqStyle = it; prefs?.edit()?.putInt("eq_style", it)?.apply() }
                if (eqStyle == 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    freqs.forEachIndexed { i, n ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(46.dp)) {
                            Text(String.format("%+.0f", bands[i]), style = MaterialTheme.typography.labelSmall)
                            IconButton(onClick = { bands[i] = 0f }, modifier = Modifier.size(24.dp)) { Icon(Icons.Rounded.RestartAlt, "Restablecer", modifier = Modifier.size(14.dp), tint = skinAccent()) }
                            Box(Modifier.height(150.dp).width(46.dp), contentAlignment = Alignment.Center) {
                                Slider(value = bands[i], onValueChange = { bands[i] = Math.round(it * 10f) / 10f }, valueRange = -12f..12f, modifier = Modifier.requiredWidth(150.dp).graphicsLayer { rotationZ = 270f })
                            }
                            Text(n, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                if (eqStyle == 0) freqs.forEachIndexed { i, n ->
                    Text(descs[i], style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$n  ${String.format("%+.1f", bands[i])} dB", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        StepBar({ bands[i] = (bands[i] - 0.5f).coerceIn(-12f, 12f) }, { bands[i] = 0f }, { bands[i] = (bands[i] + 0.5f).coerceIn(-12f, 12f) })
                    }
                    Slider(value = bands[i], onValueChange = { bands[i] = Math.round(it * 10f) / 10f }, valueRange = -12f..12f, colors = SliderDefaults.colors(thumbColor = skinAccent(), activeTrackColor = skinAccent()))
                }
                OutlinedButton(onClick = { for (i in d.eq.indices) d.eq[i] = 0f; for (i in d.e10.indices) d.e10[i] = 0f; for (i in d.e20.indices) d.e20[i] = 0f; d.preamp = 0f; d.preset = "Plano Estudio" }) { Text("Restablecer ecualizador y preamp") }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (importOpen) {
        var txt by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { importOpen = false }, title = { Text("Importar preset") },
            text = { OutlinedTextField(value = txt, onValueChange = { txt = it }, placeholder = { Text("Pega aquí el texto TETI-PRESET1;...") }) },
            confirmButton = { TextButton(onClick = {
                val u = presetFromText(txt)
                if (u != null) { users = users.filter { it.name != u.name } + u; saveUserPresets(prefs, users); importOpen = false }
            }) { Text("Importar") } },
            dismissButton = { TextButton(onClick = { importOpen = false }) { Text("Cancelar") } })
    }
    if (wizard >= 0) {
        val steps = listOf("Graves", "Brillo", "Espacio")
        if (wizard < 3) {
            AlertDialog(onDismissRequest = { wizard = -1 }, title = { Text("Asistente ${wizard + 1}/3: ${steps[wizard]}") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Toca A y B mientras suena la música y quédate con la que te guste más.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { when (wizard) { 0 -> { d.bass = 0f; d.eq[0] = 0f }; 1 -> { d.eq[3] = 0f; d.eq[4] = 0f; d.crystal = 0f }; else -> { d.spatial = 0f; d.width = 1f; d.d3On = true } } }) { Text("A: neutro") }
                        Button(onClick = { when (wizard) { 0 -> { d.bass = 0.5f; d.eq[0] = 3f }; 1 -> { d.eq[3] = 2f; d.eq[4] = 3f; d.crystal = 0.3f }; else -> { d.spatial = 0.5f; d.width = 1.3f; d.d3On = true } } }) { Text("B: más " + listOf("graves", "brillo", "espacio")[wizard]) }
                    }
                } },
                confirmButton = { TextButton(onClick = { wizard += 1 }) { Text("Me quedo con esta, siguiente") } },
                dismissButton = { TextButton(onClick = { wizard = -1 }) { Text("Salir") } })
        } else {
            var nm by remember { mutableStateOf("Mi ajuste") }
            AlertDialog(onDismissRequest = { wizard = -1 }, title = { Text("Listo") },
                text = { Column { Text("Guarda tu ajuste como preset."); OutlinedTextField(value = nm, onValueChange = { nm = it }, singleLine = true) } },
                confirmButton = { TextButton(enabled = nm.isNotBlank(), onClick = {
                    val n = nm.trim()
                    users = users.filter { it.name != n } + UserPreset(n, false, listOf(d.width, d.spatial, d.crystal, d.bass, d.preamp) + d.eq.toList())
                    saveUserPresets(prefs, users); d.preset = "u:$n"; wizard = -1
                }) { Text("Guardar") } },
                dismissButton = { TextButton(onClick = { wizard = -1 }) { Text("No guardar") } })
        }
    }
    if (saveOpen) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { saveOpen = false }, title = { Text("Guardar preset") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Nombre") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
                val n = name.trim()
                users = users.filter { it.name != n } + UserPreset(n, d.eq10 && !d.eq20, listOf(d.width, d.spatial, d.crystal, d.bass, d.preamp) + (if (d.eq20) d.e20.toList() else if (d.eq10) d.e10.toList() else d.eq.toList()), d.eq20)
                saveUserPresets(prefs, users); prefs?.edit()?.putString(FullPreset.key(n), FullPreset.make(d, prefs))?.apply(); d.preset = "u:$n"; saveOpen = false
            }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { saveOpen = false }) { Text("Cancelar") } })
    }
}

@Composable
fun FxSlider(label: String, v: Float, r: ClosedFloatingPointRange<Float>, def: Float? = null, step: Float = (r.endInclusive - r.start) / 40f, info: String? = null, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (info != null) TetiInfo(info)
        if (def != null) StepBar({ onChange((v - step).coerceIn(r.start, r.endInclusive)) }, { onChange(def.coerceIn(r.start, r.endInclusive)) }, { onChange((v + step).coerceIn(r.start, r.endInclusive)) })
    }
    Slider(value = v, onValueChange = onChange, valueRange = r, colors = SliderDefaults.colors(thumbColor = skinAccent(), activeTrackColor = skinAccent()))
}

/** 29.10: menos, restablecer (chiquito, al centro) y mas. */
@Composable
fun StepBar(onMinus: () -> Unit, onReset: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onMinus, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)) { Text("\u2212") }
        IconButton(onClick = onReset, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.RestartAlt, "Restablecer", modifier = Modifier.size(16.dp), tint = skinAccent()) }
        TextButton(onClick = onPlus, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)) { Text("+") }
    }
}

@Composable
fun Help(t: String) {
    Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
}

@Composable
fun HelpI(icon: ImageVector, t: String) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Icon(icon, null, tint = skinAccent().copy(alpha = 0.9f), modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Spacer(Modifier.width(8.dp))
        Text(t, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
    }
}


@Composable
fun Fold(prefs: android.content.SharedPreferences?, key: String, title: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(if (prefs != null) sB(prefs, "fx_open_$key", true) else true) }
    SCard(Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open; prefs?.edit()?.putBoolean("fx_open_$key", open)?.apply() }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), color = skinAccent())
                TetiInfo(title)
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Plegar" else "Desplegar")
            }
            if (open) content()
        }
    }
}

fun freqsHz(d: DspState): List<Float> = if (d.eq20) EQ20_FREQS.map { it.toFloat() } else if (d.eq10) listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f) else listOf(60f, 230f, 910f, 3600f, 14000f)

/** Respuesta exacta: usa los mismos coeficientes (Dz.peaking) y la misma magnitud (Dz.mag) que el procesador de audio. */
fun eqResponseDb(f: Double, freqs: List<Float>, gains: List<Float>, q: Double, fs: Double): Double {
    var tot = 0.0
    for (i in freqs.indices) {
        val g = gains.getOrElse(i) { 0f }.toDouble().coerceIn(-12.0, 12.0); if (g == 0.0) continue
        val c = Dz.peaking(fs, Math.min(freqs[i].toDouble(), fs * 0.45), q, g)
        tot += 20 * Math.log10(Dz.mag(c, fs, f))
    }
    return tot
}

@Composable
fun EqCurve(freqs: List<Float>, gains: List<Float>, twenty: Boolean, on: Boolean) {
    val acc = skinAccent()
    val ink = MaterialTheme.colorScheme.onSurface
    Column(Modifier.padding(vertical = 4.dp)) {
        Text("Curva del ecualizador" + (if (on) "" else " (EQ apagado)") + "  ·  calculada con los mismos filtros del motor", style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.7f))
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(110.dp).padding(top = 4.dp)) {
            val w = size.width; val h = size.height
            val q = if (twenty) 2.2 else if (freqs.size == 10) 1.41 else 1.2
            val range = 14.0
            fun y(db: Double) = (h / 2 - (db / range * (h / 2))).toFloat().coerceIn(0f, h)
            drawLine(ink.copy(alpha = 0.25f), androidx.compose.ui.geometry.Offset(0f, h / 2), androidx.compose.ui.geometry.Offset(w, h / 2), 1f)
            for (m in listOf(100.0, 1000.0, 10000.0)) { val x = (Math.log10(m / 20.0) / 3.0 * w).toFloat(); drawLine(ink.copy(alpha = 0.12f), androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, h), 1f) }
            val path = androidx.compose.ui.graphics.Path()
            val n = 120
            for (k in 0..n) {
                val f = 20.0 * Math.pow(1000.0, k.toDouble() / n)
                val x = k.toFloat() / n * w; val yy = y(eqResponseDb(f, freqs, gains, q, (if (DspMeter.inRate > 0) DspMeter.inRate.toDouble() else 48000.0)))
                if (k == 0) path.moveTo(x, yy) else path.lineTo(x, yy)
            }
            drawPath(path, if (on) acc else ink.copy(alpha = 0.3f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f))
        }
    }
}
