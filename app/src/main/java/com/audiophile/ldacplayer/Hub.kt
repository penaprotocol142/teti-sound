package com.audiophile.ldacplayer

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 29.1: ajustes de sonido en una seccion propia, por categorias, con pestanas y deslizar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SoundHub(d: DspState, prefs: SharedPreferences) {
    val titles = listOf("Efectos", "Paramétrico", "Audífonos", "Automático", "Salida y calidad", "Guía")
    val pager = rememberPagerState(initialPage = sI(prefs, "hub_page", 0).coerceIn(0, 5)) { 6 }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { prefs.edit().putInt("hub_page", pager.currentPage).apply() }
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 8.dp) {
            titles.forEachIndexed { i, t -> Tab(selected = pager.currentPage == i, onClick = { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t) }) }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { p ->
            when (p) {
                0 -> EffectsTab(d)
                1 -> PeqPro(d, prefs)
                2 -> Cf29(prefs)
                3 -> Auto29(prefs)
                4 -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) { ExtrasSettings(prefs) }
                else -> Glossary()
            }
        }
    }
}

@Composable
fun Glossary() {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(Icons.Rounded.MenuBook, "Guía de funciones")
        HelpI(Icons.Rounded.Equalizer, "EQ gráfico: sube o baja zonas fijas de frecuencia (graves, medios, agudos).")
        HelpI(Icons.Rounded.Tune, "EQ paramétrico: hasta 32 bandas; tú eliges tipo de filtro, frecuencia, Q, ganancia y canal. Toca la i de Teti en cada cosa para que te explique.")
        HelpI(Icons.Rounded.Headphones, "Presets AutoEq: ajustes calculados para modelos de audífonos. Se importan desde archivo o texto, sin internet.")
        HelpI(Icons.Rounded.Straighten, "Q: ancho de la banda. Alto = estrecha, bajo = ancha.")
        HelpI(Icons.Rounded.South, "Shelf grave: sube o baja todo por debajo de una frecuencia.")
        HelpI(Icons.Rounded.North, "Shelf agudo: sube o baja todo por encima de una frecuencia.")
        HelpI(Icons.Rounded.Headphones, "Crossfeed: mezcla un poco de cada canal en el otro, para audífonos.")
        HelpI(Icons.Rounded.Shield, "Limitador: evita que el sonido pase del máximo y se distorsione. Si baja el volumen en picos, es normal.")
        HelpI(Icons.Rounded.Waves, "Sonido 3D: ensancha el sonido estéreo. Mucho puede sonar raro.")
        HelpI(Icons.Rounded.AutoFixHigh, "Ajuste automático: propone corregir graves y agudos por pista, máximo ±3 dB.")
        HelpI(Icons.Rounded.HighQuality, "Salida float (hires_float): procesa en alta precisión. Que llegue así al DAC depende de Android y del dispositivo.")
        HelpI(Icons.Rounded.Usb, "Bit-perfect USB: envía las muestras sin tocar. Solo si Android lo acepta con tu DAC; la app te dice qué reporta Android.")
        HelpI(Icons.Rounded.GraphicEq, "ReplayGain: iguala el volumen entre pistas usando etiquetas del archivo. Sin etiquetas no hace nada.")
        HelpI(Icons.Rounded.Save, "Respaldo: guarda tus ajustes en un archivo. Está en la página Salida y calidad.")
    }
}

fun readMeta(ctx: Context, t: AudioTrackItem): List<Pair<String, String>> {
    val out = ArrayList<Pair<String, String>>()
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(ctx, t.uri)
        fun add(label: String, key: Int, fmt: (String) -> String = { it }) { try { r.extractMetadata(key)?.takeIf { it.isNotBlank() }?.let { out.add(label to fmt(it)) } } catch (e: Throwable) { } }
        add("Título", MediaMetadataRetriever.METADATA_KEY_TITLE)
        add("Artista", MediaMetadataRetriever.METADATA_KEY_ARTIST)
        add("Álbum", MediaMetadataRetriever.METADATA_KEY_ALBUM)
        add("Género", MediaMetadataRetriever.METADATA_KEY_GENRE)
        add("Año", MediaMetadataRetriever.METADATA_KEY_YEAR)
        add("Pista", MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
        add("Duración", MediaMetadataRetriever.METADATA_KEY_DURATION) { fmtTime(it.toLongOrNull() ?: 0L) }
        add("Bitrate del archivo", MediaMetadataRetriever.METADATA_KEY_BITRATE) { (((it.toLongOrNull() ?: 0L) / 1000L)).toString() + " kbps" }
        add("Tipo", MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
    } catch (e: Throwable) { out.add("Etiquetas" to "No se pudieron leer") } finally { try { r.release() } catch (e: Throwable) { } }
    return out
}

fun trackInfoText(ctx: Context, prefs: SharedPreferences?, t: AudioTrackItem, meta: List<Pair<String, String>>): String {
    val te = DspMeter.trackEnc
    val sb = StringBuilder()
    sb.append(t.title).append(" - ").append(t.artist).append("\n")
    sb.append("Salida: ").append(RouteInfo.text(ctx, prefs)).append("\n")
    sb.append("Bit-perfect: ").append(if (BP.active) "sí (" + BP.status + ")" else "no").append("\n")
    if (te != 0) sb.append("Entregado a Android: ").append(encName(te)).append(", ").append(DspMeter.trackRate / 1000.0).append(" kHz\n")
    if (DspMeter.srcInfo.isNotBlank()) sb.append("Archivo: ").append(DspMeter.srcInfo).append("\n")
    sb.append("Archivo: ").append(t.fileName).append("\n")
    for ((k, v) in meta) sb.append(k).append(": ").append(v).append("\n")
    sb.append("(Lo que reporta Android; no es una medición del sonido)")
    return sb.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackInfoSheet(t: AudioTrackItem, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("pulseldac_ultra_prefs", 0) }
    var meta by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var live by remember { mutableStateOf("") }
    LaunchedEffect(t.uri) { meta = try { readMeta(ctx, t) } catch (e: Throwable) { emptyList() } }
    LaunchedEffect(t.uri, meta) { while (true) { live = trackInfoText(ctx, prefs, t, meta); delay(700) } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Calidad de sonido y pista", style = MaterialTheme.typography.titleLarge)
            HelpI(Icons.Rounded.Headphones, "Salida: " + RouteInfo.text(ctx, prefs))
            HelpI(Icons.Rounded.Usb, "Bit-perfect: " + (if (BP.active) "sí. " + BP.status else "no. " + BP.status))
            val te = DspMeter.trackEnc
            HelpI(Icons.Rounded.HighQuality, if (te != 0) "Entregado a Android: " + encName(te) + ", " + (DspMeter.trackRate / 1000.0) + " kHz" else "Entregado a Android: sin datos todavía")
            if (DspMeter.srcInfo.isNotBlank()) HelpI(Icons.Rounded.AudioFile, "Entrada: " + DspMeter.srcInfo)
            HelpI(Icons.Rounded.Description, "Archivo: " + t.fileName)
            for ((k, v) in meta) HelpI(Icons.Rounded.Info, "$k: $v")
            Text("Esto es lo que reporta Android. No mide el sonido real ni lo que hace el DAC.", style = MaterialTheme.typography.labelSmall)
            Button(onClick = {
                val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, trackInfoText(ctx, prefs, t, meta)) }
                try { ctx.startActivity(Intent.createChooser(i, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Throwable) { }
            }) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Compartir") }
            Spacer(Modifier.height(16.dp))
        }
    }
}
