package com.audiophile.ldacplayer

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

// ------------------------------------------------------------ exportar / importar todo el audio
object AudioIo {
    private val exact = setOf("dsp_enabled", "limiter_enabled", "stereo_width", "spatial_3d", "crystalizer", "bass_boost", "dsp_preset", "eq10_on", "preamp_db", "eq_on", "preamp_on",
        "fx3d_on", "deep_bass", "night_mode", "profiles_on", "crystal_on", "bass_on", "harm_on", "deep_on", "harm_amt", "eq20_on", "cf_amt", "auto_mode", "rg_mode", "rg_preamp", "rg_noclip",
        "crossfade_s", "mono_on", "bal", "eq_user_presets2", "ab_other", "teti_info", "pq_base", "pq_in_ov")
    fun isAudioKey(k: String) = k in exact || k.startsWith("peq_") || k.startsWith("pqsong_") || k.startsWith("pqdev_") || k.startsWith("prof_") || k.startsWith("fp_") || k.startsWith("svol_") ||
        (k.startsWith("eq_") && k.length == 4) || k.startsWith("eq10_") || k.startsWith("eq20_") || k.startsWith("bt_autoplay")
    fun export(p: SharedPreferences): String {
        val m = JSONObject()
        for ((k, v) in p.all) {
            if (!isAudioKey(k)) continue
            val e = JSONObject()
            when (v) {
                is Boolean -> { e.put("t", "b"); e.put("v", v) }
                is Float -> { e.put("t", "f"); e.put("v", v.toDouble()) }
                is Int -> { e.put("t", "i"); e.put("v", v) }
                is Long -> { e.put("t", "l"); e.put("v", v) }
                is String -> { e.put("t", "s"); e.put("v", v) }
                is Set<*> -> { e.put("t", "ss"); e.put("v", JSONArray(v.map { it.toString() })) }
                else -> continue
            }
            m.put(k, e)
        }
        return JSONObject().put("teti_audio", 1).put("app", "29.12").put("prefs", m).toString(1)
    }
    /** Cuenta los ajustes que traeria el archivo; -1 si no es un archivo de audio de Teti. */
    fun count(text: String): Int = try {
        val o = JSONObject(text); if (o.optInt("teti_audio", 0) != 1) -1 else o.getJSONObject("prefs").length()
    } catch (t: Throwable) { -1 }
    fun import(p: SharedPreferences, text: String): Int {
        val o = try { JSONObject(text) } catch (t: Throwable) { return -1 }
        if (o.optInt("teti_audio", 0) != 1) return -1
        val m = o.optJSONObject("prefs") ?: return -1
        val ed = p.edit(); var n = 0
        for (k in m.keys()) {
            if (!isAudioKey(k)) continue
            val e = m.optJSONObject(k) ?: continue
            try {
                when (e.getString("t")) {
                    "b" -> ed.putBoolean(k, e.getBoolean("v")); "f" -> ed.putFloat(k, e.getDouble("v").toFloat()); "i" -> ed.putInt(k, e.getInt("v"))
                    "l" -> ed.putLong(k, e.getLong("v")); "s" -> ed.putString(k, e.getString("v"))
                    "ss" -> { val a = e.getJSONArray("v"); ed.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    else -> continue
                }
                n++
            } catch (t: Throwable) { }
        }
        ed.apply(); return n
    }
}

/** Preset completo: todo el estado de audio de la pantalla de efectos, el paramétrico y los extras. */
object FullPreset {
    fun make(d: DspState, p: SharedPreferences): String =
        dspSnap(d) + "##" + Peq.snap(p) + "##" + listOf(if (d.limiter) 1 else 0, sF(p, "cf_amt", 0f), if (sB(p, "mono_on", false)) 1 else 0, sF(p, "bal", 0f), sI(p, "auto_mode", 0)).joinToString("|")
    fun apply(d: DspState, p: SharedPreferences, s: String): Boolean {
        val f = s.split("##"); if (f.size != 3) return false
        dspLoad(d, f[0]); Peq.load(p, f[1]); PeqBus.ver.intValue++
        val x = f[2].split("|")
        try {
            d.limiter = x[0] == "1"
            p.edit().putFloat("cf_amt", x[1].toFloat()).putBoolean("mono_on", x[2] == "1").putFloat("bal", x[3].toFloat()).putInt("auto_mode", x[4].toInt()).apply()
        } catch (t: Throwable) { }
        return true
    }
    fun key(name: String) = "fp_" + name.take(40)
}

// ------------------------------------------------------------ volumen seguro, bucle A-B, barrido, bolsillo
object SafeVol {
    private val BT = setOf(7, 8, 26, 27, 30)
    private val WIRED = setOf(3, 4, 11, 22, 13)
    fun route(ctx: Context): Pair<String, String> {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val ds = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            ds.firstOrNull { it.type in BT }?.let { return "bt_" + (it.productName?.toString() ?: "").take(40) to "Bluetooth: " + (it.productName ?: "") }
            ds.firstOrNull { it.type in WIRED }?.let { return "cable" to "Cable / USB" }
        } catch (t: Throwable) { }
        return "spk" to "Parlante del teléfono"
    }
    fun capPct(p: SharedPreferences, key: String) = sI(p, "svol_$key", 100).coerceIn(20, 100)
    fun enforce(ctx: Context, p: SharedPreferences) {
        try {
            val (k, _) = route(ctx); val cap = capPct(p, k); if (cap >= 100) return
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC); val cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            val limit = (mx * cap / 100f).roundToInt().coerceAtLeast(1)
            if (cur > limit) am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, limit, 0)
        } catch (t: Throwable) { }
    }
}

object AbLoop {
    var a by mutableLongStateOf(-1L)
    var b by mutableLongStateOf(-1L)
    fun clear() { a = -1L; b = -1L }
}

object Sweep {
    @Volatile var run = false
    var freq by mutableFloatStateOf(0f)
    var active by mutableStateOf(false)
    private var th: Thread? = null
    fun start() {
        if (run) return
        try { Out.player?.pause() } catch (t: Throwable) { }
        run = true; active = true
        th = Thread {
            try {
                val sr = 48000
                val bs = android.media.AudioTrack.getMinBufferSize(sr, android.media.AudioFormat.CHANNEL_OUT_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
                val at = android.media.AudioTrack.Builder()
                    .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(sr).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(bs * 2).setTransferMode(android.media.AudioTrack.MODE_STREAM).build()
                at.play()
                val total = 40.0; var phase = 0.0; var n = 0L; val buf = ShortArray(1024)
                while (run && n < total * sr) {
                    var f = 20.0
                    for (i in buf.indices) {
                        f = 20.0 * 1000.0.pow(n / (sr * total)); phase += 2 * PI * f / sr; if (phase > 2 * PI) phase -= 2 * PI
                        val amp = 0.18 * min(1.0, n / (0.4 * sr)); buf[i] = (sin(phase) * amp * 32767.0).toInt().toShort(); n++
                    }
                    freq = f.toFloat(); at.write(buf, 0, buf.size)
                }
                try { at.stop() } catch (t: Throwable) { }
                at.release()
            } catch (t: Throwable) { AppLog.e("Sweep", t) }
            run = false; active = false
        }.also { it.start() }
    }
    fun stop() { run = false }
}

object Pocket { var on by mutableStateOf(false) }

@Composable
fun PocketOverlay() {
    if (!Pocket.on) return
    BackHandler(true) { }
    var hint by remember { mutableStateOf("Mantén pulsado el candado 2 segundos para salir") }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.97f))
        .pointerInput(Unit) { awaitEachGesture { while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; if (e.changes.all { !it.pressed }) break } } },
        contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(96.dp).pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val up = withTimeoutOrNull(2000) { waitForUpOrCancellation() }
                    if (up == null) Pocket.on = false else hint = "Más tiempo: mantenlo 2 segundos"
                }
            }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Lock, "Desbloquear", tint = Color.White.copy(alpha = 0.35f), modifier = Modifier.size(56.dp)) }
            Text("Modo bolsillo", color = Color.White.copy(alpha = 0.35f), fontWeight = FontWeight.SemiBold)
            Text(hint, color = Color.White.copy(alpha = 0.3f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun AudioTools(prefs: SharedPreferences) {
    val ctx = LocalContext.current
    var mono by remember { mutableStateOf(sB(prefs, "mono_on", false)) }
    var bal by remember { mutableStateOf(sF(prefs, "bal", 0f)) }
    var btAuto by remember { mutableStateOf(sB(prefs, "bt_autoplay", false)) }
    val (rk, rlabel) = remember { SafeVol.route(ctx) }
    var cap by remember { mutableStateOf(SafeVol.capPct(prefs, rk).toFloat()) }
    var msg by remember { mutableStateOf("") }
    SectionHeader(Icons.Rounded.Balance, "Mono y balance")
    SwitchRowI(Icons.Rounded.Headphones, "Mono (un solo audífono)", "Mezcla izquierda y derecha en las dos salidas", mono) { mono = it; prefs.edit().putBoolean("mono_on", it).apply() }
    InfoLine("mono", "Mono: para qué sirve")
    Text("Balance: " + (if (abs(bal) < 0.02f) "centro" else if (bal < 0) "izquierda ${(-bal * 100).roundToInt()} %" else "derecha ${(bal * 100).roundToInt()} %"), style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        InfoLine("balance", "")
        Spacer(Modifier.weight(1f))
        StepBar({ bal = (((bal - 0.05f) * 20f).roundToInt() / 20f).coerceIn(-1f, 1f); prefs.edit().putFloat("bal", bal).apply() }, { bal = 0f; prefs.edit().putFloat("bal", 0f).apply() }, { bal = (((bal + 0.05f) * 20f).roundToInt() / 20f).coerceIn(-1f, 1f); prefs.edit().putFloat("bal", bal).apply() })
    }
    Slider(value = bal, onValueChange = { bal = (it * 20f).roundToInt() / 20f; prefs.edit().putFloat("bal", bal).apply() }, valueRange = -1f..1f)
    SectionHeader(Icons.Rounded.VolumeUp, "Volumen máximo seguro")
    Text("Salida ahora: $rlabel", style = MaterialTheme.typography.bodyMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (cap >= 100f) "Sin límite" else "Máximo ${cap.roundToInt()} % del volumen", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        InfoLine("volumen seguro", "")
        StepBar({ cap = (cap - 5f).coerceIn(20f, 100f); prefs.edit().putInt("svol_$rk", cap.roundToInt()).apply() }, { cap = 100f; prefs.edit().putInt("svol_$rk", 100).apply() }, { cap = (cap + 5f).coerceIn(20f, 100f); prefs.edit().putInt("svol_$rk", cap.roundToInt()).apply() })
    }
    Slider(value = cap, onValueChange = { cap = (it / 5f).roundToInt() * 5f; prefs.edit().putInt("svol_$rk", cap.roundToInt()).apply() }, valueRange = 20f..100f)
    Text("Se guarda por salida (cada Bluetooth por nombre). Si pasas el límite mientras suena Teti, baja el volumen del teléfono al límite.", style = MaterialTheme.typography.bodySmall)
    SectionHeader(Icons.Rounded.Bluetooth, "Bluetooth")
    SwitchRowI(Icons.Rounded.Bluetooth, "Reanudar al conectar Bluetooth", "Si Teti tiene una cola cargada y está en pausa, empieza a sonar al conectar los audífonos", btAuto) { btAuto = it; prefs.edit().putBoolean("bt_autoplay", it).apply() }
    InfoLine("autoplay bluetooth", "Reanudar al conectar: cómo funciona")
    SectionHeader(Icons.Rounded.GraphicEq, "Barrido para buscar resonancias")
    Text("Toca un tono de 20 Hz a 20 kHz en 40 segundos, sin pasar por tus efectos. Pon el volumen bajito antes.", style = MaterialTheme.typography.bodySmall)
    InfoLine("barrido", "Barrido: cómo usarlo")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!Sweep.active) OutlinedButton(onClick = { msg = ""; Sweep.start() }) { Text("Empezar barrido") } else OutlinedButton(onClick = { Sweep.stop() }) { Text("Parar") }
        Text(if (Sweep.active) "${Sweep.freq.roundToInt()} Hz" else "", style = MaterialTheme.typography.titleMedium, color = skinAccent())
    }
    if (Sweep.active || Sweep.freq > 0f) OutlinedButton(onClick = {
        val f = Sweep.freq.coerceIn(20f, 20000f)
        val i = (0 until 32).firstOrNull { !Peq.isOn(prefs, it) }
        if (i == null) msg = "No quedan bandas libres"
        else {
            prefs.edit().putInt("peq_${i}_t", 0).putFloat("peq_${i}_f", (f / 5f).roundToInt() * 5f).putFloat("peq_${i}_q", 4f).putFloat("peq_${i}_g", -3f).putInt("peq_${i}_c", 0).putBoolean("peq_${i}_on", true).putBoolean("peq_on", true).apply()
            PeqBus.ver.intValue++; msg = "Creé la banda ${i + 1}: baja 3 dB cerca de ${f.roundToInt()} Hz (Q 4). Ajústala en Paramétrico."
        }
    }) { Text("Bajar 3 dB en esta frecuencia (nueva banda)") }
    if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
    SectionHeader(Icons.Rounded.Lock, "Modo bolsillo")
    InfoLine("bolsillo", "Modo bolsillo: para qué sirve")
    OutlinedButton(onClick = { Pocket.on = true }) { Text("Activar modo bolsillo") }
}

@Composable
fun AudioIoCard(prefs: SharedPreferences) {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<String?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) msg = try { ctx.contentResolver.openOutputStream(u)?.use { it.write(AudioIo.export(prefs).toByteArray(Charsets.UTF_8)) }; "Guardado." } catch (t: Throwable) { "No pude guardar el archivo." }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            val txt = try { ctx.contentResolver.openInputStream(u)?.bufferedReader()?.use { it.readText() } } catch (t: Throwable) { null }
            val n = if (txt == null) -1 else AudioIo.count(txt)
            if (n < 0) msg = "Ese archivo no es un audio de Teti Sound" else { pending = txt; msg = "El archivo trae $n ajustes de audio." }
        }
    }
    SectionHeader(Icons.Rounded.SaveAlt, "Exportar / importar todo el audio")
    InfoLine("exportar audio", "Qué guarda y qué no")
    Text("Un solo archivo con todos los efectos y sus interruptores, EQ gráfico, paramétrico, crossfeed, limitador, mono y balance, volumen seguro, presets (con todo adentro), presets por canción y por salida, ReplayGain y fundido. No incluye skins, tamaños ni carpetas de música.", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { saver.launch("teti-audio-29-12.json") }) { Text("Exportar") }
        OutlinedButton(onClick = { opener.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Importar") }
    }
    if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
    pending?.let { t ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("¿Importar el audio?") },
            text = { Text("Reemplaza tus ajustes de audio actuales por los del archivo. Lo demás de la app no cambia. La app se reinicia sola para aplicarlos.") },
            confirmButton = { TextButton(onClick = { val n = AudioIo.import(prefs, t); pending = null; msg = "Se restauraron $n ajustes. Reiniciando..."; try { (ctx as? Activity)?.recreate() } catch (e: Throwable) { } }) { Text("Importar") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancelar") } })
    }
}

object TetiTips3 {
    val map: Map<String, TetiTip> = mapOf(
        "mono" to TetiTip("Mono", "Junta izquierda y derecha y manda lo mismo a los dos lados.", "Úsalo si te pones un solo audífono, o si una grabación vieja suena rara con cada oído por separado.", "Pierde el efecto estéreo y el 3D. Mejor déjalo apagado con los dos audífonos."),
        "balance" to TetiTip("Balance", "Baja el volumen de un lado para compensar un oído que oye distinto o un audífono desparejo.", "Con una canción con voz al centro, muévelo hasta que la voz se sienta justo en medio.", "Si tienes que moverlo mucho, puede ser el audífono o el ajuste de tu oído. Un pequeño paso (5 a 15 %) suele bastar."),
        "volumen seguro" to TetiTip("Volumen máximo seguro", "Pone un tope al volumen del teléfono para cada salida (cada Bluetooth por su nombre).", "Ponlo en el volumen que usas normalmente más un poco. Con audífonos sensibles, usa un tope más bajo.", "Escucha fuerte por mucho tiempo daña el oído. El tope solo actúa mientras suena Teti."),
        "autoplay bluetooth" to TetiTip("Reanudar al conectar Bluetooth", "Cuando se conecta un audífono Bluetooth y Teti tiene música en pausa, empieza a sonar.", "Funciona mientras Teti esté activa en segundo plano (la notificación de música). Si Android cerró la app, abre Teti una vez.", "Si no te gusta que arranque sola, apágalo."),
        "barrido" to TetiTip("Barrido de frecuencias", "Suena un tono que sube de 20 Hz a 20 kHz, sin efectos, para que oigas dónde tus audífonos suenan más fuerte o más molesto.", "Con volumen bajito, escucha y toca el botón cuando algo se oiga agudo, retumbante o silbe. Eso crea una banda de corte en esa frecuencia.", "Un pico molesto suele ser una resonancia del audífono: bajarlo 2 o 3 dB con Q alto lo calma sin quitarle el cuerpo a la música."),
        "bolsillo" to TetiTip("Modo bolsillo", "Bloquea todos los toques en la pantalla para que no cambies nada sin querer.", "Actívalo antes de guardar el teléfono en el bolsillo. Para salir, mantén pulsado el candado 2 segundos.", "La música sigue sonando. Apaga el brillo con el botón del teléfono si quieres ahorrar batería."),
        "exportar audio" to TetiTip("Exportar e importar el audio", "Guarda en un archivo todos tus ajustes de sonido, y los carga de vuelta aquí o en otro teléfono con Teti.", "Exporta antes de probar cosas nuevas o de reinstalar. Importar reemplaza tus ajustes de audio actuales.", "Si algo suena distinto después de importar, compara con A/B en Efectos."),
        "bucle ab" to TetiTip("Bucle A-B", "Repite un tramo de la canción: marca el punto A y el punto B y vuelve a A cada vez que llega a B.", "Marca A al empezar la frase que quieres aprender y B al final. Baja la velocidad a 0.75x y deja apagado 'El tono acompaña' para practicar sin cambiar el tono.", "Se quita solo al cambiar de canción."),
    )
}
