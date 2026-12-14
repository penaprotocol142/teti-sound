package com.audiophile.ldacplayer

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 29.10: base AutoEq completa dentro de la app (assets/autoeq_db.tsv: nombre, fuente, preamp, filtros). Licencia MIT, ver NOTICE. */
class AeEntry(val name: String, val by: String, val pre: String, val filters: String) { val low = name.lowercase() }

object AutoEqDb {
    @Volatile var all: List<AeEntry>? = null
    suspend fun load(ctx: Context): List<AeEntry> {
        all?.let { return it }
        val l = withContext(Dispatchers.IO) {
            val out = ArrayList<AeEntry>(9000)
            try {
                ctx.assets.open("autoeq_db.tsv").bufferedReader(Charsets.UTF_8).useLines { ls ->
                    for (line in ls) { val f = line.split('\t'); if (f.size >= 4) out.add(AeEntry(f[0], f[1], f[2], f[3])) }
                }
            } catch (t: Throwable) { }
            out as List<AeEntry>
        }
        all = l; return l
    }
    fun search(l: List<AeEntry>, q: String): List<AeEntry> {
        val t = q.lowercase().split(' ', '-', '_').filter { it.isNotBlank() }
        if (t.isEmpty()) return emptyList()
        return l.filter { e -> t.all { e.low.contains(it) } }.sortedWith(compareBy({ !it.low.startsWith(t[0]) }, { it.name.length }, { it.name })).take(80)
    }
    fun toBands(e: AeEntry): List<PeqBand> {
        val sb = StringBuilder("Preamp: ${e.pre} dB\n")
        e.filters.split(';').forEachIndexed { i, s -> val p = s.split(' '); if (p.size >= 4) sb.append("Filter ${i + 1}: ON ${p[0]} Fc ${p[1]} Hz Gain ${p[2]} dB Q ${p[3]}\n") }
        return Peq.parseAutoEq(sb.toString())?.second ?: emptyList()
    }
}

@Composable
fun AutoEqSearchDialog(prefs: SharedPreferences, route: Int = -1, onDone: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var db by remember { mutableStateOf(AutoEqDb.all) }
    LaunchedEffect(Unit) { if (db == null) db = AutoEqDb.load(ctx) }
    val detected = remember { RouteKey.name.trim() }
    var q by remember { mutableStateOf(if (route == 2) detected else "") }
    var peqOn by remember { mutableStateOf(sB(prefs, "peq_on", false)) }
    var notice by remember { mutableStateOf(false) }
    val res = remember(q, db) { db?.let { AutoEqDb.search(it, q) } ?: emptyList() }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        title = { Row(verticalAlignment = Alignment.CenterVertically) { Text("Elegir mis audífonos", Modifier.weight(1f)); TetiInfo("buscar autoeq") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, label = { Text("Marca o modelo, ej: moondrop, sony wh") }, modifier = Modifier.fillMaxWidth())
                if (route == 2 && detected.isNotBlank()) Text("Detecté tu Bluetooth: " + detected + ". Si está en la lista, tócalo; si no, ajusta el nombre.", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Comparar: perfil encendido", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); Switch(peqOn, { peqOn = it; prefs.edit().putBoolean("peq_on", it).apply(); PeqBus.ver.intValue++ }) }
                val d = db
                Text(if (d == null) "Cargando la base..." else if (q.isBlank()) "${d.size} perfiles sin internet. Escribe para buscar." else if (res.isEmpty()) "Sin resultados. Prueba con menos palabras." else "${res.size}${if (res.size == 80) "+" else ""} resultados. Toca uno para cargarlo.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(res) { e ->
                        Column(Modifier.fillMaxWidth().clickable {
                            val b = AutoEqDb.toBands(e)
                            if (b.isNotEmpty()) { Peq.apply(prefs, b); peqOn = true; if (route >= 0) prefs.edit().putString(peqDevKey(route), Peq.snap(prefs)).apply(); onDone("Cargué ${e.name} (${e.by}): ${b.size} filtros. Preamp automático encendido." + (if (route >= 0) " Guardado para esta salida." else "")) }
                        }.padding(vertical = 6.dp)) {
                            Text(e.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(e.by, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                        }
                        HorizontalDivider()
                    }
                }
                TextButton(onClick = { notice = !notice }) { Text(if (notice) "Ocultar aviso de licencia" else "Créditos y licencia (MIT)") }
                if (notice) {
                    val t = remember { try { ctx.assets.open("NOTICE-AutoEq-MIT.txt").bufferedReader().readText() } catch (t: Throwable) { "" } }
                    Text("Base de datos AutoEq de Jaakko Pasanen, licencia MIT. Mediciones de Super Review, oratory1990, crinacle, Innerfidelity, Rtings, HypetheSonics y otros, según cada fila. Son ajustes calculados: un punto de partida, no una promesa de mejor sonido.\n\n$t", style = MaterialTheme.typography.labelSmall)
                }
            }
        })
}

/** Linea con icono de Teti para un menu o interruptor suelto. */
@Composable
fun InfoLine(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) { TetiInfo(key); Text(label, style = MaterialTheme.typography.labelMedium, color = skinAccent()) }
}

object TetiTips2 {
    val map: Map<String, TetiTip> = mapOf(
        "efectos" to TetiTip("Efectos (interruptor general)", "Si está apagado, la música suena tal cual el archivo. Al encenderlo se activan los efectos que tengas prendidos abajo.",
            "Empieza con todo apagado y enciende de a uno, escuchando una canción que conozcas bien.", "Compara apagando y prendiendo el interruptor: si no notas diferencia, ese efecto no te hace falta."),
        "ancho estéreo" to TetiTip("Ancho estéreo", "Separa más la izquierda y la derecha. 1.00 es el sonido original.",
            "Súbelo de a poco. Más de 1.5 suele sonar hueco.", "Si la voz del cantante deja de sentirse al centro, bájalo."),
        "espacial 3d" to TetiTip("Espacial 3D", "Saca los sonidos hacia los lados y le da sensación de sala.",
            "Ponlo entre 20 y 40 % para empezar. Funciona mejor con audífonos.", "Si todo suena lejano o con eco, bájalo."),
        "cristalizador" to TetiTip("Cristalizador", "Resalta agudos y ataques (platillos, voces) para que se oiga más detalle.",
            "Súbelo de a poco con una canción grabada algo apagada.", "Si las eses (sss) molestan o cansa el oído, bájalo."),
        "graves" to TetiTip("Refuerzo de graves", "Sube la zona del bombo y el bajo, con margen de volumen automático para no distorsionar.",
            "Pruébalo en 20 o 30 %. Si usas el ecualizador para graves, no lo dupliques con este.", "Si el grave tapa las voces o retumba, bájalo."),
        "armónicos" to TetiTip("Graves armónicos", "Crea armónicos del grave en zona media-baja. El oído \"completa\" la nota grave aunque el parlante o los audífonos no lleguen tan abajo.",
            "Sirve sobre todo en parlantes chicos o audífonos livianos de grave.", "Más cantidad da más presencia pero menos limpieza. Con audífonos con buen grave suele sobrar."),
        "expansivos" to TetiTip("Graves expansivos", "Refuerza el sub-grave profundo (unos 55 Hz) con limitador.",
            "Úsalo bajito y con música que tenga sub-grave real (electrónica, hip hop).", "Cuidado en parlantes pequeños: pueden vibrar o sonar sucios."),
        "crossfeed" to TetiTip("Crossfeed", "Mezcla un poco del canal opuesto, filtrado en graves, para que con audífonos el sonido no quede pegado a cada oído.",
            "Sube de a poco, entre 10 y 30 %. Es solo para audífonos.", "Las grabaciones viejas con voz muy a un lado son las que más lo agradecen."),
        "modo noche" to TetiTip("Modo noche", "Comprime los golpes fuertes y sube lo suave para tener volumen más parejo a bajo volumen.",
            "Úsalo de noche o en lugares ruidosos.", "Quita dinámica: no es para escuchar con atención ni para cuando quieres la música tal cual."),
        "perfil por salida" to TetiTip("Perfil por salida", "Guarda y carga solo una configuración distinta para parlante, audífonos con cable y Bluetooth.",
            "Ajusta cada salida una vez, con ella conectada.", "Al cambiar de salida el sonido cambia solo: es el perfil, no un error."),
        "presets" to TetiTip("Presets", "Un preset es un ajuste ya hecho (efectos y ecualizador) para probar rápido.",
            "Toca uno mientras suena una canción que conozcas. Tus presets guardados salen aparte.", "Si ninguno te gusta, parte de Plano y sube o baja una zona a la vez."),
        "a/b" to TetiTip("Comparar A/B", "Alterna entre tu ajuste actual y el anterior con un solo toque.",
            "Cambia algo y toca para ir y volver, en la misma parte de la canción.", "A igual volumen, lo más fuerte parece mejor. Fíjate si el cambio de verdad suena mejor o solo más alto."),
        "fundido" to TetiTip("Fundido entre pistas", "Baja el volumen al final de una canción y lo sube al empezar la siguiente.",
            "3 a 5 segundos es lo normal. En 0 queda apagado.", "No mezcla las dos pistas a la vez. En discos en vivo o continuos déjalo en 0."),
        "replaygain" to TetiTip("Nivelar volumen (ReplayGain)", "Usa las etiquetas del archivo para que todas las canciones suenen parecido de fuerte.",
            "Por pista para listas mezcladas, por álbum para discos completos.", "Sin etiquetas no cambia nada. El limitador evita que suba demasiado."),
        "buscar autoeq" to TetiTip("Buscar audífonos (AutoEq)", "La app trae la base completa de AutoEq: miles de audífonos con un ajuste calculado a partir de su medición.",
            "Escribe la marca y el modelo, abre el resultado más parecido al tuyo (misma fuente de medición si hay varias) y carga.", "Es un punto de partida. Cambia la unidad, el sello y el códec Bluetooth. Compara con A/B y ajusta a tu gusto."),
    )
}
