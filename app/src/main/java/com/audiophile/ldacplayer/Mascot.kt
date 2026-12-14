package com.audiophile.ldacplayer

import android.content.SharedPreferences
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

object MascotUi {
    var on by mutableStateOf(true)
    var anim by mutableStateOf(true)
    var sizeDp by mutableStateOf(40f)
    var miniStyle by mutableStateOf(2)
    var scanDir by mutableStateOf(0)          // -1/1 mientras se mantiene pulsado anterior/siguiente
    var evt by mutableStateOf(MEvent(0, ME.NONE))
    var pausedAt = 0L
    const val YAWN_AFTER_MS = 10 * 60 * 1000L
    fun load(p: SharedPreferences) { miniStyle = if (p.contains("mini_style")) p.getInt("mini_style", 2).coerceIn(0, 2) else if (sB(p, "mini_new", true)) 2 else 0; on = sB(p, "mascot_on", true); anim = sB(p, "mascot_anim", true); sizeDp = sF(p, "mascot_size", 40f).coerceIn(28f, 80f) }
    fun fire(k: ME) { if (anim) evt = MEvent(evt.n + 1, k) }
}
enum class ME { NONE, HAPPY, YAWN, SURPRISE, VOL_UP, VOL_DOWN, SLEEP_SET, EQ }
data class MEvent(val n: Int, val kind: ME)

/** Ajuste por hora del dia: de noche los parpados quedan algo caidos; de tarde-noche una sonrisa leve. */
fun mascotLid(hour: Int): Float = if (hour >= 23 || hour < 5) 0.68f else if (hour < 7) 0.85f else 1f
fun mascotSmile(hour: Int): Float = if (hour in 18..22) 0.35f else 0f

/** Estado de la mascota. Solo anima en eventos cortos (sin bucle de fotogramas continuo). */
class MascotState {
    val look = Animatable(0f)     // -1 izquierda .. 1 derecha
    val lookY = Animatable(0f)    // -1 arriba .. 1 abajo
    val lidL = Animatable(1f)     // 1 abierto, 0 cerrado, >1 muy abiertos
    val lidR = Animatable(1f)
    val smile = Animatable(0f)
    val mouthO = Animatable(0f)   // boca abierta (bostezo, sorpresa)
    val pop = Animatable(1f)      // escala de toda la carita
    val hop = Animatable(0f)      // salto vertical (fraccion del tamano)
    val lean = Animatable(0f)     // inclinacion hacia el lado de adelantar (+) o retroceder (-)
    var sleepy = false
    var baseLid = 1f
    var baseSmile = 0f
    var eqN = 0
    fun open() = if (sleepy) 0.45f else baseLid
    suspend fun snapAll() { look.snapTo(0f); lookY.snapTo(0f); lidL.snapTo(open()); lidR.snapTo(open()); smile.snapTo(baseSmile); mouthO.snapTo(0f); pop.snapTo(1f); hop.snapTo(0f) }
    fun updateHour(h: Int) { baseLid = mascotLid(h); baseSmile = mascotSmile(h) }
    suspend fun rest() = coroutineScope {
        launch { look.animateTo(0f, tween(220)) }; launch { lookY.animateTo(0f, tween(220)) }
        launch { lidL.animateTo(open(), tween(250)) }; launch { lidR.animateTo(open(), tween(250)) }
        launch { smile.animateTo(baseSmile, tween(300)) }; launch { mouthO.animateTo(0f, tween(300)) }
        launch { pop.animateTo(1f, tween(200)) }; launch { hop.animateTo(0f, tween(200)) }; launch { lean.animateTo(0f, tween(200)) }
    }
    suspend fun blinkBoth() {
        lidL.animateTo(0.06f, tween(70)); lidR.animateTo(0.06f, tween(70)); delay(40)
        lidL.animateTo(open(), tween(110)); lidR.animateTo(open(), tween(110))
    }
    /** Parpadeo natural: a veces doble, con velocidades distintas al cerrar y abrir. */
    suspend fun blinkNatural() {
        blinkBoth()
        if (Math.random() < 0.2) { delay(120); blinkBoth() }
    }
    /** Mirada que salta a un punto y vuelve (sacada), para dar vida cuando esta quieta. */
    suspend fun saccade() = coroutineScope {
        val tx = ((Math.random() * 2 - 1) * 0.55).toFloat(); val ty = ((Math.random() * 2 - 1) * 0.3).toFloat()
        launch { lookY.animateTo(ty, tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
        look.animateTo(tx, tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        delay(450L + (Math.random() * 900).toLong())
        launch { lookY.animateTo(0f, tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
        look.animateTo(0f, tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    suspend fun wink() {
        lidR.animateTo(0.06f, tween(90)); smile.animateTo(1f, tween(120)); delay(260)
        lidR.animateTo(open(), tween(130)); smile.animateTo(baseSmile, tween(300))
    }
    suspend fun glance(dir: Float) { look.animateTo(dir, tween(180)); delay(450); look.animateTo(0f, tween(260)) }
    suspend fun setSleepy(s: Boolean) {
        sleepy = s
        lidL.animateTo(open(), tween(350)); lidR.animateTo(open(), tween(350))
    }
    /** Mirada rapida de lado a lado mientras se mantiene pulsado adelantar o retroceder. */
    suspend fun scan(dir: Float) {
        lean.animateTo(dir, tween(140))
        while (true) {
            look.animateTo(dir * 1.6f, tween(90)); delay(70)
            look.animateTo(dir * 0.6f, tween(90)); delay(40)
        }
    }
    suspend fun happy() = coroutineScope {
        launch { lidL.animateTo(0.3f, tween(120)); lidR.animateTo(0.3f, tween(1)) }
        smile.animateTo(1f, tween(120))
        repeat(2) { hop.animateTo(-0.07f, tween(110)); hop.animateTo(0f, tween(110)) }
        delay(500); rest()
    }
    suspend fun yawn() {
        lidL.animateTo(0.08f, tween(500)); lidR.animateTo(0.08f, tween(500))
        mouthO.animateTo(1f, tween(600)); delay(900)
        mouthO.animateTo(0f, tween(450)); lidL.animateTo(open(), tween(350)); lidR.animateTo(open(), tween(350))
    }
    suspend fun surprise() = coroutineScope {
        launch { pop.animateTo(1.14f, tween(90)) }
        launch { lidL.animateTo(1.3f, tween(90)); lidR.animateTo(1.3f, tween(1)) }
        launch { mouthO.animateTo(0.9f, tween(110)) }
        delay(1100); rest()
    }
    suspend fun volume(up: Boolean) {
        lookY.animateTo(if (up) -1f else 1f, tween(160))
        if (up) smile.animateTo(0.8f, tween(160))
        delay(600); rest()
    }
    /** Modo dormir: bosteza, los ojos se cierran un rato y vuelve a su estado. */
    suspend fun sleepSet() {
        yawn()
        lidL.animateTo(0.12f, tween(900)); lidR.animateTo(0.12f, tween(1))
        lookY.animateTo(0.6f, tween(600)); delay(3500); rest()
    }
    /** Ecualizador: cada ajuste hace una pose distinta (rota entre cuatro). */
    suspend fun eq() {
        when (eqN++ % 4) {
            0 -> { lookY.animateTo(-0.8f, tween(150)); smile.animateTo(0.6f, tween(150)); delay(500) }
            1 -> { coroutineScope { launch { lidL.animateTo(0.35f, tween(120)); lidR.animateTo(0.35f, tween(1)) }; launch { hop.animateTo(-0.05f, tween(120)) } }; hop.animateTo(0f, tween(120)); hop.animateTo(-0.05f, tween(120)); hop.animateTo(0f, tween(120)); delay(250) }
            2 -> { look.animateTo(-1f, tween(130)); delay(150); look.animateTo(1f, tween(200)); delay(150) }
            else -> wink()
        }
        rest()
    }
}

/** Mascota de Teti por capas (base, ojos, nariz, boca). La base se tiñe con el color del tema; los rasgos son tinta oscura. */
@Composable
fun MascotAvatar(prefs: SharedPreferences?, trackKey: String, dir: Int, playing: Boolean, tint: Color, size: Dp, state: MascotState = remember { MascotState() }, onSwipe: (Int) -> Unit = {}, onLong: () -> Unit = {}) {
    val anim = MascotUi.anim
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); state.updateHour(h); state.snapAll() }
    LaunchedEffect(trackKey) { if (anim && trackKey.isNotEmpty()) { if (dir != 0) { launch { state.glance(dir.toFloat()) } }; state.wink() } }
    LaunchedEffect(playing, anim) {
        if (anim) {
            if (!playing) { if (MascotUi.pausedAt == 0L) MascotUi.pausedAt = System.currentTimeMillis(); delay(6000); state.setSleepy(true) }
            else {
                val was = MascotUi.pausedAt; MascotUi.pausedAt = 0L
                state.setSleepy(false)
                if (was > 0L && System.currentTimeMillis() - was > MascotUi.YAWN_AFTER_MS) state.yawn()
            }
        }
    }
    LaunchedEffect(anim) { if (anim) while (true) { delay(2800L + (Math.random() * 3200).toLong()); state.updateHour(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)); state.blinkNatural() } }
    LaunchedEffect(anim, playing) { if (anim && playing) while (true) { delay(2200L + (Math.random() * 3800).toLong()); if (MascotUi.scanDir == 0) state.saccade() } }
    // adelantar/retroceder mantenido: mirada rapida
    LaunchedEffect(MascotUi.scanDir, anim) {
        val d = MascotUi.scanDir
        if (anim && d != 0) state.scan(d.toFloat()) else if (anim) state.rest()
    }
    // eventos sueltos
    var lastEq = remember { 0L }
    LaunchedEffect(MascotUi.evt) {
        val e = MascotUi.evt
        if (!anim || e.kind == ME.NONE) return@LaunchedEffect
        when (e.kind) {
            ME.HAPPY -> state.happy()
            ME.YAWN -> state.yawn()
            ME.SURPRISE -> state.surprise()
            ME.VOL_UP -> state.volume(true)
            ME.VOL_DOWN -> state.volume(false)
            ME.SLEEP_SET -> state.sleepSet()
            ME.EQ -> { val t = System.currentTimeMillis(); if (t - lastEq > 1500) { lastEq = t; state.eq() } }
            else -> {}
        }
    }
    // volumen del sistema: sube, baja o sube mucho
    LaunchedEffect(anim) {
        if (!anim) return@LaunchedEffect
        val am = try { ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager } catch (t: Throwable) { null } ?: return@LaunchedEffect
        val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        var last = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        val hist = ArrayDeque<Pair<Long, Int>>()
        while (true) {
            delay(250)
            val v = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC); val now = System.currentTimeMillis()
            hist.addLast(now to v); while (hist.isNotEmpty() && now - hist.first().first > 1500) hist.removeFirst()
            if (v != last) {
                val low = hist.minOf { it.second }
                val big = v > last && ((v - low).toFloat() / mx >= 0.3f || (v.toFloat() / mx >= 0.9f && last.toFloat() / mx < 0.9f))
                MascotUi.fire(if (big) ME.SURPRISE else if (v > last) ME.VOL_UP else ME.VOL_DOWN)
                last = v
            }
        }
    }
    // temporizador de sueño: al fijarlo
    LaunchedEffect(anim) {
        if (!anim) return@LaunchedEffect
        var was = try { SleepTimer.active() } catch (t: Throwable) { false }
        while (true) {
            delay(500)
            val now = try { SleepTimer.active() } catch (t: Throwable) { false }
            if (now && !was) MascotUi.fire(ME.SLEEP_SET)
            was = now
        }
    }
    MascotFace(state, tint, size, Modifier.pointerInput(anim) {
        detectTapGestures(
            onTap = { TetiSfx.blip(0); if (anim) scope.launch { state.wink() } },
            onDoubleTap = { if (anim) scope.launch { state.glance(1f); state.glance(-1f) } },
            onLongPress = { onLong() })
    }.pointerInput(Unit) {
        var acc = 0f
        detectHorizontalDragGestures(
            onDragStart = { acc = 0f },
            onDragEnd = { if (kotlin.math.abs(acc) > 50f) { val d = if (acc < 0) 1 else -1; TetiSfx.blip(2); scope.launch { if (d > 0) state.glance(1f) else state.glance(-1f); state.happy() }; onSwipe(d) } },
            onDragCancel = { acc = 0f },
            onHorizontalDrag = { c, d -> c.consume(); acc += d })
    })
}

/** Dibujo de Teti por capas, sin escuchas de eventos. Lo usan la cabecera, la pantalla de inicio y el asistente. */
@Composable
fun MascotFace(state: MascotState, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    val cf = ColorFilter.tint(tint)
    val ink = ColorFilter.tint(Color(0xFF0D1114))
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.toPx() }
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "mascotIdle")
    val breath by inf.animateFloat(0f, 6.2831855f, androidx.compose.animation.core.infiniteRepeatable(tween(4600, easing = androidx.compose.animation.core.LinearEasing)), label = "breath")
    val alive = MascotUi.anim
    Box(modifier.size(size).graphicsLayer {
        val b = if (alive) kotlin.math.sin(breath) else 0f
        val bs = 1f + 0.012f * b
        scaleX = state.pop.value * bs; scaleY = state.pop.value * (2f - bs)
        translationY = state.hop.value * px + (if (alive) 0.004f * px * kotlin.math.sin(breath + 1.2f) else 0f)
        translationX = state.lean.value * 0.06f * px + state.look.value * 0.006f * px
        rotationZ = state.lean.value * 8f + (if (alive) 0.9f * kotlin.math.sin(breath * 0.5f) else 0f) + state.look.value * 1.6f
    }) {
        @Composable fun layer(id: Int, f: ColorFilter, dx: Float, dy: Float, sx: Float, sy: Float, ox: Float, oy: Float) {
            Image(painterResource(id), null, Modifier.size(size).graphicsLayer {
                translationX = dx * px; translationY = dy * px; scaleX = sx; scaleY = sy; transformOrigin = TransformOrigin(ox, oy)
            }, colorFilter = f)
        }
        val lk = state.look.value; val ly = state.lookY.value * 0.008f
        val sm = state.smile.value; val mo = state.mouthO.value
        layer(R.drawable.mascot_base, cf, 0f, 0f, 1f, 1f, 0.5f, 0.5f)
        layer(R.drawable.mascot_eye_l, ink, lk * 0.018f, ly, 1f, state.lidL.value, 0.42f, 0.46f)
        layer(R.drawable.mascot_eye_r, ink, lk * 0.018f, ly, 1f, state.lidR.value, 0.58f, 0.46f)
        layer(R.drawable.mascot_nose, ink, lk * 0.010f, ly * 0.6f, 1f, 1f, 0.5f, 0.55f)
        layer(R.drawable.mascot_mouth, ink, lk * 0.004f, sm * -0.003f + mo * 0.01f + ly * 0.5f, (1f + sm * 0.12f) * (1f - mo * 0.15f), (1f + sm * 0.08f) + mo * 1.4f, 0.5f, 0.6f)
    }
}
