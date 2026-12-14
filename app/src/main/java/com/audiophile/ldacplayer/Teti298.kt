package com.audiophile.ldacplayer

import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.*

// ------------------------------------------------------------ estado compartido 29.8
object PeqBus { val ver = mutableIntStateOf(0) }
object TetiNow { var uri by mutableStateOf("") }
object TetiInfoUi { var on by mutableStateOf(true) }

class PeqBand(val t: Int, val f: Float, val q: Float, val g: Float)

/** 29.8: banco parametrico de 32 bandas. Las bandas 1 a 8 siguen usando las claves peq_i_* de la 29.0. */
object Peq {
    val TYPES = listOf("Pico", "Shelf grave", "Shelf agudo", "Pasa-bajos", "Pasa-altos", "Pasa-banda", "Notch")
    val CHS = listOf("Ambos", "Izq", "Der")
    fun defF(i: Int): Float = if (i < 8) V29.DEF_F[i] else (20f * 1000f.pow(i / 31f)).let { if (it < 1000f) (it / 5f).roundToInt() * 5f else (it / 50f).roundToInt() * 50f }
    fun isOn(p: SharedPreferences, i: Int) = sB(p, "peq_${i}_on", i < 8)
    fun read(p: SharedPreferences): FloatArray {
        val a = FloatArray(192)
        for (i in 0 until 32) {
            a[6 * i] = sI(p, "peq_${i}_t", 0).coerceIn(0, 6).toFloat()
            a[6 * i + 1] = sF(p, "peq_${i}_f", defF(i)).coerceIn(20f, 20000f)
            a[6 * i + 2] = sF(p, "peq_${i}_q", 1f).coerceIn(0.1f, 12f)
            a[6 * i + 3] = sF(p, "peq_${i}_g", 0f).coerceIn(-15f, 15f)
            a[6 * i + 4] = sI(p, "peq_${i}_c", 0).coerceIn(0, 2).toFloat()
            a[6 * i + 5] = if (isOn(p, i)) 1f else 0f
        }
        return a
    }
    fun snap(p: SharedPreferences): String {
        val sb = StringBuilder()
        sb.append(if (sB(p, "peq_on", false)) 1 else 0).append('|').append(sF(p, "peq_pre", 0f)).append('|').append(if (sB(p, "peq_apre", true)) 1 else 0).append('|')
        val a = read(p)
        for (i in 0 until 32) { for (j in 0..5) { sb.append(a[6 * i + j]); if (j < 5) sb.append(',') }; if (i < 31) sb.append(';') }
        return sb.toString()
    }
    fun load(p: SharedPreferences, s: String) {
        try {
            val h = s.split('|'); if (h.size < 4) return
            val e = p.edit()
            e.putBoolean("peq_on", h[0] == "1").putFloat("peq_pre", h[1].toFloat().coerceIn(-24f, 24f)).putBoolean("peq_apre", h[2] == "1")
            val bs = h[3].split(';')
            for (i in 0 until 32) {
                val v = bs.getOrNull(i)?.split(',') ?: continue
                if (v.size < 6) continue
                e.putInt("peq_${i}_t", v[0].toFloat().toInt().coerceIn(0, 6)).putFloat("peq_${i}_f", v[1].toFloat().coerceIn(20f, 20000f))
                    .putFloat("peq_${i}_q", v[2].toFloat().coerceIn(0.1f, 12f)).putFloat("peq_${i}_g", v[3].toFloat().coerceIn(-15f, 15f))
                    .putInt("peq_${i}_c", v[4].toFloat().toInt().coerceIn(0, 2)).putBoolean("peq_${i}_on", v[5] == "1")
            }
            e.apply()
        } catch (t: Throwable) { }
    }
    /** Elimina la banda i: las siguientes suben un lugar y la ultima queda apagada. */
    fun delete(p: SharedPreferences, i: Int) {
        val e = p.edit()
        for (k in i until 31) {
            e.putInt("peq_${k}_t", sI(p, "peq_${k + 1}_t", 0)).putFloat("peq_${k}_f", sF(p, "peq_${k + 1}_f", defF(k + 1)))
                .putFloat("peq_${k}_q", sF(p, "peq_${k + 1}_q", 1f)).putFloat("peq_${k}_g", sF(p, "peq_${k + 1}_g", 0f))
                .putInt("peq_${k}_c", sI(p, "peq_${k + 1}_c", 0)).putBoolean("peq_${k}_on", isOn(p, k + 1))
        }
        e.putInt("peq_31_t", 0).putFloat("peq_31_f", defF(31)).putFloat("peq_31_q", 1f).putFloat("peq_31_g", 0f).putInt("peq_31_c", 0).putBoolean("peq_31_on", false).apply()
        PeqBus.ver.intValue++
    }
    /** Lee el formato de texto de AutoEq / EqualizerAPO (Preamp + Filter N: ON PK Fc ... Hz Gain ... dB Q ...). */
    fun parseAutoEq(txt: String): Pair<Float, List<PeqBand>>? {
        val pre = Regex("Preamp:\\s*([-+]?[0-9.]+)\\s*dB", RegexOption.IGNORE_CASE).find(txt)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
        val rx = Regex("Filter\\s*\\d*:\\s*(ON|OFF)\\s+(\\w+)\\s+Fc\\s+([0-9.]+)\\s*Hz(?:\\s+Gain\\s+([-+]?[0-9.]+)\\s*dB)?(?:\\s+Q\\s+([0-9.]+))?", RegexOption.IGNORE_CASE)
        val out = ArrayList<PeqBand>()
        for (m in rx.findAll(txt)) {
            if (m.groupValues[1].uppercase() == "OFF") continue
            val t = when (m.groupValues[2].uppercase()) { "PK", "PEAK", "PEQ" -> 0; "LSC", "LS", "LSQ" -> 1; "HSC", "HS", "HSQ" -> 2; "LP", "LPQ" -> 3; "HP", "HPQ" -> 4; "BP" -> 5; "NO", "NOTCH" -> 6; else -> -1 }
            if (t < 0) continue
            val f = m.groupValues[3].toFloatOrNull() ?: continue
            val g = m.groupValues[4].toFloatOrNull() ?: 0f
            val q = m.groupValues[5].toFloatOrNull() ?: (if (t == 0 || t == 5 || t == 6) 1f else 0.707f)
            out.add(PeqBand(t, f.coerceIn(20f, 20000f), q.coerceIn(0.1f, 12f), g.coerceIn(-15f, 15f)))
            if (out.size >= 32) break
        }
        return if (out.isEmpty()) null else pre to out
    }
    /** Pone las bandas en el banco (el resto queda apagado). El preamp del archivo no se usa: el preamp automatico lo calcula. */
    fun apply(p: SharedPreferences, bands: List<PeqBand>) {
        val e = p.edit()
        for (i in 0 until 32) {
            val b = bands.getOrNull(i)
            if (b != null) e.putInt("peq_${i}_t", b.t).putFloat("peq_${i}_f", b.f).putFloat("peq_${i}_q", b.q).putFloat("peq_${i}_g", b.g).putInt("peq_${i}_c", 0).putBoolean("peq_${i}_on", true)
            else e.putFloat("peq_${i}_g", 0f).putBoolean("peq_${i}_on", false)
        }
        e.putBoolean("peq_on", true).putFloat("peq_pre", 0f).putBoolean("peq_apre", true).apply()
        PeqBus.ver.intValue++
    }
    fun zone(f: Float): String = when {
        f < 60 -> "sub-grave: lo que se siente más que se oye (retumbo, golpes de bombo muy profundos)"
        f < 250 -> "graves y cuerpo: el bajo, el bombo y la \"panza\" de las voces. De más: sonido retumbante o gordo. De menos: delgado"
        f < 500 -> "bajos-medios: calidez, pero también lo \"embotado\" o \"de caja\". Si todo suena tapado, prueba bajar aquí"
        f < 2000 -> "medios: el cuerpo de voces y guitarras. De más: sonido nasal o de teléfono. De menos: voces lejanas"
        f < 4000 -> "presencia: aquí se entiende lo que dicen. De más: duro o agresivo. De menos: voces atrás, sin claridad"
        f < 8000 -> "brillo y sibilancias: las eses y los platillos. De más: chillón o cansado. De menos: apagado"
        else -> "aire: el brillo fino y la sensación de espacio. De más: siseo. De menos: sonido encerrado"
    }
    // Preset de AutoEq (archivo oficial) y su version aproximada. Ver las notas: solo son un punto de partida.
    val AUTOEQ_ST2 = """Preamp: -5.7 dB
Filter 1: ON LSC Fc 105 Hz Gain 2.5 dB Q 0.70
Filter 2: ON PK Fc 213 Hz Gain -2.4 dB Q 0.28
Filter 3: ON PK Fc 8212 Hz Gain 3.2 dB Q 3.67
Filter 4: ON PK Fc 5622 Hz Gain 3.6 dB Q 0.96
Filter 5: ON PK Fc 72 Hz Gain 1.4 dB Q 0.87
Filter 6: ON HSC Fc 10000 Hz Gain 5.7 dB Q 0.70
Filter 7: ON PK Fc 9737 Hz Gain -2.9 dB Q 4.92
Filter 8: ON PK Fc 1294 Hz Gain -0.8 dB Q 2.68
Filter 9: ON PK Fc 858 Hz Gain 0.5 dB Q 1.92
Filter 10: ON PK Fc 8000 Hz Gain -1.4 dB Q 5.13"""
    val APROX_ULTRA = """Preamp: -6.7 dB
Filter 1: ON LSC Fc 105 Hz Gain 3.5 dB Q 0.70
Filter 2: ON PK Fc 40 Hz Gain 0.9 dB Q 2.00
Filter 3: ON PK Fc 90 Hz Gain -0.3 dB Q 1.40
Filter 4: ON PK Fc 180 Hz Gain -1.0 dB Q 1.40
Filter 5: ON PK Fc 375 Hz Gain -1.2 dB Q 1.40
Filter 6: ON PK Fc 750 Hz Gain -0.3 dB Q 1.40
Filter 7: ON PK Fc 1500 Hz Gain 0.6 dB Q 1.40
Filter 8: ON PK Fc 3000 Hz Gain 2.6 dB Q 1.40
Filter 9: ON PK Fc 6000 Hz Gain 3.9 dB Q 1.40
Filter 10: ON PK Fc 10000 Hz Gain 6.4 dB Q 2.00"""
    val BUILTIN = listOf(
        Triple("Space Travel 2 Ultra (aproximado de terceros)", APROX_ULTRA, "Tus audífonos. Valores de un sitio de terceros (basado en medición de Super Review), no el archivo oficial de AutoEq: es una estimación."),
        Triple("Moondrop Space Travel 2 (AutoEq oficial)", AUTOEQ_ST2, "Archivo oficial de AutoEq (Super Review) del modelo normal, no de la Ultra. Puede servir de comparación.")
    )
}

// ------------------------------------------------------------ Teti enseña: textos de informacion
class TetiTip(val title: String, val what: String, val look: String, val hear: String)
object TetiTips {
    val map: Map<String, TetiTip> = mapOf(
        "ecualizador" to TetiTip("Ecualizador gráfico", "Sube o baja zonas fijas del sonido, de graves a agudos. Con 5 bandas haces cambios grandes y simples, con 10 o 20 puedes afinar más.",
            "Mueve una banda de a poco (1 o 2 dB) mientras suena una canción que conozcas bien. Para que la voz suene más clara, prueba subir un poco las bandas de 2 a 4 kHz.",
            "Graves (abajo): bombo y bajo. Medios: voces e instrumentos. Agudos (arriba): platillos y brillo. Si algo se oye \"tapado\", sube agudos; si retumba, baja graves. Compara con el botón de quitar efectos."),
        "sistema 3d" to TetiTip("Sistema 3D", "Ensancha el sonido estéreo y le da sensación de espacio.",
            "Sube el ancho hasta que la música se sienta fuera de tu cabeza, y detente antes de que las voces suenen lejos.",
            "Mejor con audífonos. Si la voz del cantante parece venir de ningún lado o suena hueco, bájalo."),
        "cristalizador y graves" to TetiTip("Cristalizador y graves", "El cristalizador agrega nitidez en agudos. Los graves refuerzan el cuerpo del bajo y el sub-grave.",
            "Sube un poquito cada cosa y escucha una canción con bajo y platillos.",
            "Si los platillos suenan ásperos, baja el cristalizador. Si el bajo ya no se distingue y todo retumba, baja los graves."),
        "motor y salida" to TetiTip("Motor y salida", "El motor es el procesamiento de audio de la app. El limitador evita que el sonido pase del máximo. El perfil por salida recuerda ajustes distintos para parlante, cable y Bluetooth.",
            "Deja el limitador encendido si usas realces. Si usas audífonos Bluetooth, usa el perfil por salida.",
            "Si el volumen baja un poco en los golpes fuertes, es el limitador trabajando. Mira el indicador de abajo del medidor."),
        "audífonos" to TetiTip("Audífonos (crossfeed)", "Mezcla un poco de cada lado en el otro para que con audífonos el sonido no quede pegado a cada oído.",
            "Súbelo de a poco hasta que la música se sienta delante de ti y no dentro de la cabeza.",
            "Demasiado y pierdes la separación izquierda y derecha."),
        "ajuste automático por pista" to TetiTip("Ajuste automático", "Mide el balance de graves y agudos de la canción que suena y propone un ajuste suave.",
            "Empieza en \"solo sugerir\" y mira el número. Pasa a \"aplicar solo\" si te gusta lo que hace.",
            "Es una estimación sencilla, no un análisis de estudio. Si no te convence, apágalo."),
        "paramétrico" to TetiTip("Ecualizador paramétrico", "Aquí tú eliges cada banda: tipo de filtro, frecuencia, Q, ganancia y canal. Hasta 32 bandas.",
            "Para buscar un problema: sube mucho una banda con Q alto, muévela por las frecuencias hasta que el sonido molesto se haga más fuerte, y entonces bájala. Para sonido general usa Q bajo (ancho).",
            "Cada banda te dice qué zona toca. Cambios chicos (1 a 3 dB) casi siempre suenan mejor que los grandes."),
        "tipo" to TetiTip("Tipo de filtro", "Pico: sube o baja una zona. Shelf grave: mueve todo lo que queda por debajo. Shelf agudo: mueve todo lo de arriba. Pasa-bajos: corta lo agudo. Pasa-altos: corta lo grave. Pasa-banda: deja solo una zona. Notch: quita una zona muy angosta.",
            "Casi todo se hace con Pico. Usa Shelf para graves o agudos en general. Notch sirve para un zumbido fijo.", "Pasa-altos a 30 o 40 Hz quita retumbos que no se oyen y ahorran margen de volumen."),
        "frecuencia" to TetiTip("Frecuencia", "Dónde actúa la banda, en Hz. Baja = graves, alta = agudos.",
            "Muévela despacio con la canción sonando. Mira lo que te dice Teti de cada zona.", "Cada zona suena distinta: de abajo a arriba, retumbo, cuerpo, calidez, voz, presencia, brillo y aire."),
        "q" to TetiTip("Q (ancho de la banda)", "Qué tan angosta es la banda. Q bajo = ancha y suave. Q alto = estrecha y precisa.",
            "Q entre 0.5 y 1 para dar color general. Q de 4 o más para quitar un solo problema.", "Un Q muy alto con mucha ganancia suena a silbido. Si pasa, baja Q o ganancia."),
        "ganancia" to TetiTip("Ganancia", "Cuánto sube (+) o baja (−) esa zona, de −15 a +15 dB.",
            "Es más seguro bajar lo que sobra que subir lo que falta. Sube de a 1 dB.", "Subir mucho aumenta el volumen en esa zona y puede hacer que el limitador baje todo."),
        "canal" to TetiTip("Canal", "Aplica la banda a los dos lados, solo al izquierdo o solo al derecho.",
            "Útil si un oído oye distinto o un audífono suena desbalanceado.", "Si solo mueves un lado, la imagen se corre hacia el otro."),
        "preamp" to TetiTip("Preamp", "Baja o sube el volumen general antes de los filtros. Con el automático, la app lo baja justo lo que suben tus bandas, para evitar que se recorte.",
            "Déjalo en automático. Si subes graves y la música suena sucia, baja más el preamp.", "Al activar el EQ puede sonar más bajito: es el preamp evitando distorsión, no un error."),
        "limitador" to TetiTip("Limitador", "Se enciende cuando el sonido llegó al máximo y la app lo está bajando para que no se distorsione.",
            "Si parpadea seguido, baja el preamp o las ganancias.", "Un parpadeo ocasional en golpes fuertes es normal."),
        "autoeq" to TetiTip("Presets AutoEq", "AutoEq es un proyecto abierto que mide audífonos y calcula un ajuste que acerca su sonido a una curva de referencia.",
            "Toca el preset de tus audífonos y escucha una canción que conozcas. Luego puedes mover las bandas a tu gusto.", "Es un punto de partida: tu oreja, el sello y el códec Bluetooth cambian el resultado. No lo prometo mejor, solo distinto."),
        "por canción" to TetiTip("Preset por canción o por salida", "Guarda el paramétrico actual para la canción que suena o para la salida actual (parlante, cable o ese Bluetooth).",
            "Ajusta el EQ, luego toca guardar. Cuando suene esa canción o conectes esa salida, se carga solo.", "Si cambias algo en una canción con preset propio y no guardas, al pasar a la siguiente vuelves a tu ajuste general.")
    )
}

@Composable
fun TetiInfo(key: String) {
    val tip = TetiTips.map[key.lowercase()] ?: TetiTips2.map[key.lowercase()] ?: TetiTips3.map[key.lowercase()] ?: return
    if (!TetiInfoUi.on) return
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Info, "Teti te explica", tint = skinAccent(), modifier = Modifier.size(20.dp)) }
    if (open) {
        val st = remember { MascotState() }
        LaunchedEffect(Unit) { st.snapAll(); st.wink() }
        AlertDialog(onDismissRequest = { open = false }, confirmButton = { TextButton(onClick = { open = false }) { Text("Entendido") } },
            title = { Row(verticalAlignment = Alignment.CenterVertically) { MascotFace(st, skinAccent(), 48.dp); Spacer(Modifier.width(10.dp)); Text(tip.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) } },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Qué hace", fontWeight = FontWeight.SemiBold, color = skinAccent()); Text(tip.what, style = MaterialTheme.typography.bodyMedium)
                Text("Qué buscar", fontWeight = FontWeight.SemiBold, color = skinAccent()); Text(tip.look, style = MaterialTheme.typography.bodyMedium)
                Text("Qué escuchar", fontWeight = FontWeight.SemiBold, color = skinAccent()); Text(tip.hear, style = MaterialTheme.typography.bodyMedium)
                Text("Son guías generales de Teti. Tu oído y tus audífonos mandan.", style = MaterialTheme.typography.labelSmall)
            } })
    }
}

// ------------------------------------------------------------ guardar por cancion / salida y aplicar solo
fun peqSongKey(uri: String) = "pqsong_" + uri.hashCode()
fun peqDevKey(route: Int) = "pqdev_" + RouteKey.key(route)

@Composable
fun PeqAutoApply(prefs: SharedPreferences, d: DspState) {
    val uri = TetiNow.uri; val route = d.route; val tick = RouteKey.tick.intValue
    LaunchedEffect(uri, route, tick) {
        try {
            val song = if (uri.isNotEmpty()) prefs.getString(peqSongKey(uri), null) else null
            val dev = prefs.getString(peqDevKey(route), null)
            val want = song ?: dev
            val inOv = sB(prefs, "pq_in_ov", false)
            if (want != null) {
                if (!inOv) prefs.edit().putString("pq_base", Peq.snap(prefs)).putBoolean("pq_in_ov", true).apply()
                Peq.load(prefs, want); PeqBus.ver.intValue++
            } else if (inOv) {
                prefs.getString("pq_base", null)?.let { Peq.load(prefs, it) }
                prefs.edit().putBoolean("pq_in_ov", false).apply(); PeqBus.ver.intValue++
            }
        } catch (t: Throwable) { }
    }
}

// ------------------------------------------------------------ pantalla del parametrico
@Composable
fun PeqPro(d: DspState, prefs: SharedPreferences) {
    val v = PeqBus.ver.intValue
    key(v) { PeqProBody(d, prefs) }
}

private fun bandText(prefs: SharedPreferences, i: Int): String {
    val t = sI(prefs, "peq_${i}_t", 0).coerceIn(0, 6); val f = sF(prefs, "peq_${i}_f", Peq.defF(i)); val g = sF(prefs, "peq_${i}_g", 0f)
    return "${i + 1}: ${Peq.TYPES[t]} ${f.roundToInt()} Hz" + (if (t <= 2) " " + String.format("%+.1f", g) + " dB" else "")
}

@Composable
private fun PeqProBody(d: DspState, prefs: SharedPreferences) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(sB(prefs, "peq_on", false)) }
    var pre by remember { mutableStateOf(sF(prefs, "peq_pre", 0f).coerceIn(-24f, 24f)) }
    var apre by remember { mutableStateOf(sB(prefs, "peq_apre", true)) }
    val ons = remember { mutableStateListOf<Boolean>().also { l -> for (i in 0 until 32) l.add(Peq.isOn(prefs, i)) } }
    var tick by remember { mutableIntStateOf(0) }
    var gr by remember { mutableStateOf(0.0) }
    var msg by remember { mutableStateOf("") }
    var pasteOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var expanded by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) { while (true) { delay(100); gr = DspMeter.gainReductionDb } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            val txt = try { ctx.contentResolver.openInputStream(u)?.bufferedReader()?.use { it.readText() } } catch (t: Throwable) { null }
            val r = if (txt != null) Peq.parseAutoEq(txt) else null
            if (r != null) { Peq.apply(prefs, r.second); msg = "Cargué ${r.second.size} filtros del archivo." } else msg = "No encontré filtros en ese archivo. Uso el formato de texto de AutoEq."
        }
    }
    val song = TetiNow.uri
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { SectionHeader(Icons.Rounded.Tune, "Paramétrico (hasta 32 bandas)"); TetiInfo("paramétrico") }
        SwitchRowI(Icons.Rounded.PowerSettingsNew, "Activar paramétrico", "Apagarlo no borra tus valores", on) { on = it; prefs.edit().putBoolean("peq_on", it).apply() }
        if (sB(prefs, "pq_in_ov", false)) HelpI(Icons.Rounded.Bookmark, "Ahora suena un preset guardado para esta canción o esta salida. Lo que muevas aquí no se guarda hasta que toques guardar.")
        // curva de respuesta
        val curve = remember(tick, on, v0(prefs)) { peqCurve(prefs) }
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val w = size.width; val h = size.height
            drawLine(Color.Gray.copy(alpha = 0.5f), Offset(0f, h / 2), Offset(w, h / 2), 1f)
            val n = curve.size
            for (k in 1 until n) drawLine(if (on) Color(0xFF4FC3F7) else Color.Gray, Offset((k - 1) * w / (n - 1), h / 2 - (curve[k - 1] / 18f) * h / 2), Offset(k * w / (n - 1), h / 2 - (curve[k] / 18f) * h / 2), 3f)
        }
        Text("Curva del canal izquierdo, de 20 Hz a 20 kHz (escala ±18 dB). Es un cálculo, no una medición de tus audífonos.", style = MaterialTheme.typography.labelSmall)
        // limitador
        Row(verticalAlignment = Alignment.CenterVertically) {
            val hot = gr > 0.1
            Icon(if (hot) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle, null, tint = if (hot) Color(0xFFFFB74D) else skinAccent(), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (hot) "Limitador activo: bajando ${String.format("%.1f", gr)} dB. Baja el preamp o las ganancias." else "Limitador en reposo: sin recorte.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TetiInfo("limitador")
        }
        // preamp
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Preamp  (${String.format("%+.1f", pre)} dB)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); StepBar({ pre = (pre - 0.5f).coerceIn(-24f, 24f); prefs.edit().putFloat("peq_pre", pre).apply() }, { pre = 0f; prefs.edit().putFloat("peq_pre", 0f).apply() }, { pre = (pre + 0.5f).coerceIn(-24f, 24f); prefs.edit().putFloat("peq_pre", pre).apply() }); TetiInfo("preamp") }
        Slider(value = pre, onValueChange = { pre = (it * 2f).roundToInt() / 2f; prefs.edit().putFloat("peq_pre", pre).apply() }, valueRange = -24f..24f)
        SwitchRowI(Icons.Rounded.AutoFixHigh, "Preamp automático", "Baja el volumen lo justo para que las subidas no recorten", apre) { apre = it; prefs.edit().putBoolean("peq_apre", it).apply() }
        // presets AutoEq
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Presets AutoEq", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); TetiInfo("autoeq") }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Peq.BUILTIN.forEach { (name, txt, note) ->
                AssistChip(onClick = { Peq.parseAutoEq(txt)?.let { Peq.apply(prefs, it.second); msg = note } }, label = { Text(name) })
            }
            AssistChip(onClick = { picker.launch(arrayOf("text/*", "application/octet-stream")) }, label = { Text("Importar archivo") })
            AssistChip(onClick = { searchOpen = true }, label = { Text("Elegir mis audífonos (8.849)") })
            AssistChip(onClick = { pasteOpen = true }, label = { Text("Pegar texto") })
        }
        if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall)
        HelpI(Icons.Rounded.Info, "Busca tus audífonos en la base incluida (sin internet), o importa el archivo ParametricEQ.txt de tu modelo desde el selector de archivos, o pega su texto. Máximo 32 filtros.")
        // por cancion / salida
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Guardar este ajuste", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); TetiInfo("por canción") }
        val hasSong = song.isNotEmpty() && prefs.contains(peqSongKey(song)); val hasDev = prefs.contains(peqDevKey(d.route))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = song.isNotEmpty(), onClick = { prefs.edit().putString(peqSongKey(song), Peq.snap(prefs)).apply(); tick++; msg = "Guardado para esta canción." }) { Text(if (hasSong) "Actualizar canción" else "Para esta canción") }
            if (hasSong) TextButton(onClick = { prefs.edit().remove(peqSongKey(song)).apply(); tick++; msg = "Quité el preset de la canción." }) { Text("Quitar") }
            OutlinedButton(onClick = { prefs.edit().putString(peqDevKey(d.route), Peq.snap(prefs)).apply(); tick++; msg = "Guardado para esta salida." }) { Text(if (hasDev) "Actualizar salida" else "Para esta salida") }
            if (hasDev) TextButton(onClick = { prefs.edit().remove(peqDevKey(d.route)).apply(); tick++; msg = "Quité el preset de la salida." }) { Text("Quitar") }
        }
        // bandas
        val last = (0 until 32).lastOrNull { ons[it] } ?: -1
        for (i in 0 until 32) {
            if (!ons[i] && i > last) continue
            PeqBandRow(prefs, i, ons[i], expanded == i, { expanded = if (expanded == i) -1 else i }, { Peq.delete(prefs, i) }) { b -> ons[i] = b; prefs.edit().putBoolean("peq_${i}_on", b).apply(); tick++ }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val firstOff = (0 until 32).firstOrNull { !ons[it] }
            OutlinedButton(enabled = firstOff != null, onClick = { firstOff?.let { ons[it] = true; prefs.edit().putBoolean("peq_${it}_on", true).apply(); expanded = it; tick++ } }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(4.dp)); Text("Añadir banda") }
            TextButton(onClick = { val e = prefs.edit(); for (i in 0 until 32) e.putFloat("peq_${i}_g", 0f); e.apply(); PeqBus.ver.intValue++ }) { Text("Ganancias a 0") }
        }
        HelpI(Icons.Rounded.Info, "Abre una banda y toca Eliminar para quitarla (las de abajo suben un lugar). Se puede eliminar cualquiera, también las 8 primeras. El interruptor solo la apaga sin borrar sus valores.")
    }
    if (searchOpen) AutoEqSearchDialog(prefs, d.route, { msg = it; searchOpen = false }, { searchOpen = false })
    if (pasteOpen) {
        var txt by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { pasteOpen = false },
            confirmButton = { TextButton(onClick = { val r = Peq.parseAutoEq(txt); if (r != null) { Peq.apply(prefs, r.second); msg = "Cargué ${r.second.size} filtros." } else msg = "No encontré filtros en ese texto."; pasteOpen = false }) { Text("Cargar") } },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("Cancelar") } },
            title = { Text("Pegar texto de AutoEq") },
            text = { OutlinedTextField(txt, { txt = it }, Modifier.fillMaxWidth().heightIn(min = 160.dp), placeholder = { Text("Preamp: -5.7 dB\nFilter 1: ON PK Fc 100 Hz Gain 2.0 dB Q 1.0") }) })
    }
}

private fun v0(p: SharedPreferences) = (0 until 32).sumOf { (sF(p, "peq_${it}_g", 0f) * 10).toInt() + (sF(p, "peq_${it}_f", 0f)).toInt() + (sF(p, "peq_${it}_q", 0f) * 10).toInt() + sI(p, "peq_${it}_t", 0) * 7 + (if (Peq.isOn(p, it)) 3 else 0) }

private fun peqCurve(p: SharedPreferences): FloatArray {
    val fs = 48000.0
    val cs = ArrayList<DoubleArray>()
    val a = Peq.read(p)
    for (i in 0 until 32) {
        val o = 6 * i; if (a[o + 5] < 0.5f || a[o + 4].toInt() == 2) continue
        val t = a[o].toInt(); val f = a[o + 1].toDouble().coerceIn(20.0, 20000.0); val q = a[o + 2].toDouble(); val g = a[o + 3].toDouble()
        if (t <= 2 && abs(g) < 0.05) continue
        cs.add(when (t) { 1 -> Dz.lowShelfQ(fs, f, g, q); 2 -> Dz.highShelfQ(fs, f, g, q); 3 -> Dz.lowPass(fs, f, q); 4 -> Dz.highPass(fs, f, q); 5 -> Dz.bandPass(fs, f, q); 6 -> Dz.notch(fs, f, q); else -> Dz.peaking(fs, f, q, g) })
    }
    return FloatArray(120) { k ->
        val f = 20.0 * 1000.0.pow(k / 119.0); var m = 1.0
        for (c in cs) m *= Dz.mag(c, fs, f)
        (20 * log10(m)).toFloat().coerceIn(-18f, 18f)
    }
}

@Composable
private fun PeqBandRow(prefs: SharedPreferences, i: Int, on: Boolean, open: Boolean, onToggleOpen: () -> Unit, onDelete: () -> Unit, onOn: (Boolean) -> Unit) {
    var t by remember { mutableStateOf(sI(prefs, "peq_${i}_t", 0).coerceIn(0, 6)) }
    var f by remember { mutableStateOf(sF(prefs, "peq_${i}_f", Peq.defF(i)).coerceIn(20f, 20000f)) }
    var q by remember { mutableStateOf(sF(prefs, "peq_${i}_q", 1f).coerceIn(0.1f, 12f)) }
    var g by remember { mutableStateOf(sF(prefs, "peq_${i}_g", 0f).coerceIn(-15f, 15f)) }
    var c by remember { mutableStateOf(sI(prefs, "peq_${i}_c", 0).coerceIn(0, 2)) }
    SCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onToggleOpen() }) {
                Switch(on, onOn)
                Spacer(Modifier.width(8.dp))
                Text("Banda ${i + 1}: ${Peq.TYPES[t]} ${f.roundToInt()} Hz" + (if (t <= 2) " " + String.format("%+.1f", g) + " dB" else "") + (if (c != 0) " (${Peq.CHS[c]})" else ""), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            }
            if (open) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Tipo", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)); TetiInfo("tipo") }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Peq.TYPES.forEachIndexed { k, n -> FilterChip(selected = t == k, onClick = { t = k; prefs.edit().putInt("peq_${i}_t", k).apply() }, label = { Text(n) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Frecuencia: ${f.roundToInt()} Hz", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)); StepBar({ f = (f / 1.0595f).coerceIn(20f, 20000f); prefs.edit().putFloat("peq_${i}_f", f).apply() }, { f = Peq.defF(i); prefs.edit().putFloat("peq_${i}_f", f).apply() }, { f = (f * 1.0595f).coerceIn(20f, 20000f); prefs.edit().putFloat("peq_${i}_f", f).apply() }); TetiInfo("frecuencia") }
                Slider(value = V29.fToPos(f), onValueChange = { f = V29.posToF(it); prefs.edit().putFloat("peq_${i}_f", f).apply() })
                Text("Zona: " + Peq.zone(f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Q: ${String.format("%.2f", q)}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)); StepBar({ q = ((q - 0.1f) * 100f).roundToInt().coerceAtLeast(10) / 100f; prefs.edit().putFloat("peq_${i}_q", q).apply() }, { q = 1f; prefs.edit().putFloat("peq_${i}_q", 1f).apply() }, { q = ((q + 0.1f) * 100f).roundToInt().coerceAtMost(1200) / 100f; prefs.edit().putFloat("peq_${i}_q", q).apply() }); TetiInfo("q") }
                Slider(value = (ln(q / 0.1f) / ln(120f)).coerceIn(0f, 1f), onValueChange = { val nq = 0.1f * 120f.pow(it); q = (nq * 100f).roundToInt() / 100f; prefs.edit().putFloat("peq_${i}_q", q).apply() })
                if (t <= 2) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Ganancia: ${String.format("%+.1f", g)} dB", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)); StepBar({ g = ((g - 0.5f) * 10f).roundToInt().coerceAtLeast(-150) / 10f; prefs.edit().putFloat("peq_${i}_g", g).apply() }, { g = 0f; prefs.edit().putFloat("peq_${i}_g", 0f).apply() }, { g = ((g + 0.5f) * 10f).roundToInt().coerceAtMost(150) / 10f; prefs.edit().putFloat("peq_${i}_g", g).apply() }); TetiInfo("ganancia") }
                    Slider(value = g, onValueChange = { g = (it * 10f).roundToInt() / 10f; prefs.edit().putFloat("peq_${i}_g", g).apply() }, valueRange = -15f..15f)
                } else Text("Este tipo de filtro no usa ganancia.", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Canal", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f)); TetiInfo("canal") }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Peq.CHS.forEachIndexed { k, n -> FilterChip(selected = c == k, onClick = { c = k; prefs.edit().putInt("peq_${i}_c", k).apply() }, label = { Text(n) }) } }
                OutlinedButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, null); Spacer(Modifier.width(6.dp)); Text("Eliminar esta banda") }
            }
        }
    }
}
