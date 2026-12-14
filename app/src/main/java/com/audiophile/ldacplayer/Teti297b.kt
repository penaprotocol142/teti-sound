package com.audiophile.ldacplayer

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.sin

// ============================================================ 29.7: Teti grande, asistente, tour, ayudas y guia de efectos

/** Sonidito corto generado en codigo (sin archivos ni permisos). Se puede apagar en Ajustes. */
object TetiSfx {
    @Volatile var on = true
    fun load(p: SharedPreferences) { on = sB(p, "sfx_on", true) }
    fun blip(kind: Int = 0) {
        if (!on) return
        Thread {
            try {
                val sr = 22050; val n = sr * 130 / 1000
                val f0 = intArrayOf(740, 520, 980, 440)[kind and 3].toDouble()
                val buf = ShortArray(n)
                var ph = 0.0
                for (i in 0 until n) {
                    val x = i.toDouble() / n
                    val f = f0 * (1.0 + 0.45 * x * (if (kind == 3) -1 else 1))
                    ph += 2 * PI * f / sr
                    val env = (1.0 - x) * (1.0 - x) * minOf(1.0, i / 120.0)
                    buf[i] = (sin(ph) * env * 7000).toInt().toShort()
                }
                val at = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(n * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                at.write(buf, 0, n); at.play(); Thread.sleep(220); at.release()
            } catch (t: Throwable) { }
        }.start()
    }
}

/** Texto que va saliendo letra por letra mientras Teti mueve la boca. */
@Composable
fun rememberTalk(state: MascotState, text: String): String {
    var shown by remember(text) { mutableIntStateOf(0) }
    LaunchedEffect(text) { shown = 0; while (shown < text.length) { delay(22); shown++ } }
    LaunchedEffect(text) {
        while (shown < text.length) {
            state.mouthO.animateTo(0.2f + (Math.random() * 0.35).toFloat(), tween(100)); delay(25)
            state.mouthO.animateTo(0.04f, tween(90)); delay(15)
        }
        state.mouthO.animateTo(0f, tween(160))
    }
    return text.take(shown)
}

class TetiAction(val icon: ImageVector, val label: String, val help: String, val run: () -> Unit)

const val TETI_INTRO = "Soy Teti. Toca una opción y te explico qué hago por ti. Toca otra vez para hacerlo."

@Composable
private fun TetiRowButton(a: TetiAction, selected: Boolean, acc: Color, onTap: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) acc.copy(alpha = 0.18f) else Color.Transparent).clickable { onTap() }.padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(a.icon, null, tint = acc)
        Spacer(Modifier.width(12.dp))
        Text(a.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
        if (selected) Text("Toca de nuevo", style = MaterialTheme.typography.labelSmall, color = acc)
    }
}

/** Menu asistente de la pantalla principal: baja desde arriba con Teti hablando. */
@Composable
fun TetiAssistDropdown(actions: List<TetiAction>, tint: Color, onClose: () -> Unit) {
    val st = remember { MascotState() }
    var sel by remember { mutableIntStateOf(-1) }
    var vis by remember { mutableStateOf(false) }
    val say = rememberTalk(st, if (sel in actions.indices) actions[sel].help else TETI_INTRO)
    LaunchedEffect(Unit) { vis = true; st.snapAll(); TetiSfx.blip(2); st.surprise() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }) {
        AnimatedVisibility(vis, enter = expandVertically(expandFrom = Alignment.Top, animationSpec = tween(320)) + fadeIn(tween(240)), exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 58.dp, start = 12.dp, end = 12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    MascotFace(st, tint, 72.dp)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.16f)).padding(10.dp).heightIn(min = 72.dp)) {
                        Text(say, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    actions.forEachIndexed { i, a ->
                        TetiRowButton(a, sel == i, tint) {
                            TetiSfx.blip(0)
                            if (sel == i) { onClose(); a.run() } else sel = i
                        }
                    }
                }
            }
        }
    }
}

/** Menu circular alrededor de Teti en su pantalla grande. */
@Composable
fun TetiRing(actions: List<TetiAction>, tint: Color, faceDp: Dp, st: MascotState, onClose: () -> Unit) {
    var sel by remember { mutableIntStateOf(-1) }
    val open = remember { Animatable(0f) }
    val say = rememberTalk(st, if (sel in actions.indices) actions[sel].help else TETI_INTRO)
    LaunchedEffect(Unit) { TetiSfx.blip(2); open.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 180f)) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f * open.value.coerceIn(0f, 1f))).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }, contentAlignment = Alignment.Center) {
        val n = actions.size
        val r = faceDp * 0.5f + 62.dp
        actions.forEachIndexed { i, a ->
            val ang = -PI / 2 + 2 * PI * i / n
            val on = sel == i
            Column(Modifier.offset(x = r * cos(ang).toFloat() * open.value, y = r * sin(ang).toFloat() * open.value).scale(0.4f + 0.6f * open.value).alpha(open.value.coerceIn(0f, 1f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { TetiSfx.blip(0); if (on) { onClose(); a.run() } else sel = i },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(if (on) 60.dp else 52.dp).clip(CircleShape).background(if (on) tint else MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                    Icon(a.icon, a.label, tint = if (on) Color(0xFF0D1114) else tint)
                }
                Text(a.label, style = MaterialTheme.typography.labelSmall, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 78.dp), maxLines = 2)
            }
        }
        Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
            Text(say, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ------------------------------------------------------------ temporizador de sueño (usa el que ya existe)
@Composable
fun TetiTimerDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(onDismissRequest = onClose, title = { Text("Temporizador") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("La música se apaga sola con un desvanecido.", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (m in listOf(10, 15, 30, 45, 60, 90)) AssistChip(onClick = { try { SleepTimer.startMinutes(m) } catch (t: Throwable) { }; onClose() }, label = { Text("$m min") })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in listOf(1, 2, 3, 5)) AssistChip(onClick = { try { SleepTimer.startTracks(c) } catch (t: Throwable) { }; onClose() }, label = { Text(if (c == 1) "1 canción" else "$c canciones") })
                }
                if (try { SleepTimer.active() } catch (t: Throwable) { false }) OutlinedButton(onClick = { try { SleepTimer.cancel() } catch (t: Throwable) { }; onClose() }) { Text("Cancelar el temporizador") }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } })
}


// ------------------------------------------------------------ Teti grande
fun danceFor(genre: String): Int {
    val g = tetiNorm(genre)
    fun has(vararg k: String) = k.any { g.contains(it) }
    return when {
        g.isBlank() -> -1
        has("rock", "metal", "punk", "grunge", "hardcore", "hard rock") -> 1
        has("salsa", "reggaeton", "reguet", "merengue", "bachata", "cumbia", "reggae", "latin", "tropical", "vallenato", "regional", "samba", "bossa", "ska") -> 2
        has("classic", "clasic", "jazz", "ambient", "chill", "acoustic", "acustic", "folk", "blues", "soul", "instrumental", "new age", "lounge", "opera", "piano") -> 3
        has("hip hop", "hip-hop", "rap", "trap", "r&b", "rnb", "drill") -> 4
        has("pop", "dance", "electro", "house", "techno", "trance", "edm", "disco", "funk") -> 0
        else -> 0
    }
}
val danceNames = listOf("Rebote", "Cabeceo", "Vaivén", "Suave", "Trote")

suspend fun readGenre(ctx: Context, u: Uri): String = withContext(Dispatchers.IO) {
    if (u.scheme?.startsWith("http") == true) return@withContext ""
    try {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(ctx, u); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE) ?: "" } finally { try { r.release() } catch (t: Throwable) { } }
    } catch (t: Throwable) { "" }
}

@Composable
fun TetiBig(track: AudioTrackItem?, art: Bitmap?, isPlaying: Boolean, rhythm: RhythmEnergy, parsed: ParsedLyrics?, activeLine: Int, pos: Long, dur: Long,
            actions: List<TetiAction>, prefs: SharedPreferences, onPlay: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { MascotState() }
    var hud by remember { mutableStateOf("") }
    var hudVer by remember { mutableIntStateOf(0) }
    LaunchedEffect(hudVer) { if (hudVer > 0) { delay(900); hud = "" } }
    val posN by rememberUpdatedState(pos); val durN by rememberUpdatedState(dur); val seekN by rememberUpdatedState(onSeek)
    val nextN by rememberUpdatedState(onNext); val prevN by rememberUpdatedState(onPrev)
    var vol by remember { mutableFloatStateOf(0.5f) }
    val volTimes = remember { ArrayList<Long>() }
    var lastSurprise by remember { mutableLongStateOf(0L) }
    val volStep: (Int) -> Unit = { steps ->
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        if (am != null && steps != 0) {
            val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            val nv = (cur + steps).coerceIn(0, mx)
            try { am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, nv, 0) } catch (e: Throwable) { }
            vol = nv.toFloat() / mx
            hud = "Volumen " + (nv * 100 / mx) + "%"; hudVer++
            val now = System.currentTimeMillis(); volTimes.add(now); volTimes.removeAll { now - it > 500 }
            if (volTimes.size >= 5 && now - lastSurprise > 1500) { lastSurprise = now; volTimes.clear(); scope.launch { st.surprise() } }
        }
    }
    LaunchedEffect(Unit) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return@LaunchedEffect
        var last = -1
        while (true) {
            val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1); val c = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            vol = c.toFloat() / mx
            if (last >= 0 && abs(c - last) >= 4 && System.currentTimeMillis() - lastSurprise > 1500) { lastSurprise = System.currentTimeMillis(); st.surprise() }
            last = c; delay(150)
        }
    }
    val lift by animateFloatAsState(-(vol - 0.5f) * 90f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow), label = "lift")
    val accent = skinAccent()
    var artColors by remember { mutableStateOf(sB(prefs, "big_art", true)) }
    var tetiOn by remember { mutableStateOf(sB(prefs, "big_active", true)) }
    var sing by remember { mutableStateOf(false) }
    var ring by remember { mutableStateOf(false) }
    var showLib by remember { mutableStateOf(false) }
    var outfit by remember { mutableIntStateOf(prefs.getInt("big_outfit", 1).coerceIn(0, 3)) }
    var stage by remember { mutableIntStateOf(prefs.getInt("big_stage", 1).coerceIn(0, 5)) }
    var chip by remember { mutableStateOf("") }
    var chipVer by remember { mutableIntStateOf(0) }
    LaunchedEffect(chipVer) { if (chipVer > 0) { delay(4500); chip = "" } }
    LaunchedEffect(Unit) {
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        chip = when (hr) { in 0..5 -> "🌙 ¿Sesión de madrugada con Teti Sound?"; in 6..11 -> "☀ ¡Buenos días! ¿Qué escuchamos hoy?"; in 12..18 -> "🎧 ¡A darle play con Teti Sound!"; else -> "✨ Noche perfecta para buena música" }
        chipVer++
    }
    LaunchedEffect(vol > 0.88f && isPlaying) {
        if (vol > 0.88f && isPlaying) { var n = 0; while (true) { delay(1000); n++; if (n == 45) { chip = "💛 Volumen muy alto por rato: cuida tus oídos"; chipVer++ } } }
    }
    DisposableEffect(Unit) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        var first = true
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) {
                if (first) { first = false; return }
                val d = added?.firstOrNull { it.isSink && it.type in setOf(3, 4, 7, 8, 22, 26, 27) } ?: return
                chip = "🎧 " + d.productName + " conectado. Su corrección: Efectos > Audífonos > Buscar mis audífonos"; chipVer++
            }
        }
        try { am?.registerAudioDeviceCallback(cb, null) } catch (t: Throwable) { }
        onDispose { try { am?.unregisterAudioDeviceCallback(cb) } catch (t: Throwable) { } }
    }
    var waveUntil by remember { mutableLongStateOf(0L) }
    var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(waveUntil) { if (waveUntil > 0) { delay(1300); beat++ } }
    val artTint = remember(art) { ArtAccent.fromBitmap(art) }
    val tint by animateColorAsState(if (artColors && artTint != null) artTint else accent, tween(600), label = "tetiTint")
    var genre by remember { mutableStateOf("") }
    LaunchedEffect(track?.uri) { genre = track?.uri?.let { readGenre(ctx, it) } ?: "" }
    var style by remember { mutableStateOf(0) }
    LaunchedEffect(genre) { style = danceFor(genre).let { if (it < 0) 0 else it } }
    LaunchedEffect(isPlaying, tetiOn, style) { while (isPlaying && tetiOn) { delay(if (style == 3) 900L else 520L); beat++ } }
    val rh = rememberUpdatedState(rhythm)
    val animOk = MascotUi.anim
    val sway = remember { Animatable(0f) }
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(Unit) { st.snapAll() }
    LaunchedEffect(tetiOn) { if (!tetiOn) { st.lidL.animateTo(0.06f, tween(300)); st.lidR.animateTo(0.06f, tween(300)) } else st.rest() }
    LaunchedEffect(Unit) { while (true) { delay(2600L + (Math.random() * 3400).toLong()); if (tetiOn) st.blinkNatural() } }
    // se duerme si la musica esta en pausa y despierta al reanudar
    LaunchedEffect(isPlaying, tetiOn) {
        if (!tetiOn) return@LaunchedEffect
        if (!isPlaying) { delay(6000); st.setSleepy(true) } else if (st.sleepy) { st.setSleepy(false); st.surprise() }
    }
    // al cambiar de cancion mira de lado y guiña
    LaunchedEffect(track?.uri) { if (tetiOn && track != null) { st.glance(if (Math.random() < 0.5) 1f else -1f); st.wink() } }
    // mirada viva: la vista se mueve sola de vez en cuando y la carita respira
    LaunchedEffect(tetiOn, animOk, style) {
        if (!tetiOn || !animOk) return@LaunchedEffect
        while (true) {
            delay(1400L + (Math.random() * 2600).toLong())
            if (style == 2 && isPlaying) continue
            val tx = ((Math.random() * 2 - 1) * 0.4).toFloat(); val ty = ((Math.random() * 2 - 1) * 0.25).toFloat()
            launch { st.lookY.animateTo(ty, tween(220, easing = FastOutSlowInEasing)) }
            st.look.animateTo(tx, tween(220, easing = FastOutSlowInEasing))
            delay(500L + (Math.random() * 900).toLong())
            launch { st.lookY.animateTo(0f, tween(380, easing = FastOutSlowInEasing)) }
            st.look.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
        }
    }
    // baile
    LaunchedEffect(isPlaying, tetiOn, animOk, style, outfit) {
        if (!isPlaying || !tetiOn || !animOk || outfit != 0) { sway.animateTo(0f, tween(250)); tilt.animateTo(0f, tween(250)); st.rest(); return@LaunchedEffect }
        val t0 = System.nanoTime(); var tPrev = t0
        while (true) {
            val nowN = System.nanoTime(); tetiDt = ((nowN - tPrev) / 1e9f).coerceIn(0.001f, 0.05f); tPrev = nowN
            val t = (nowN - t0) / 1e9f
            val r = rh.value
            val e = (r.bass * 0.7f + r.mid * 0.3f).coerceIn(0f, 1f)
            when (style) {
                1 -> { // cabeceo
                    val ph = sin(t * 9f); sm(st.lean, ph * (0.5f + e * 0.6f)); sm(st.hop, -abs(ph) * 0.04f * (0.5f + e)); sm(tilt, ph * 7f); sm(sway, 0f)
                }
                2 -> { // vaiven latino
                    val ph = sin(t * 5.4f); sm(st.lean, ph * 0.8f); sm(st.hop, -abs(sin(t * 5.4f)) * 0.035f * (0.6f + e)); sm(sway, ph * 26f * (0.5f + e * 0.5f)); sm(tilt, ph * 5f)
                    sm(st.look, ph)
                }
                3 -> { // suave
                    val ph = sin(t * 1.8f); sm(st.lean, ph * 0.45f); sm(st.pop, 1f + 0.03f * sin(t * 1.2f) + e * 0.02f); sm(sway, ph * 10f); sm(tilt, ph * 3f); sm(st.hop, 0f)
                }
                4 -> { // trote de hip hop: asiente y se inclina
                    val ph = sin(t * 6.2f); sm(st.hop, -(ph * 0.5f + 0.5f) * 0.05f * (0.5f + e)); sm(st.lean, sin(t * 3.1f) * 0.5f); sm(tilt, sin(t * 3.1f) * 6f); sm(sway, sin(t * 3.1f) * 14f)
                }
                else -> { // rebote
                    val ph = abs(sin(t * 6.6f)); sm(st.hop, -ph * 0.07f * (0.4f + e)); sm(st.pop, 1f + e * 0.07f); sm(st.lean, sin(t * 3.3f) * 0.25f); sm(sway, 0f); sm(tilt, sin(t * 3.3f) * 3f)
                }
            }
            withFrameNanos { }
        }
    }
    // canto: la boca sigue la energia de la musica
    LaunchedEffect(sing, isPlaying, tetiOn) {
        if (!sing || !isPlaying || !tetiOn) { st.mouthO.animateTo(0f, tween(150)); return@LaunchedEffect }
        while (true) {
            val r = rh.value; val e = (r.mid * 0.6f + r.bass * 0.4f).coerceIn(0f, 1f)
            st.mouthO.snapTo((0.06f + e * 0.55f * (0.6f + 0.4f * Math.random().toFloat())).coerceIn(0f, 0.7f)); delay(60)
        }
    }
    val lyric = parsed?.lines?.getOrNull(activeLine.coerceAtLeast(0))?.text
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Teti grande vive en su propia ventana (Dialog). Le avisamos al grabador para que grabe ESTA ventana
        // y no la de atras, asi la mascota bailando sale en el video.
        val dlgView = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(dlgView) {
            val dw = (dlgView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            RecEngine.altWindow = dw
            onDispose { if (RecEngine.altWindow === dw) RecEngine.altWindow = null }
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.34f).compositeOverSafe(MaterialTheme.colorScheme.background), MaterialTheme.colorScheme.background)))
            .pointerInput(Unit) {
                var acc = 0f
                detectDragGestures(onDragStart = { acc = 0f }, onDragCancel = { }) { ch, drag ->
                    if (abs(drag.y) > abs(drag.x)) {
                        ch.consume(); acc += -drag.y
                        if (abs(acc) >= 28f) { val steps = (acc / 28f).toInt(); acc -= steps * 28f; volStep(steps) }
                    }
                }
            }) {
            val face = minOf(maxWidth * 0.62f, 250.dp)
            val stageOn = outfit != 0 && stage != 0
            if (stageOn) StageBackdrop(stage, tint, artColors)
            if (stageOn && PerfMode.fancy) FeetSpectrum(Modifier.align(Alignment.TopCenter).offset(y = maxHeight * 0.745f).size(maxWidth * 0.8f, maxHeight * 0.07f), isPlaying && tetiOn && !st.sleepy, tint) { Triple(rh.value.bass, rh.value.mid, rh.value.treble) }
            Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                    Column(Modifier.weight(1f)) {
                        Text("Teti", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = tint)
                        Text(if (outfit != 0) MusicGenre.fromId3Tag(genre).let { (if (genre.isBlank()) "Sin género en la etiqueta" else genre) + " · baile " + it.danceName } else if (genre.isBlank()) "Sin género en la etiqueta: bailo con el ritmo" else "$genre · baile ${danceNames[style]}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    RecHook.chip(track, pos)
                    LibraryOrbButton { showLib = true }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Teti activa", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Switch(tetiOn, { tetiOn = it; prefs.edit().putBoolean("big_active", it).apply() })
                }
                OutfitChips(prefs, outfit) { outfit = it }
                if (outfit != 0) StageChips(prefs, stage, tint) { stage = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Colores según la carátula", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Switch(artColors, { artColors = it; prefs.edit().putBoolean("big_art", it).apply() })
                }
            }
            Box(Modifier.align(Alignment.Center).size(face).offset(y = if (stageOn) maxHeight * 0.265f - face * 0.75f else 0.dp).graphicsLayer { translationX = sway.value; translationY = if (stageOn) 0f else lift * density; rotationZ = tilt.value }
                .pointerInput(tetiOn) {
                    detectTapGestures(
                        onTap = { if (tetiOn) { TetiSfx.blip(0); waveUntil = System.currentTimeMillis() + 1200; scope.launch { if (outfit == 0) st.wink() else st.happy() } } },
                        onDoubleTap = { if (tetiOn) { sing = !sing; TetiSfx.blip(if (sing) 2 else 3); if (outfit != 0) { waveUntil = System.currentTimeMillis() + 1200; scope.launch { st.surprise() } } } },
                        onLongPress = { }
                    )
                }
                .pointerInput(tetiOn) {
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val t0 = System.currentTimeMillis()
                        var dx = 0f; var dy = 0f; var acc = 0f; var mode = 0; var held = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            val long = System.currentTimeMillis() - t0 >= 450
                            if (c.changedToUpIgnoreConsumed()) {
                                if (tetiOn) {
                                    if (mode == 2 && abs(dx) > 70f) { if (dx < 0) nextN() else prevN(); hud = if (dx < 0) "Siguiente" else "Anterior"; hudVer++ }
                                    else if (mode == 3) {
                                        val secs = (dx / w * 120f).toLong()
                                        if (secs != 0L && durN > 0) { seekN((posN + secs * 1000L).coerceIn(0L, durN)); hud = (if (secs > 0) "Adelanto " else "Atraso ") + abs(secs) + " s"; hudVer++ }
                                    } else if (mode == 0 && long && abs(dx) < 24f && abs(dy) < 24f) { ring = true; scope.launch { st.surprise() } }
                                }
                                break
                            }
                            val pc = c.positionChange(); dx += pc.x; dy += pc.y
                            if (!held && long && mode == 0 && abs(dx) < 24f && abs(dy) < 24f) held = true
                            if (mode == 0) {
                                if (held && abs(dx) > 24f && abs(dx) > abs(dy)) mode = 3
                                else if (!held && hypot(dx, dy) > 28f) mode = if (abs(dy) > abs(dx)) 1 else 2
                            }
                            if (!tetiOn) continue
                            if (mode == 1) { c.consume(); acc += -pc.y; if (abs(acc) >= 28f) { val steps = (acc / 28f).toInt(); acc -= steps * 28f; volStep(steps) } }
                            else if (mode == 2) c.consume()
                            else if (mode == 3) { c.consume(); val secs = (dx / w * 120f).toLong(); hud = (if (secs >= 0) "Adelantar " else "Atrasar ") + abs(secs) + " s"; hudVer++ }
                        }
                    }
                }) {
                if (outfit == 0) MascotFace(st, tint, face) else {
                    val ov = when { ring -> 3; System.currentTimeMillis() < waveUntil -> 1; else -> -1 }
                    TetiSprite(st, outfit, ov, face, st.sleepy || !tetiOn, isPlaying && tetiOn && !st.sleepy, remember(genre) { MusicGenre.fromId3Tag(genre) }, vol) { (rh.value.bass * 0.7f + rh.value.mid * 0.3f) }
                }
            }
            if (chip.isNotEmpty()) Text(chip, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 140.dp, start = 16.dp, end = 16.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xE6141A29)).padding(horizontal = 14.dp, vertical = 7.dp), color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (hud.isNotEmpty()) Text(hud, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 96.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 6.dp), color = Color.White, fontWeight = FontWeight.Bold)
            if (sing) {
                val bw = ((maxWidth - face) / 2f - 8.dp).coerceAtLeast(84.dp)
                Box(Modifier.align(Alignment.Center).offset(x = face / 2f + bw / 2f + 4.dp, y = face * 0.1f).width(bw).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.22f)).padding(8.dp)) {
                    Text(lyric ?: if (parsed == null) "(esta canción no tiene letra)" else "♪", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 72.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (sing) "Toca dos veces para que deje de cantar" else "Toca: guiño · dos veces: canta · desliza a los lados: cambia de canción · arriba/abajo: volumen · mantén y desliza: adelantar o atrasar · mantén quieto: mis herramientas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                MiniPlayer(track?.title ?: "Sin canción", isPlaying, pos, dur, onPlay, onNext, onPrev) { }
            }
            if (showLib) BigLibraryMenu(prefs, track?.uri?.toString()) { showLib = false }
            if (ring) {
                val acts = actions.map { a -> TetiAction(a.icon, a.label, a.help) { ring = false; onClose(); a.run() } }
                TetiRing(acts, tint, face, st) { ring = false }
            }
        }
    }
}

private var tetiDt = 0.016f
/** Suaviza hacia el objetivo (filtro exponencial por cuadro): quita los saltos de los movimientos. */
private suspend fun sm(a: Animatable<Float, AnimationVector1D>, target: Float, k: Float = 16f) {
    a.snapTo(a.value + (target - a.value) * (1f - kotlin.math.exp(-k * tetiDt)))
}

private fun Color.compositeOverSafe(bg: Color): Color = this.compositeOver(bg)

// ------------------------------------------------------------ bienvenida: aviso legal, inicio, tour y ayudas
class TourPage2(val icon: ImageVector, val title: String, val text: String, val tab: Int)
val tourPages2 = listOf(
    TourPage2(Icons.Rounded.Face, "¡Hola! Soy Teti", "Te enseño Teti Sound en un minuto. Después, cada vez que entres a una pantalla por primera vez te explico lo que hay ahí.", 0),
    TourPage2(Icons.Rounded.LibraryMusic, "Tu música", "En Ajustes > Música eliges una carpeta o tocas \"Escanear toda la música del teléfono\" (te aviso antes). En Biblioteca cambias estilo, orden y agrupación. Y con el icono de radio (o el de la barra de abajo) entras a Música en línea: Audius y radio gratis.", 3),
    TourPage2(Icons.Rounded.PlayCircle, "Reproductor y controles", "Toca la carátula dos veces para la letra y mantenla pulsada para cambiar su estilo. Mantén pulsado siguiente o anterior para adelantar, y desliza sobre los botones para el volumen.", 0),
    TourPage2(Icons.Rounded.OpenInFull, "Teti grande y skins", "En mi pantalla grande bailo con tu música y tiene su menú de Biblioteca. Puedes cambiar mi tamaño en Ajustes: me adapto para que la lupa y el menú nunca se tapen. Deslízame a los lados y cambio el skin. Mantenme pulsada para mi menú de ayuda.", 0),
    TourPage2(Icons.Rounded.Radio, "Teti Play y radio", "En Música en línea tienes Audius, radio y Teti Play: busca, toca una canción y suena. En cada resultado de Teti Play los tres puntitos dejan guardarla en tu biblioteca, agregarla a una lista, compartir o copiar el enlace y abrirla en el navegador. En Biblioteca la pestaña Teti Play junta lo guardado; selecciona varias para agrupar, y \"Para ti\" sugiere según tus artistas." + DlHook.tour, 0),
    TourPage2(Icons.Rounded.GraphicEq, "Efectos y ecualizador", "Ecualizador, 3D, graves y más. La primera vez están apagados y te guío para probarlos de uno en uno con \"Pruébalo\".", 2),
    TourPage2(Icons.Rounded.CheckCircle, "¡Listo!", "Letras, carátulas, temporizador y ajustes los ves en sus menús: te explico al entrar. Si me necesitas, mantenme pulsada.", 0),
)

@Composable
fun TetiOverlays(prefs: SharedPreferences, goTab: (Int) -> Unit) {
    LaunchedEffect(Unit) { TetiInfoUi.on = sB(prefs, "teti_info", true) }
    var legal by remember { mutableStateOf(!sB(prefs, "legal_ok", false) || !sB(prefs, "legal_v2931", false)) }
    var legalRev by remember { mutableStateOf(false) }
    val splashOn = remember { sB(prefs, "splash_on", true) }
    var splash by remember { mutableStateOf(splashOn && !TetiOverlay.splashShown) }
    var tourOpen by remember { mutableStateOf(false) }
    var comicOpen by remember { mutableStateOf(false) }
    val req = TetiOverlay.tourRequest
    val creq = TetiOverlay.comicReq
    LaunchedEffect(creq) { if (creq > 0) comicOpen = true }
    LaunchedEffect(TetiOverlay.legalReq) { if (TetiOverlay.legalReq > 0) legalRev = true }
    LaunchedEffect(legal, splash) {
        if (!legal) TetiOverlay.splashShown = true
        if (!legal && !splash && !sB(prefs, "comic_seen", false)) comicOpen = true
        else if (!legal && !splash && sB(prefs, "wizard_on", true) && !sB(prefs, "wizard_done", false)) tourOpen = true
    }
    LaunchedEffect(req) { if (req > 0) tourOpen = true }
    SideEffect { TetiOverlay.busy = legal || (splash && !legal) || tourOpen || comicOpen }
    if (legalRev) TetiLegal(false) { legalRev = false }
    if (legal) { TetiLegal(true) { legal = false; prefs.edit().putBoolean("legal_ok", true).putBoolean("legal_v2931", true).apply() }; return }
    if (splash) TetiSplash { splash = false }
    else if (comicOpen) androidx.compose.ui.window.Dialog(onDismissRequest = { }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false)) { TetiComic { comicOpen = false; prefs.edit().putBoolean("comic_seen", true).apply(); if (sB(prefs, "wizard_on", true) && !sB(prefs, "wizard_done", false)) tourOpen = true } }
    else if (tourOpen) TetiTour(prefs, goTab) { tourOpen = false; prefs.edit().putBoolean("wizard_done", true).apply() }
}

@Composable
fun TetiTour(prefs: SharedPreferences, goTab: (Int) -> Unit, onClose: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var dir by remember { mutableIntStateOf(1) }
    val st = remember { MascotState() }
    val p = tourPages2[page]
    val acc = skinAccent()
    val say = rememberTalk(st, p.text)
    val inf = rememberInfiniteTransition(label = "tour")
    val pulse by inf.animateFloat(1f, 1.12f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spin")
    LaunchedEffect(page) { goTab(p.tab); TetiSfx.blip(if (page == tourPages2.size - 1) 2 else 0); if (page == 0 || page == tourPages2.size - 1) st.happy() else st.wink() }
    LaunchedEffect(Unit) { while (true) { delay(3200L + (Math.random() * 2500).toLong()); st.blinkBoth() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { }, contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().padding(14.dp).navigationBarsPadding().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MascotFace(st, acc, 84.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    AnimatedContent(page, transitionSpec = { (slideInHorizontally { it * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it * dir } + fadeOut()) }, label = "tourTitle") { pg ->
                        Text(tourPages2[pg].title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = acc)
                    }
                    Text("${page + 1} de ${tourPages2.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(48.dp).graphicsLayer { rotationZ = spin }.background(Brush.sweepGradient(listOf(acc.copy(alpha = 0.05f), acc.copy(alpha = 0.55f), acc.copy(alpha = 0.05f))), CircleShape))
                    Box(Modifier.size(38.dp).scale(pulse).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) { Icon(p.icon, null, tint = acc) }
                }
                TextButton(onClick = onClose) { Text("Saltar") }
            }
            Text(say, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in tourPages2.indices) Box(Modifier.size(if (i == page) 9.dp else 5.dp).clip(CircleShape).background(if (i == page) acc else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)))
                }
                if (page > 0) TextButton(onClick = { dir = -1; page-- }) { Text("Atrás") }
                Button(onClick = { dir = 1; if (page < tourPages2.size - 1) page++ else onClose() }) { Text(if (page < tourPages2.size - 1) "Siguiente" else "Empezar") }
            }
        }
    }
}

val tabHints = listOf(
    "Reproductor" to "Aquí suena tu música (de tu teléfono o de Música en línea). Toca la carátula dos veces para ver la letra, mantenla pulsada para cambiar su estilo y desliza arriba para pantalla completa. Arriba tienes el icono de audífonos para elegir la salida de audio, la lupa para buscar y los tres puntos con el editor de letras y de carátulas.",
    "Letras" to "Aquí ves la letra de la canción. Si no tiene, toca el lápiz para pegarla o escribirla y marcar cuándo empieza cada línea. Se guarda como .lrc junto a la canción.",
    "Efectos" to "Aquí cambias cómo suena: ecualizador, 3D, graves y más. Enciende un efecto a la vez y súbele poco a poco. Los perfiles por salida guardan un sonido para parlante, audífonos y Bluetooth.",
    "Biblioteca" to "Aquí están tus canciones. Cámbialas de vista, mira carpetas, favoritas y listas. Si no ves nada, elige la carpeta de tu música desde aquí, escanea todo el teléfono, o toca el icono de radio para Música en línea (Audius y radio).",
    "Ajustes" to "Aquí cambias el aspecto de la app y a mí: skins, barra de avance, botones, volumen y mis movimientos. También están Música en línea, el respaldo de tus ajustes, el tour y los avisos legales.",
)

@Composable
fun TetiTabHint(tab: Int, prefs: SharedPreferences) {
    if (TetiOverlay.busy || tab !in tabHints.indices) return
    var closed by remember(tab, TetiOverlay.hintReset) { mutableStateOf(sB(prefs, "hint_$tab", false)) }
    if (closed) return
    val st = remember { MascotState() }
    val acc = skinAccent()
    val say = rememberTalk(st, tabHints[tab].second)
    LaunchedEffect(tab) { st.snapAll(); delay(250); TetiSfx.blip(2); st.wink() }
    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp), verticalAlignment = Alignment.Top) {
            MascotFace(st, acc, 56.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tabHints[tab].first, fontWeight = FontWeight.Bold, color = acc)
                Text(say, style = MaterialTheme.typography.bodySmall, modifier = Modifier.heightIn(min = 60.dp))
                TextButton(onClick = { closed = true; prefs.edit().putBoolean("hint_$tab", true).apply() }) { Text("Entendido") }
            }
        }
    }
}

// ------------------------------------------------------------ guia de efectos (primera vez: todo apagado)
class FxStep(val title: String, val text: String, val get: (DspState) -> Boolean, val set: (DspState, Boolean) -> Unit)
val fxSteps = listOf(
    FxStep("Efectos (interruptor general)", "Si está apagado, la música suena sin procesar. Al encenderlo se activan los efectos que tengas prendidos abajo.", { it.enabled }, { d, v -> d.enabled = v }),
    FxStep("Ecualizador", "Sube o baja graves, medios y agudos. Se ajusta en la pestaña Efectos.", { it.eqOn }, { d, v -> d.eqOn = v }),
    FxStep("Preamp", "Sube o baja el nivel antes de los efectos. Si sube mucho puede saturar, así que ve con calma.", { it.preampOn }, { d, v -> d.preampOn = v }),
    FxStep("Sonido 3D", "Abre el ancho estéreo y da sensación de espacio. Se nota más con audífonos.", { it.d3On }, { d, v -> d.d3On = v }),
    FxStep("Cristalizador", "Realza los agudos y el detalle. Demasiado puede cansar el oído.", { it.crystalOn }, { d, v -> d.crystalOn = v }),
    FxStep("Realce de graves", "Refuerza los graves. Sube el volumen real, cuidado con los audífonos.", { it.bassOn }, { d, v -> d.bassOn = v }),
    FxStep("Graves profundos", "Añade graves muy bajos. Pruébalo bajito primero.", { it.deepOn }, { d, v -> d.deepOn = v }),
    FxStep("Armónicos", "Agrega brillo y cuerpo al sonido con armónicos extra.", { it.harmOn }, { d, v -> d.harmOn = v }),
    FxStep("Modo noche", "Baja los golpes fuertes para escuchar de noche sin molestar.", { it.night }, { d, v -> d.night = v }),
)

@Composable
fun TetiFxGuide(dsp: DspState, prefs: SharedPreferences, goTab: (Int) -> Unit, onClose: () -> Unit) {
    var step by remember { mutableIntStateOf(-1) }
    val st = remember { MascotState() }
    val acc = skinAccent()
    val intro = "Tus efectos empiezan apagados. Te explico cada uno y tú decides cuáles encender. El limitador se queda prendido para cuidar tus oídos."
    val text = if (step < 0) intro else if (step >= fxSteps.size) "Listo. Cuando quieras cambiar algo, está todo en la pestaña Efectos. Mantenme pulsada si necesitas ayuda." else fxSteps[step].text
    val say = rememberTalk(st, text)
    LaunchedEffect(Unit) { goTab(2); st.snapAll(); TetiSfx.blip(2) }
    fun finish() { prefs.edit().putBoolean("fx_guided_done", true).apply(); onClose() }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { }, contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().padding(12.dp).navigationBarsPadding().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                MascotFace(st, acc, 64.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (step < 0) "Guía de efectos" else if (step >= fxSteps.size) "Terminamos" else "${step + 1} de ${fxSteps.size}: ${fxSteps[step].title}", fontWeight = FontWeight.Bold, color = acc)
                    Text(say, style = MaterialTheme.typography.bodySmall, modifier = Modifier.heightIn(min = 64.dp))
                }
                TextButton(onClick = { finish() }) { Text("Saltar") }
            }
            if (step in fxSteps.indices) {
                val s = fxSteps[step]
                var trial by remember(step) { mutableIntStateOf(0) }
                var keep by remember(step) { mutableStateOf(false) }
                LaunchedEffect(trial) {
                    if (trial > 0) {
                        val wasMaster = dsp.enabled; val was = s.get(dsp)
                        dsp.enabled = true; s.set(dsp, true)
                        var left = 5
                        while (left > 0 && !keep) { delay(1000); left-- }
                        if (!keep) { s.set(dsp, was); dsp.enabled = wasMaster; trial = 0 }
                    }
                }
                if (step > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (trial == 0) OutlinedButton(onClick = { keep = false; trial++; TetiSfx.blip(2) }) { Text("Pruébalo 5 s") }
                    else { Text("Probando...", Modifier.weight(1f), color = acc); Button(onClick = { keep = true; trial = 0 }) { Text("Dejar encendido") }; TextButton(onClick = { keep = false; trial = 0; s.set(dsp, false) }) { Text("Apagar") } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (s.get(dsp)) "Encendido" else "Apagado", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Switch(s.get(dsp), { s.set(dsp, it); TetiSfx.blip(if (it) 2 else 3); MascotUi.fire(ME.EQ) })
                }
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                if (step > 0) TextButton(onClick = { step-- }) { Text("Atrás") }
                Button(onClick = { if (step >= fxSteps.size) finish() else step++ }) { Text(if (step < 0) "Empezar" else if (step >= fxSteps.size) "Cerrar" else "Siguiente") }
            }
        }
    }
}
