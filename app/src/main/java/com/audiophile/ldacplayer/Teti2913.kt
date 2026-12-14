package com.audiophile.ldacplayer

import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Atuendos de Teti grande. 0 = carita dibujada (lo de antes). Pref nueva: big_outfit. */
object TetiOutfits {
    val names = listOf("Carita", "Top Verde", "Vestido Blanco", "Blusa Corazones")
    // pose: 0 idle, 1 wave, 2 dance, 3 help
    fun res(outfit: Int, pose: Int): Int = when (outfit) {
        1 -> when (pose) { 1 -> R.drawable.teti_urbano_wave; 2 -> R.drawable.teti_urbano_dance; 3 -> R.drawable.teti_urbano_help; else -> R.drawable.teti_urbano_idle }
        2 -> when (pose) { 1 -> R.drawable.teti_elegante_wave; 2 -> R.drawable.teti_elegante_dance; 3 -> R.drawable.teti_elegante_help; else -> R.drawable.teti_elegante_idle }
        else -> when (pose) { 1 -> R.drawable.teti_casual_wave; 2 -> R.drawable.teti_casual_dance; 3 -> R.drawable.teti_casual_help; else -> R.drawable.teti_casual_idle }
    }
}

@Composable
fun TetiSprite(st: MascotState, outfit: Int, override: Int, face: Dp, sleeping: Boolean, playing: Boolean, genre: MusicGenre, volume: Float, bass: () -> Float) {
    val h = face * 1.5f
    val w = h * (640f / 820f)
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, sleeping, volume) {
        while (true) { withFrameNanos { phase += when { sleeping -> 0.03f; !playing -> 0.025f; else -> 0.06f + volume * 0.045f } } }
    }
    val dn = TetiDanceEngine.calculate(genre, phase, bass().coerceIn(0f, 1f), volume.coerceIn(0f, 1f).coerceAtLeast(0.35f), playing, sleeping)
    val pose = if (override >= 0) override else if (dn.preferDancePose) 2 else 0
    Box(Modifier.requiredSize(w, h), contentAlignment = Alignment.BottomCenter) {
        androidx.compose.animation.Crossfade(pose, animationSpec = androidx.compose.animation.core.tween(90), label = "pose") { p ->
            Image(painterResource(TetiOutfits.res(outfit, p)), "Teti", Modifier.fillMaxSize().alpha(if (sleeping) 0.72f else 1f).graphicsLayer {
                translationX = dn.translationX * density
                translationY = dn.translationY * density + st.hop.value * h.toPx()
                rotationZ = dn.rotationZ + st.lean.value * 3f
                rotationY = dn.rotationY
                scaleX = dn.scaleX * st.pop.value; scaleY = dn.scaleY * st.pop.value
                cameraDistance = 12f * density
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }, contentScale = ContentScale.Fit)
        }
    }
}

@Composable
fun OutfitChips(prefs: SharedPreferences, sel: Int, onSel: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TetiOutfits.names.forEachIndexed { i, n ->
            FilterChip(selected = sel == i, onClick = { onSel(i); prefs.edit().putInt("big_outfit", i).apply() }, label = { Text(n) })
        }
    }
}


private class ComicSlide(val img: Int, val sfx: Int, val title: String, val sub: String, val tag: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TetiComic(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val slides = remember {
        listOf(
            ComicSlide(
                img = R.drawable.comic_panel_1,
                sfx = R.raw.sfx_panel_1,
                title = "Obsesión por el sonido perfecto",
                sub = "Teti mezclaba sin descanso buscando la máxima fidelidad.",
                tag = "Motor Big Perfect"
            ),
            ComicSlide(
                img = R.drawable.comic_panel_2,
                sfx = R.raw.sfx_panel_2,
                title = "El cable suelto",
                sub = "Justo antes del drop, una línea de potencia se desconectó.",
                tag = "Paramétrico de 32 bandas + gráfico de 20"
            ),
            ComicSlide(
                img = R.drawable.comic_panel_3,
                sfx = R.raw.sfx_panel_3,
                title = "¡Descarga pura!",
                sub = "Al conectar el plug, una sobrecarga de frecuencias encendió el amplificador.",
                tag = "Sub-graves extremos"
            ),
            ComicSlide(
                img = R.drawable.comic_panel_4,
                sfx = R.raw.sfx_panel_4,
                title = "¡Directo al vórtice!",
                sub = "Una explosión sonora la absorbió hacia el núcleo digital.",
                tag = "Teti Sound 3D Espacial"
            ),
            ComicSlide(
                img = R.drawable.comic_panel_5,
                sfx = R.raw.sfx_panel_5,
                title = "El Santuario del Audio",
                sub = "Despertó dentro de un laboratorio donde cada onda cobra vida.",
                tag = "Escenarios reactivos"
            ),
            ComicSlide(
                img = R.drawable.comic_panel_6,
                sfx = R.raw.sfx_panel_6,
                title = "La Diosa del Sonido",
                sub = "Ahora te guía con miles de perfiles paramétricos para tus audífonos.",
                tag = "Miles de perfiles de audífonos"
            )
        )
    }

    val soundPool = remember {
        SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .build()
    }
    val loadedSounds = remember { mutableStateMapOf<Int, Int>() }

    DisposableEffect(Unit) {
        slides.forEach { slide ->
            loadedSounds[slide.sfx] = soundPool.load(context, slide.sfx, 1)
        }
        onDispose { soundPool.release() }
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })

    LaunchedEffect(pagerState.currentPage) {
        val resId = slides[pagerState.currentPage].sfx
        loadedSounds[resId]?.let { soundId ->
            soundPool.play(soundId, 0.9f, 0.9f, 1, 0, 1f)
        }
    }

    val accentYellow = Color(0xFFF2E033)
    val accentMint = Color(0xFF5BE8B5)
    val isLast = pagerState.currentPage == slides.lastIndex
    val current = slides[pagerState.currentPage]

    // Autoajuste: la imagen ocupa TODO el espacio que sobra entre la barra de arriba y el texto de abajo y se muestra
    // completa (ContentScale.Fit), asi que se adapta a la proporcion de cada pantalla sin porcentajes fijos ni recortes.
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0A0C10)).systemBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(slides.size) { idx ->
                    val active = idx <= pagerState.currentPage
                    val barColor by animateColorAsState(if (active) accentYellow else Color(0x55FFFFFF), tween(250), label = "story_bar")
                    Box(Modifier.weight(1f).height(3.5.dp).clip(CircleShape).background(barColor))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Teti Sound", color = accentYellow, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onDone) { Text("Saltar", color = Color(0xFFE2E8F0), fontWeight = FontWeight.Medium) }
            }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            val item = slides[page]
            Box(
                Modifier.fillMaxSize().padding(horizontal = 14.dp).pointerInput(page) {
                    detectTapGestures { offset ->
                        scope.launch {
                            if (offset.x < size.width * 0.32f && page > 0) pagerState.animateScrollToPage(page - 1)
                            else if (offset.x >= size.width * 0.32f && page < slides.lastIndex) pagerState.animateScrollToPage(page + 1)
                        }
                    }
                },
                contentAlignment = Alignment.Center
            ) {
                Image(painterResource(item.img), item.title, Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)), contentScale = ContentScale.Fit)
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(color = accentMint.copy(alpha = 0.16f), shape = CircleShape, modifier = Modifier.border(1.dp, accentMint.copy(alpha = 0.55f), CircleShape)) {
                Text(current.tag, color = accentMint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(current.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(3.dp))
            Text(current.sub, color = Color(0xFFCBD5E1), fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { if (isLast) onDone() else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                colors = ButtonDefaults.buttonColors(containerColor = accentYellow, contentColor = Color(0xFF0A0C10)),
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 26.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 46.dp)
            ) { Text(if (isLast) "Entrar a Teti Sound" else "Siguiente  ›", fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        }
    }
}

// ---- bailes por género (del paquete de Luis). La energía de graves sale del ritmo ya calculado, sin micrófono ----


data class DanceTransform(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val rotationZ: Float = 0f,
    val rotationY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val preferDancePose: Boolean = false
)

object TetiDanceEngine {

    fun calculate(
        genre: MusicGenre,
        phase: Float,
        bassEnergy: Float,
        volume: Float,
        isPlaying: Boolean,
        isSleeping: Boolean
    ): DanceTransform {
        if (isSleeping) {
            return DanceTransform(
                translationY = sin(phase * 0.45f) * 2.5f,
                scaleY = 1f + sin(phase * 0.45f) * 0.014f,
                preferDancePose = false
            )
        }
        if (!isPlaying || volume <= 0.01f) {
            return DanceTransform(
                translationY = sin(phase * 0.6f) * 1.8f,
                preferDancePose = false
            )
        }

        val intensity = (0.38f + 0.62f * volume) * (0.65f + 0.65f * bassEnergy)
        val swapToDance = sin(phase * 0.75f) > -0.15f

        return when (genre) {
            MusicGenre.POP -> DanceTransform(
                translationX = sin(phase * 1.1f) * 8f * intensity,
                translationY = -abs(sin(phase * 2.2f)) * 15f * intensity,
                rotationZ = sin(phase * 1.1f) * 2.8f * intensity,
                scaleY = 1f + sin(phase * 4.4f) * 0.018f * intensity,
                preferDancePose = swapToDance
            )
            MusicGenre.ROCK_METAL -> DanceTransform(
                translationY = -abs(sin(phase * 3.1f)) * 19f * intensity,
                rotationZ = sin(phase * 3.1f) * 5.2f * intensity,
                scaleX = 1f + abs(sin(phase * 3.1f)) * 0.025f * intensity,
                scaleY = 1f - abs(sin(phase * 3.1f)) * 0.02f * intensity,
                preferDancePose = true
            )
            MusicGenre.ELECTRONICA_EDM -> DanceTransform(
                translationY = -abs(sin(phase * 3.5f)) * 22f * intensity,
                rotationZ = cos(phase * 1.75f) * 3.0f * intensity,
                scaleY = 1f + sin(phase * 7.0f) * 0.024f * intensity,
                preferDancePose = true
            )
            MusicGenre.REGGAETON_URBANO -> DanceTransform(
                translationX = sin(phase * 1.4f) * 13f * intensity,
                translationY = -abs(sin(phase * 2.8f)) * 11f * intensity,
                rotationZ = sin(phase * 1.4f) * 4.2f * intensity,
                rotationY = cos(phase * 1.4f) * 6f * intensity,
                preferDancePose = swapToDance
            )
            MusicGenre.SALSA_LATIN -> DanceTransform(
                translationX = sin(phase * 2.4f) * 15f * intensity,
                translationY = -abs(sin(phase * 4.8f)) * 10f * intensity,
                rotationZ = sin(phase * 2.4f) * 3.8f * intensity,
                rotationY = sin(phase * 1.2f) * 10f * intensity,
                preferDancePose = true
            )
            MusicGenre.LOFI_CHILL -> DanceTransform(
                translationX = sin(phase * 0.7f) * 5f * intensity,
                translationY = sin(phase * 1.4f) * 4f * intensity,
                rotationZ = sin(phase * 0.7f) * 1.6f * intensity,
                preferDancePose = false
            )
            MusicGenre.BALADA_ACUSTICA -> DanceTransform(
                translationX = sin(phase * 0.85f) * 6f * intensity,
                translationY = -abs(sin(phase * 0.85f)) * 5f * intensity,
                rotationZ = sin(phase * 0.85f) * 2.0f * intensity,
                preferDancePose = sin(phase * 0.4f) > 0.3f
            )
            MusicGenre.JAZZ_SOUL -> {
                val swing = sin(phase * 1.5f) + 0.3f * sin(phase * 3.0f)
                DanceTransform(
                    translationX = swing * 7.5f * intensity,
                    translationY = -abs(cos(phase * 1.5f)) * 8.5f * intensity,
                    rotationZ = swing * 2.5f * intensity,
                    rotationY = sin(phase * 0.75f) * 5f * intensity,
                    preferDancePose = swapToDance
                )
            }
        }
    }
}

enum class MusicGenre(val label: String, val danceName: String) {
    POP("Pop", "Rebote"),
    ROCK_METAL("Rock, Metal", "Cabeceo"),
    ELECTRONICA_EDM("Electrónica", "Drop"),
    REGGAETON_URBANO("Urbano", "Groove"),
    SALSA_LATIN("Latin, Salsa", "Paso"),
    LOFI_CHILL("Lo-Fi, Chill", "Suave"),
    BALADA_ACUSTICA("Balada", "Melódico"),
    JAZZ_SOUL("Jazz, Soul", "Swing");

    companion object {
        fun fromId3Tag(rawGenre: String?): MusicGenre {
            val g = rawGenre?.lowercase().orEmpty()
            return when {
                "rock" in g || "metal" in g || "punk" in g || "alt" in g -> ROCK_METAL
                "edm" in g || "electro" in g || "house" in g || "techno" in g || "dance" in g -> ELECTRONICA_EDM
                "reggaeton" in g || "urban" in g || "trap" in g || "hip" in g || "rap" in g -> REGGAETON_URBANO
                "salsa" in g || "latin" in g || "bachata" in g || "merengue" in g || "cumbia" in g -> SALSA_LATIN
                "lofi" in g || "lo-fi" in g || "chill" in g || "ambient" in g -> LOFI_CHILL
                "balada" in g || "acoustic" in g || "folk" in g || "indie" in g -> BALADA_ACUSTICA
                "jazz" in g || "soul" in g || "r&b" in g || "blues" in g -> JAZZ_SOUL
                else -> POP
            }
        }
    }
}

// ---------------- Escenarios, espectro y mini-logo (paquetes de Luis) ----------------
object TetiStages {
    val names = listOf("Sin fondo", "Laboratorio", "Templo Cósmico", "Núcleo Ecualizador", "Estudio Neón", "Portal Teti 3D")
    fun res(i: Int): Int = when (i) {
        1 -> R.drawable.bg_teti_lab; 2 -> R.drawable.bg_teti_templo; 3 -> R.drawable.bg_teti_ecualizador
        4 -> R.drawable.bg_teti_estudio; else -> R.drawable.bg_teti_vortice
    }
}

@Composable
fun StageChips(prefs: SharedPreferences, sel: Int, tint: Color, onSel: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TetiStages.names.forEachIndexed { i, n ->
            FilterChip(selected = sel == i, onClick = { onSel(i); prefs.edit().putInt("big_stage", i).apply() }, label = { Text(n) })
        }
    }
}

@Composable
fun StageBackdrop(stage: Int, tint: Color, byArt: Boolean) {
    Image(painterResource(TetiStages.res(stage)), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
        Color(0xA60D111C), tint.copy(alpha = if (byArt) 0.18f else 0.06f), tint.copy(alpha = if (byArt) 0.14f else 0.05f), Color(0xB80A0D16)))))
}

/** 18 barras alrededor de los pies. Usa la energía de graves, medios y agudos que la app ya calcula (sin micrófono). */
@Composable
fun FeetSpectrum(modifier: Modifier, playing: Boolean, tint: Color, e: () -> Triple<Float, Float, Float>) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) { while (true) { withFrameNanos { phase += if (playing) 0.07f else 0.02f } } }
    androidx.compose.foundation.Canvas(modifier) {
        val (b, m, t) = e()
        val cx = size.width / 2f; val cy = size.height / 2f
        val rx = size.width * 0.46f; val ry = size.height * 0.34f
        val bars = 18
        for (i in 0 until bars) {
            val a = (2.0 * Math.PI * i / bars).toFloat()
            val band = when { i % 3 == 0 -> b; i % 3 == 1 -> m; else -> t }
            val w = if (playing) abs(sin(phase * 2.2f + i * 0.55f)) * (0.3f + 0.7f * band.coerceIn(0f, 1f)) else 0.08f
            val bh = (4f + w * 34f) * density
            val x = cx + cos(a) * rx; val y = cy + sin(a) * ry
            drawRoundRect(color = tint.copy(alpha = 0.85f), topLeft = androidx.compose.ui.geometry.Offset(x - 2.5f * density, y - bh), size = androidx.compose.ui.geometry.Size(5f * density, bh), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * density, 3f * density))
        }
    }
}

private enum class MiniFace(val res: Int) { NORMAL(R.drawable.teti_mini_face_normal), BLINK(R.drawable.teti_mini_face_blink), WINK(R.drawable.teti_mini_face_wink), TONGUE(R.drawable.teti_mini_face_tongue), SLEEP(R.drawable.teti_mini_face_sleep) }

@Composable
fun TetiMiniLogo(accent: Color, playing: Boolean, dspOn: Boolean, sleeping: Boolean, volume: Float, seekDir: Int, fav: Boolean, size: Dp,
                 onLongPress: () -> Unit, onSwipeDown: () -> Unit, onSwipeSide: (Int) -> Unit,
                 bass: Float = 0.4f, treble: Float = 0.3f, shuffle: Boolean = false, repeat: Int = 0, pro: Boolean = true) {
    var temp by remember { mutableStateOf<MiniFace?>(null) }
    var blinking by remember { mutableStateOf(false) }
    var badge by remember { mutableStateOf<String?>(null) }
    var prevVol by remember { mutableFloatStateOf(volume) }
    var favPop by remember { mutableStateOf(false) }
    val ringColor by androidx.compose.animation.animateColorAsState(if (fav && favPop) Color(0xFFFF4D8D) else accent, androidx.compose.animation.core.tween(300), label = "ring")
    LaunchedEffect(sleeping) { while (!sleeping) { kotlinx.coroutines.delay(4200); if (temp == null) { blinking = true; kotlinx.coroutines.delay(140); blinking = false } } }
    LaunchedEffect(volume) {
        val d = volume - prevVol
        if (abs(d) >= 0.14f || volume >= 0.98f || (volume <= 0.01f && prevVol > 0.1f)) {
            temp = MiniFace.TONGUE; if (volume >= 0.98f) badge = "♪"
            kotlinx.coroutines.delay(950); if (temp == MiniFace.TONGUE) { temp = null; badge = null }
        }
        prevVol = volume
    }
    LaunchedEffect(fav) { if (fav) { favPop = true; badge = "♥"; kotlinx.coroutines.delay(850); favPop = false; badge = null } }
    LaunchedEffect(temp) { if (temp != null) { kotlinx.coroutines.delay(1100); temp = null; badge = null } }
    val shock = remember { androidx.compose.animation.core.Animatable(0f) }
    val spinBoost = remember { androidx.compose.animation.core.Animatable(0f) }
    val nodY = remember { androidx.compose.animation.core.Animatable(0f) }
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, sleeping, pro) { while (pro && playing && !sleeping) { androidx.compose.runtime.withFrameNanos { phase += 0.09f } } }
    var prevDsp by remember { mutableStateOf(dspOn) }
    LaunchedEffect(dspOn) { if (pro && dspOn && !prevDsp) { shock.snapTo(0f); shock.animateTo(1f, androidx.compose.animation.core.tween(520)) }; prevDsp = dspOn }
    var prevShuf by remember { mutableStateOf(shuffle) }
    LaunchedEffect(shuffle) { if (pro && shuffle && !prevShuf) { spinBoost.snapTo(0f); spinBoost.animateTo(360f, androidx.compose.animation.core.tween(520)) }; prevShuf = shuffle }
    var prevRep by remember { mutableIntStateOf(repeat) }
    LaunchedEffect(repeat) { if (pro && repeat != 0 && repeat != prevRep) { repeat(2) { nodY.animateTo(4f, androidx.compose.animation.core.tween(110)); nodY.animateTo(0f, androidx.compose.animation.core.tween(110)) } }; prevRep = repeat }
    var taps by remember { mutableIntStateOf(0) }
    val curTheme by androidx.compose.runtime.rememberUpdatedState(onSwipeSide)
    val curLong by androidx.compose.runtime.rememberUpdatedState(onLongPress)
    val curDown by androidx.compose.runtime.rememberUpdatedState(onSwipeDown)
    LaunchedEffect(taps) { if (taps > 0) { kotlinx.coroutines.delay(380); val n = taps; taps = 0; if (n == 2) temp = MiniFace.WINK else if (n >= 3) { temp = MiniFace.WINK; curTheme(1); shock.snapTo(0f); shock.animateTo(1f, androidx.compose.animation.core.tween(450)) } } }
    val face = temp ?: if (sleeping) MiniFace.SLEEP else if (blinking) MiniFace.BLINK else MiniFace.NORMAL
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
    val ang by inf.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(if (dspOn) 6500 else 12000, easing = androidx.compose.animation.core.LinearEasing)), label = "a")
    val shake by inf.animateFloat(-2.5f, 2.5f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(90, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "s")
    val tilt by androidx.compose.animation.core.animateFloatAsState(when (seekDir) { -1 -> -12f; 1 -> 12f; else -> 0f }, androidx.compose.animation.core.spring(dampingRatio = 0.5f), label = "t")
    val pop by androidx.compose.animation.core.animateFloatAsState(if (favPop || temp == MiniFace.WINK) 1.12f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f), label = "p")
    var accV by remember { mutableFloatStateOf(0f) }
    Box(Modifier.size(size)
        .pointerInput(Unit) { detectTapGestures(onTap = { taps += 1 }, onLongPress = { taps = 0; curLong() }) }
        .pointerInput(Unit) { detectDragGestures(onDragStart = { accV = 0f }, onDragEnd = { if (accV > 42f) curDown(); accV = 0f }, onDragCancel = { accV = 0f }) { ch, d -> ch.consume(); accV += d.y } },
        contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size * 1.18f)) {
            val cx = this.size.width / 2f; val cy = this.size.height / 2f; val baseR = this.size.minDimension * 0.42f
            if (shock.value in 0.01f..0.99f) drawCircle(ringColor.copy(alpha = 1f - shock.value), baseR + shock.value * baseR * 0.45f, style = androidx.compose.ui.graphics.drawscope.Stroke(3.5f))
            if (pro && dspOn && playing && !sleeping) for (i in 0 until 16) {
                val a = (i * 22.5f + ang * 0.5f) * (Math.PI / 180f); val e = if (i % 2 == 0) bass else treble
                val len = 3f + abs(kotlin.math.sin(phase * 2.4f + i * 0.7f)) * (6f + e * 10f)
                drawLine(ringColor.copy(alpha = 0.75f), androidx.compose.ui.geometry.Offset(cx + (baseR * kotlin.math.cos(a)).toFloat(), cy + (baseR * kotlin.math.sin(a)).toFloat()), androidx.compose.ui.geometry.Offset(cx + ((baseR + len) * kotlin.math.cos(a)).toFloat(), cy + ((baseR + len) * kotlin.math.sin(a)).toFloat()), 2.4f, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        Image(painterResource(R.drawable.teti_mini_ring), null, Modifier.size(size).graphicsLayer {
            rotationZ = (if (playing && !sleeping) ang else 0f) + spinBoost.value
            scaleX = if (dspOn) 1.04f else 1f; scaleY = if (dspOn) 1.04f else 1f
            alpha = if (dspOn || playing) 0.95f else 0.55f
        }, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ringColor))
        Image(painterResource(face.res), "Teti", Modifier.size(size * 0.84f).graphicsLayer {
            translationY = (if (pro && playing && !sleeping) -abs(kotlin.math.sin(phase * 2f)) * (1.5f + bass * 2.5f) else 0f) + nodY.value
            rotationZ = tilt + (if (pro && playing && !sleeping) kotlin.math.sin(phase) * (2.5f + bass * 3f) else 0f) + if (volume >= 0.98f && playing) shake else 0f; scaleX = pop; scaleY = pop
        })
        val bt = badge ?: if (sleeping) "zZ" else null
        if (bt != null) Text(bt, Modifier.align(Alignment.TopEnd), color = ringColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}


/** Modo de uso: solo cambia animaciones y frecuencia de la interfaz. El audio es igual en los tres. 0 Ahorro, 1 Balanceado, 2 Rendimiento. */
object PerfMode {
    var mode by mutableStateOf(1)
    fun load(p: SharedPreferences) { mode = p.getInt("perf_mode", 1).coerceIn(0, 2) }
    val rhythmMs: Long get() = when (mode) { 0 -> 120L; 2 -> 33L; else -> 50L }
    val fancy: Boolean get() = mode != 0
}
