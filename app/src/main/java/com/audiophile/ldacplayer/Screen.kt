@file:JvmName("MainActivityKt")
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.audiophile.ldacplayer

import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val tabIcons = listOf<Pair<String, ImageVector>>(
    "Reproductor" to Icons.Rounded.PlayCircle, "Letras" to Icons.Rounded.Lyrics, "Efectos" to Icons.Rounded.GraphicEq,
    "Biblioteca" to Icons.Rounded.LibraryMusic, "Ajustes" to Icons.Rounded.Settings
)

@Composable
fun UltraStudioScreen(
    context: Context,
    tracks: List<AudioTrackItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    currentPositionMs: Long,
    durationMs: Long,
    outputStatus: String,
    statusMessage: String,
    lastTreeUri: Uri?,
    colorTheme: ColorThemeStyle,
    coverStyle: AnimatedCoverStyle,
    vizStyle: MusicVisualizerStyle,
    uiStyle: InterfaceLayoutStyle,
    integrateWithCover: Boolean,
    showArtworkAura: Boolean,
    compactCards: Boolean,
    prefs: SharedPreferences,
    onColorThemeChange: (ColorThemeStyle) -> Unit,
    onCoverStyleChange: (AnimatedCoverStyle) -> Unit,
    onVizStyleChange: (MusicVisualizerStyle) -> Unit,
    onUiStyleChange: (InterfaceLayoutStyle) -> Unit,
    onToggleIntegrateWithCover: (Boolean) -> Unit,
    onToggleArtworkAura: (Boolean) -> Unit,
    onToggleCompactCards: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    var skinId by remember { mutableStateOf(sI(prefs, "ui_skin", 0).coerceIn(0, Skins.all.size - 1)) }
    val spec = Skins.all[skinId]
    val track = tracks.getOrNull(currentIndex)
    val art by produceState<Bitmap?>(track?.artwork, track?.uri, TetiOverlay.coverVer) {
        value = track?.artwork
        val u = track?.uri
        val mine = if (u != null) withContext(Dispatchers.IO) { TetiFiles.loadCover(context, u) } else null
        if (mine != null) { value = mine; return@produceState }
        val yc = if (u != null) withContext(Dispatchers.IO) { YtHook.cover(context, u.toString()) } else null
        if (yc != null) { value = yc; return@produceState }
        if (u != null) value = withContext(Dispatchers.IO) { try { ArtLoader.load(u) } catch (e: Throwable) { null } } ?: track.artwork
    }
    LaunchedEffect(Unit) { UiPrefs.load(prefs); Sizes.load(prefs); ExtraStyle.load(prefs); VizReal.load(prefs); ArtAccent.on.value = try { prefs.getBoolean("art_colors", false) } catch (t: Throwable) { false } }
    LaunchedEffect(art) { ArtAccent.color.value = ArtAccent.fromBitmap(art) }
    ThemeL(art, colorTheme, integrateWithCover) {
        SkinTheme(spec) {
            CompositionLocalProvider(LocalPrefs provides prefs) {
                ScreenBody(
                    context, tracks, currentIndex, track, art, isPlaying, shuffleEnabled, repeatMode, currentPositionMs, durationMs, outputStatus, statusMessage,
                    lastTreeUri, colorTheme, coverStyle, vizStyle, integrateWithCover, showArtworkAura, compactCards, prefs, skinId, { skinId = it; SkinPrefs.set(prefs, it) },
                    onColorThemeChange, onCoverStyleChange, onVizStyleChange, onToggleIntegrateWithCover, onToggleArtworkAura, onToggleCompactCards,
                    onPickFolder, { i -> if (Extras.hasAny(prefs)) { try { QueueBridge.playList(tracks.map { it.uri.toString() }, i) } catch (t: Throwable) { onSelectTrack(i) } } else onSelectTrack(i) }, onTogglePlayPause, onToggleShuffle, onCycleRepeat, onPrevious, onNext, onSeekTo
                )
            }
        }
    }
}

@Composable
private fun ScreenBody(
    ctx: Context, tracks: List<AudioTrackItem>, idx: Int, track: AudioTrackItem?, art: Bitmap?, isPlaying: Boolean, shuffle: Boolean, repeat: Int,
    pos: Long, dur: Long, output: String, status: String, treeUri: Uri?, colorTheme: ColorThemeStyle, coverStyle: AnimatedCoverStyle, vizStyle: MusicVisualizerStyle,
    integrate: Boolean, aura: Boolean, compact: Boolean, prefs: SharedPreferences, skinId: Int, setSkin: (Int) -> Unit,
    onColorTheme: (ColorThemeStyle) -> Unit, onCover: (AnimatedCoverStyle) -> Unit, onViz: (MusicVisualizerStyle) -> Unit,
    onIntegrate: (Boolean) -> Unit, onAura: (Boolean) -> Unit, onCompact: (Boolean) -> Unit,
    onPickFolder: () -> Unit, onSelect: (Int) -> Unit, onPlay: () -> Unit, onShuffle: () -> Unit, onRepeat: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onSeek: (Long) -> Unit,
) {
    var tab by remember { mutableStateOf(sI(prefs, "launch_tab", -1).let { lt -> if (lt in 0..4) { prefs.edit().remove("launch_tab").apply(); lt } else sI(prefs, "start_tab", 0).coerceIn(0, 4) }) }
    val nav = remember { NavState(prefs) }
    val keepOn = remember { mutableStateOf(sB(prefs, "keep_awake", false)) }
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect { try { view.keepScreenOn = keepOn.value } catch (t: Throwable) { } }
    val cc = readableOn(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.background)
    var focus by remember { mutableStateOf(false) }
    var lyricBig by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showLyrEd by remember { mutableStateOf(false) }
    var showCovEd by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showAssist by remember { mutableStateOf(false) }
    var showBig by remember { mutableStateOf(false) }
    var showTimer by remember { mutableStateOf(false) }
    var fxGuide by remember { mutableStateOf(false) }
    remember { TetiSfx.load(prefs); 0 }
    val nextSkin = { val n = Skins.all.size; val ns = (skinId + 1) % n; setSkin(ns); android.widget.Toast.makeText(ctx, "Skin: " + Skins.all[ns].label, android.widget.Toast.LENGTH_SHORT).show() }
    val openOnline = rememberOnline()
    val openOutput = rememberOutputPicker(prefs)
    val tetiActions = listOf(
        TetiAction(Icons.Rounded.Radio, "Música en línea", "Abro Audius y la radio: música y emisoras gratis, sin cuentas. Puedes ordenar por más o menos escuchadas y por estrellas.") { openOnline() },
        TetiAction(Icons.Rounded.Search, "Buscar canción", "Escribes parte del título, artista o álbum y te muestro las canciones. Toca una y suena.") { showSearch = true },
        TetiAction(Icons.Rounded.Tune, "Ajustar perfil", "Te llevo a Efectos, donde se guarda el sonido por salida: parlante, audífonos con cable o Bluetooth.") { tab = 2 },
        TetiAction(Icons.Rounded.Lyrics, "Ver letra", "Abro la pestaña de letras con la línea que suena resaltada.") { tab = 1 },
        TetiAction(Icons.Rounded.Bedtime, "Temporizador", "Apago la música sola en unos minutos o al terminar cierto número de canciones.") { showTimer = true },
        TetiAction(Icons.Rounded.Edit, "Editar letra", "Pegas o escribes la letra, la marcas tocando cuando empieza cada línea y la guardo como .lrc junto a la canción.") { if (track != null) showLyrEd = true },
        TetiAction(Icons.Rounded.Image, "Editar carátula", "Eliges una foto, la recortas en cuadrado y la guardo para esta canción o como cover.jpg.") { if (track != null) showCovEd = true },
        TetiAction(Icons.Rounded.Palette, "Cambiar skin", "Paso al siguiente skin de la app. También puedes deslizarme a los lados.") { nextSkin() },
        TetiAction(Icons.Rounded.Lock, "Modo bolsillo", "Bloqueo todos los toques para que no cambies nada sin querer. Para salir, mantén pulsado el candado 2 segundos.") { Pocket.on = true },
        TetiAction(Icons.Rounded.OpenInFull, "Teti grande", "Mi pantalla grande: bailo con tu música y canto la letra si me tocas dos veces.") { showBig = true },
    )
    val hideChrome = focus || (tab == 1 && lyricBig)
    // DSP
    remember { if (!prefs.contains("auto_prof_v289")) prefs.edit().putBoolean("profiles_on", true).putBoolean("auto_prof_v289", true).apply(); 0 }
    val fxFresh = remember { (!prefs.contains("dsp_enabled") && !sB(prefs, "fx_guided_done", false)).also { if (it) prefs.edit().putBoolean("fx_pending", true).apply() } }
    val dsp = remember {
        DspState(
            sB(prefs, "dsp_enabled", !fxFresh), sB(prefs, "limiter_enabled", true),
            sF(prefs, "stereo_width", if (fxFresh) 1f else 1.25f), sF(prefs, "spatial_3d", if (fxFresh) 0f else 0.35f), sF(prefs, "crystalizer", if (fxFresh) 0f else 0.25f), sF(prefs, "bass_boost", if (fxFresh) 0f else 0.25f),
            listOf(sF(prefs, "eq_0", if (fxFresh) 0f else 1f), sF(prefs, "eq_1", 0f), sF(prefs, "eq_2", 0f), sF(prefs, "eq_3", if (fxFresh) 0f else 1f), sF(prefs, "eq_4", if (fxFresh) 0f else 2f)),
            sS(prefs, "dsp_preset", if (fxFresh) "Plano Estudio" else "Aire 3D"),
            sB(prefs, "eq10_on", false), List(10) { sF(prefs, "eq10_$it", 0f) }, sF(prefs, "preamp_db", 0f),
            sB(prefs, "eq_on", !fxFresh), sB(prefs, "preamp_on", !fxFresh), sB(prefs, "fx3d_on", !fxFresh), sF(prefs, "deep_bass", 0f), sB(prefs, "night_mode", false), sB(prefs, "profiles_on", false),
            sB(prefs, "crystal_on", !fxFresh), sB(prefs, "bass_on", !fxFresh), sB(prefs, "harm_on", !fxFresh), sB(prefs, "deep_on", !fxFresh), sF(prefs, "harm_amt", 0.5f),
            sB(prefs, "eq20_on", false), List(20) { sF(prefs, "eq20_$it", 0f) }
        )
    }
    val eqFirst = remember { mutableStateOf(true) }
    LaunchedEffect(dsp.enabled, dsp.limiter, dsp.width, dsp.spatial, dsp.crystal, dsp.bass, dsp.eq.toList(), dsp.preset, dsp.eq10, dsp.e10.toList(), dsp.preamp, dsp.bypass, dsp.eqOn, dsp.preampOn, dsp.d3On, dsp.deep, dsp.night, dsp.profiles, dsp.crystalOn, dsp.bassOn, dsp.harmOn, dsp.deepOn, dsp.harm, dsp.eq20, dsp.e20.toList()) {
        if (eqFirst.value) eqFirst.value = false else MascotUi.fire(ME.EQ)
        val e = dsp.eq.toList().toFloatArray()
        val eff = if (dsp.eqOn) e else FloatArray(5)
        DspBridge.applySettings(dsp.enabled && !dsp.bypass, dsp.limiter, if (dsp.d3On) dsp.width else 1f, if (dsp.d3On) dsp.spatial else 0f, if (dsp.crystalOn) dsp.crystal else 0f, if (dsp.bassOn) dsp.bass else 0f, eff)
        prefs.edit().putBoolean("dsp_enabled", dsp.enabled).putBoolean("limiter_enabled", dsp.limiter).putFloat("stereo_width", dsp.width)
            .putFloat("spatial_3d", dsp.spatial).putFloat("crystalizer", dsp.crystal).putFloat("bass_boost", dsp.bass)
            .putFloat("eq_0", e[0]).putFloat("eq_1", e[1]).putFloat("eq_2", e[2]).putFloat("eq_3", e[3]).putFloat("eq_4", e[4])
            .putString("dsp_preset", dsp.preset).putBoolean("eq10_on", dsp.eq10).putFloat("preamp_db", dsp.preamp)
            .putBoolean("eq_on", dsp.eqOn).putBoolean("preamp_on", dsp.preampOn).putBoolean("fx3d_on", dsp.d3On).putFloat("deep_bass", dsp.deep)
            .putBoolean("night_mode", dsp.night).putBoolean("profiles_on", dsp.profiles)
            .putBoolean("crystal_on", dsp.crystalOn).putBoolean("bass_on", dsp.bassOn).putBoolean("harm_on", dsp.harmOn).putBoolean("deep_on", dsp.deepOn).putFloat("harm_amt", dsp.harm).putBoolean("eq20_on", dsp.eq20).apply()
        run { val ed = prefs.edit(); for (i in 0..9) ed.putFloat("eq10_$i", dsp.e10[i]); for (i in 0..19) ed.putFloat("eq20_$i", dsp.e20[i]); ed.apply() }
        if (dsp.profiles) prefs.edit().putString(RouteKey.key(dsp.route), dspSnap(dsp)).apply()
        try {
            LegacyBridge.proc()?.let {
                it.eq20 = dsp.eq20 && dsp.eqOn; it.bands20 = (if (dsp.eqOn) dsp.e20.toList() else List(20) { 0f }).toFloatArray(); it.eq10 = dsp.eq10 && !dsp.eq20 && dsp.eqOn; it.bands10 = (if (dsp.eqOn) dsp.e10.toList() else List(10) { 0f }).toFloatArray()
                it.preampDb = if (dsp.preampOn) dsp.preamp else 0f; it.deepBass = if (dsp.deepOn) dsp.deep else 0f; it.night = dsp.night; it.harmOn = dsp.harmOn; it.harmAmt = dsp.harm
            }
        } catch (t: Throwable) { }
    }
    // perfiles por salida
    val actx = androidx.compose.ui.platform.LocalContext.current
    DisposableEffect(Unit) {
        val am = try { actx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager } catch (t: Throwable) { null }
        fun detect(): Int {
            val devs = try { am?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.map { it.type } ?: emptyList() } catch (t: Throwable) { emptyList() }
            return when {
                devs.any { it == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET || it == android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER } -> 2
                devs.any { it == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || it == android.media.AudioDeviceInfo.TYPE_USB_HEADSET || it == android.media.AudioDeviceInfo.TYPE_USB_DEVICE } -> 1
                else -> 0
            }
        }
        fun upd() { RouteKey.name = try { am?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET }?.let { x -> val n = x.productName?.toString() ?: ""; val ad = try { x.address ?: "" } catch (t: Throwable) { "" }; if (ad.isNotBlank()) "$n#$ad" else n } ?: "" } catch (t: Throwable) { "" }; RouteKey.tick.intValue++ ; dsp.route = detect() }
        upd()
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(a: Array<out android.media.AudioDeviceInfo>?) { upd() }
            override fun onAudioDevicesRemoved(a: Array<out android.media.AudioDeviceInfo>?) { upd() }
        }
        try { am?.registerAudioDeviceCallback(cb, null) } catch (t: Throwable) { }
        onDispose { try { am?.unregisterAudioDeviceCallback(cb) } catch (t: Throwable) { } }
    }
    LaunchedEffect(dsp.route, RouteKey.tick.intValue) {
        if (dsp.profiles) { val sn = try {
            val own = prefs.getString(RouteKey.key(dsp.route), null) ?: RouteKey.legacyKey(dsp.route)?.let { prefs.getString(it, null) }
            if (own != null) own
            else if (dsp.route == 2 && RouteKey.name.isNotBlank() && sB(prefs, "dev_blank_new", true)) RouteKey.BLANK
            else prefs.getString("prof_" + dsp.route, null)
        } catch (t: Throwable) { null }; if (sn != null) dspLoad(dsp, sn) }
    }
    // favoritas
    var favs by remember { mutableStateOf(try { prefs.getStringSet("fav_uris", emptySet())?.toSet() ?: emptySet() } catch (e: Throwable) { emptySet<String>() }) }
    DisposableEffect(Unit) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == "fav_uris") { val n = try { prefs.getStringSet("fav_uris", emptySet())?.toSet() ?: emptySet() } catch (e: Throwable) { emptySet<String>() }; if (n != favs) favs = n } }
        prefs.registerOnSharedPreferenceChangeListener(l); onDispose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }
    val toggleFav = { u: String ->
        if (u !in favs) MascotUi.fire(ME.HAPPY)
        favs = if (u in favs) favs - u else favs + u
        prefs.edit().putStringSet("fav_uris", favs.toSet()).apply()
    }
    // letras
    val parsed by produceState<ParsedLyrics?>(null, track?.uri, TetiOverlay.lyrVer) {
        value = null
        val t = track
        if (t != null) value = withContext(Dispatchers.IO) { try { (TetiFiles.readLrc(ctx, t.uri) ?: YtHook.lyrics(ctx, t.uri, t.title, t.artist))?.let { TetiFiles.parseLrc(it) } ?: LyricsEngine.loadLyricsForTrack(ctx, t.uri, t.fileName, treeUri) } catch (e: Throwable) { null } }
    }
    val offsets = remember { mutableStateMapOf<String, Long>() }
    val off = offsets[track?.uri.toString()] ?: 0L
    val active = parsed?.let { LyricsEngine.findActiveLineIndex(it.lines, pos + off, it.isSynced) } ?: -1
    var lyricColor by remember { mutableStateOf(readLyricColor(prefs)) }
    // ritmo
    var rhythm by remember { mutableStateOf(RhythmEnergy()) }
    LaunchedEffect(isPlaying) { while (true) { rhythm = DspBridge.rhythmEnergy; delay(PerfMode.rhythmMs) } }

    LaunchedEffect(Unit) {
        while (true) {
            delay(120)
            try {
                val pl = SleepTimer.player ?: continue
                if (SleepTimer.active()) continue
                if (sI(prefs, "crossfade_s", 0) > 0) continue
                val ms = Sizes.xfade
                if (ms <= 0) { if (pl.volume != 1f) pl.volume = 1f; continue }
                val d = pl.duration; val p = pl.currentPosition
                if (d <= 0L || !pl.isPlaying) continue
                val rem = d - p
                val v = when {
                    rem < ms -> rem.toFloat() / ms
                    p < ms / 2 -> (p.toFloat() / (ms / 2f)).coerceAtLeast(0.1f)
                    else -> 1f
                }
                pl.volume = v.coerceIn(0f, 1f)
            } catch (e: Throwable) { }
        }
    }
    CompositionLocalProvider(LocalContentColor provides cc) {
    Box(Modifier.fillMaxSize()) {
        SkinBackdrop(art, isPlaying, rhythm.bass, aura && skinId == 0)
        val baseDen = androidx.compose.ui.platform.LocalDensity.current
        val landUi = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides (if (landUi) androidx.compose.ui.unit.Density(baseDen.density * 0.72f, baseDen.fontScale) else baseDen)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            if (!hideChrome) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    remember { MascotUi.load(prefs); PerfMode.load(prefs) }
                    // el logo no puede comerse el espacio de la lupa y los tres puntos (cabe en 34% del ancho)
                    val tetiCap = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / (if (landUi) 0.72f else 1f)) * 0.34f
                    val tetiCompact = MascotUi.sizeDp * (if (landUi) 0.9f else 1.45f) > 70f
                    if (MascotUi.on) {
                        val prevIdx = remember { mutableStateOf(idx) }
                        val mdir = if (idx > prevIdx.value) 1 else if (idx < prevIdx.value) -1 else 0
                        SideEffect { prevIdx.value = idx }
                        val miniStyle = MascotUi.miniStyle
                        if (miniStyle > 0) {
                            val am = remember { ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager }
                            var mvol by remember { mutableFloatStateOf(0.5f) }
                            LaunchedEffect(Unit) { while (true) { try { am?.let { mvol = it.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / it.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) } } catch (e: Throwable) { }; kotlinx.coroutines.delay(400) } }
                            var asleep by remember { mutableStateOf(false) }
                            LaunchedEffect(isPlaying) { if (isPlaying) asleep = false else { kotlinx.coroutines.delay(30000); asleep = true } }
                            val miniAcc = remember(art) { ArtAccent.fromBitmap(art) } ?: skinAccent()
                            TetiMiniLogo(miniAcc, isPlaying, dsp.enabled, asleep, mvol, mdir, track?.uri?.toString()?.let { it in favs } ?: false, minOf(MascotUi.sizeDp * (if (landUi) 0.9f else 1.45f), tetiCap).dp,
                                onLongPress = { showAssist = true }, onSwipeDown = { showBig = true },
                                onSwipeSide = { d -> val n = Skins.all.size; val ns = (skinId + d + n) % n; setSkin(ns); android.widget.Toast.makeText(ctx, "Skin: " + Skins.all[ns].label, android.widget.Toast.LENGTH_SHORT).show() },
                                bass = rhythm.bass.coerceIn(0f, 1f), treble = rhythm.treble.coerceIn(0f, 1f), shuffle = shuffle, repeat = repeat, pro = miniStyle == 2 && PerfMode.fancy)
                        } else
                        MascotAvatar(prefs, track?.uri?.toString() ?: "", mdir, isPlaying, skinAccent(), minOf(MascotUi.sizeDp, tetiCap).dp,
                            onSwipe = { d -> val n = Skins.all.size; val ns = (skinId + d + n) % n; setSkin(ns); android.widget.Toast.makeText(ctx, "Skin: " + Skins.all[ns].label, android.widget.Toast.LENGTH_SHORT).show() },
                            onLong = { showAssist = true })
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f, fill = false)) {
                        AutoFitText("Teti Sound", MaterialTheme.typography.titleMedium, skinAccent(), fontWeight = FontWeight.Bold)
                        AutoFitText("by Peña Protocol", MaterialTheme.typography.labelSmall, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                    Spacer(Modifier.weight(1f))
if (!tetiCompact) Text(output.ifBlank { status }, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), modifier = Modifier.widthIn(max = 150.dp))
                    IconButton(onClick = openOutput) { Icon(Icons.Rounded.Headphones, "Salida de audio") }
                    IconButton(onClick = { showSearch = true }) { Icon(Icons.Rounded.Search, "Buscar canción") }
                    Box {
                        IconButton(onClick = { showMore = true }) { Icon(Icons.Rounded.MoreVert, "Más") }
                        DropdownMenu(showMore, { showMore = false }) {
                            DropdownMenuItem(text = { Text("Buscar canción") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, onClick = { showMore = false; showSearch = true })
                            DropdownMenuItem(text = { Text("Teti grande") }, leadingIcon = { Icon(Icons.Rounded.OpenInFull, null) }, onClick = { showMore = false; showBig = true })
                            DropdownMenuItem(text = { Text("Editar letra") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, enabled = track != null, onClick = { showMore = false; showLyrEd = true })
                            DropdownMenuItem(text = { Text("Editar carátula") }, leadingIcon = { Icon(Icons.Rounded.Image, null) }, enabled = track != null, onClick = { showMore = false; showCovEd = true })
                            DropdownMenuItem(text = { Text("Avisos legales") }, leadingIcon = { Icon(Icons.Rounded.Info, null) }, onClick = { showMore = false; TetiOverlay.legalReq++ })
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> PlayerTab(track, art, isPlaying, shuffle, repeat, pos, dur, rhythm, coverStyle, vizStyle, focus, { focus = it }, parsed, active, lyricColor,
                        { tab = 1 }, { tab = 2 }, dsp.preset.takeIf { dsp.enabled } ?: "DSP apagado", onCover, onViz, onPlay, onShuffle, onRepeat, onPrev, onNext, onSeek,
                        isFav = track?.uri?.toString()?.let { it in favs } ?: false, onFav = { track?.uri?.toString()?.let { u -> toggleFav(u) } }, onOpenLibrary = { tab = 3 })
                    1 -> LyricsTab(parsed, active, pos, lyricColor, { i -> lyricColor = lyricColors[i]; prefs.edit().putInt("lyric_active_color", lyricColors[i].toInt()).apply() },
                        off, { offsets[track?.uri.toString()] = it }, onSeek, track?.title ?: "", lyricBig, { lyricBig = it }, onEdit = { showLyrEd = true })
                    2 -> SoundHub(dsp, prefs)
                    3 -> LibraryTab(ctx, tracks, idx, prefs, favs, toggleFav, { list, i ->
                        val target = list.getOrNull(i)
                        if (list.size == tracks.size && list.indices.all { list[it].uri == tracks[it].uri }) onSelect(i)
                        else QueueBridge.playList(list.map { it.uri.toString() }, i.coerceAtLeast(0))
                        if (target != null) tab = 0
                    }, onPickFolder)
                    else -> SettingsTab(skinId, setSkin, colorTheme, onColorTheme, coverStyle, onCover, vizStyle, onViz, integrate, onIntegrate, aura, onAura, compact, onCompact, prefs, onPickFolder, nav, keepOn, treeUri, tracks.size)
                }
            }
            if (!hideChrome && nav.mini && tab != 0 && track != null) MiniPlayer(track.title, isPlaying, pos, dur, onPlay, onNext, onPrev) { tab = 0 }
            if (!hideChrome) SkinNav(tab, nav, openOnline) { tab = it }
        }
        }
        SideEffect { TetiNow.uri = track?.uri?.toString() ?: "" }
        PeqAutoApply(prefs, dsp)
        TetiOverlays(prefs) { tab = it }
        if (!TetiOverlay.busy && !fxGuide) TetiTabHint(tab, prefs)
        LaunchedEffect(TetiOverlay.busy, TetiOverlay.fxGuideReq) {
            if ((!TetiOverlay.busy && sB(prefs, "fx_pending", false) && !sB(prefs, "fx_guided_done", false)) || TetiOverlay.fxGuideReq > 0) { fxGuide = true; TetiOverlay.fxGuideReq = 0 }
        }
        if (fxGuide) TetiFxGuide(dsp, prefs, { tab = it }) { fxGuide = false }
        if (showAssist) TetiAssistDropdown(tetiActions, skinAccent()) { showAssist = false }
        if (showTimer) TetiTimerDialog { showTimer = false }
        if (showBig) { BigLib.tracks = tracks; BigLib.onPick = { i -> onSelect(i) } }
        if (showBig) TetiBig(track, art, isPlaying, rhythm, parsed, active, pos, dur, tetiActions.filter { it.label != "Teti grande" && it.label != "Cambiar skin" }, prefs, onPlay, onPrev, onNext, onSeek) { showBig = false }
        if (showSearch) TetiSearch(tracks, { i -> showSearch = false; onSelect(i); tab = 0 }) { showSearch = false }
        if (showLyrEd && track != null) TetiLyricsEditor(track, parsed, pos, isPlaying, onPlay, onSeek, treeUri, { TetiOverlay.lyrVer++ }) { showLyrEd = false }
        PocketOverlay()
        if (showCovEd && track != null) TetiCoverEditor(track, art, treeUri, { TetiOverlay.coverVer++ }) { showCovEd = false }
    }
    }
    FolderGuard(ctx, prefs, tracks.size, treeUri)
}

class NavState(val prefs: SharedPreferences) {
    val order = mutableStateListOf<Int>().also { l ->
        val r = try { sS(prefs, "nav_order", "0,1,2,3,4").split(",").mapNotNull { it.trim().toIntOrNull() } } catch (t: Throwable) { emptyList() }
        l.addAll(if (r.sorted() == listOf(0, 1, 2, 3, 4)) r else listOf(0, 1, 2, 3, 4))
    }
    var style by mutableStateOf(sI(prefs, "nav_style", 0).coerceIn(0, 3))
    val hidden = mutableStateListOf<Int>().also { l -> l.addAll(try { sS(prefs, "nav_hidden", "").split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 0..3 } } catch (t: Throwable) { emptyList() }) }
    fun toggleHidden(i: Int) {
        if (i == 4) return
        if (i in hidden) hidden.remove(i) else if (order.size - hidden.size > 2) hidden.add(i)
        prefs.edit().putString("nav_hidden", hidden.joinToString(",")).apply()
    }
    var labels by mutableStateOf(sB(prefs, "nav_labels", false))
    var mini by mutableStateOf(sB(prefs, "mini_player", true))
    fun move(pos: Int, delta: Int) {
        val to = pos + delta
        if (pos !in order.indices || to !in order.indices) return
        val v = order.removeAt(pos); order.add(to, v)
        prefs.edit().putString("nav_order", order.joinToString(",")).apply()
    }
    fun reset() { order.clear(); order.addAll(listOf(0, 1, 2, 3, 4)); prefs.edit().putString("nav_order", "0,1,2,3,4").apply() }
    fun putStyle(v: Int) { style = v; prefs.edit().putInt("nav_style", v).apply() }
    fun putLabels(v: Boolean) { labels = v; prefs.edit().putBoolean("nav_labels", v).apply() }
    fun putMini(v: Boolean) { mini = v; prefs.edit().putBoolean("mini_player", v).apply() }
}

private fun contrastRatio(a: Color, b: Color): Float {
    val l1 = a.luminance(); val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

/** Devuelve fg si se lee sobre bg; si no, un claro u oscuro que si se lea. */
fun readableOn(fg: Color, bg: Color): Color {
    val b = bg.copy(alpha = 1f)
    if (contrastRatio(fg.copy(alpha = 1f), b) >= 4.5f) return fg.copy(alpha = 1f)
    return if (b.luminance() < 0.4f) Color(0xFFEEF0F4) else Color(0xFF15171B)
}

@Composable
fun MiniPlayer(title: String, playing: Boolean, pos: Long, dur: Long, onPlay: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onOpen: () -> Unit) {
    val s = LocalSkin.current
    val acc = skinAccent()
    val ink = MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape((16 * s.radius).dp)
    var dismissedFor by remember { mutableStateOf<String?>(null) }
    var dx by remember { mutableStateOf(0f) }
    if (dismissedFor == title) return
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val th = with(dens) { 80.dp.toPx() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
        .offset { androidx.compose.ui.unit.IntOffset((dx * 0.4f).toInt(), 0) }
        .clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
        .pointerInput(title) {
            detectDragGestures(onDragEnd = { dx = 0f }, onDragCancel = { dx = 0f }) { ch, drag ->
                ch.consume()
                if (kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) {
                    dx += drag.x
                    if (dx > th) { dx = 0f; onPrev() } else if (dx < -th) { dx = 0f; onNext() }
                } else if (drag.y > 28f) { dismissedFor = title }
            }
        }
        .combinedClickable(onClick = { onOpen() }, onLongClick = { onPlay() })) {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.MusicNote, null, tint = acc, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, color = ink)
            IconButton(onClick = onPrev) { Icon(Icons.Rounded.SkipPrevious, "Anterior", tint = ink) }
            IconButton(onClick = onPlay) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pausa" else "Play", tint = ink) }
            IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "Siguiente", tint = ink) }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(ink.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth(if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f).fillMaxHeight().background(acc))
        }
    }
}

@Composable
private fun SkinNav(sel: Int, nav: NavState, onOnline: () -> Unit, onSel: (Int) -> Unit) {
    val s = LocalSkin.current
    val acc = skinAccent()
    val sc = MaterialTheme.colorScheme
    val ink = sc.onSurface
    var moving by remember { mutableStateOf(-1) }
    val floating = nav.style == 0 || nav.style == 2
    val compact = nav.style == 2
    val minimal = nav.style == 3
    val shape = if (floating) RoundedCornerShape((28 * s.radius).dp) else RoundedCornerShape(0.dp)
    val barBg = if (minimal) Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)) else Brush.horizontalGradient(listOf(lerpC(sc.surface, acc, 0.10f).copy(alpha = 0.78f), lerpC(sc.surface, s.accent2, 0.10f).copy(alpha = 0.78f)))
    Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
      Column(Modifier.then(if (compact) Modifier.width((nav.order.size * 58 + 46).dp) else Modifier.fillMaxWidth()).padding(horizontal = if (floating) 12.dp else 0.dp).padding(bottom = if (floating) 6.dp else 0.dp, top = if (floating) 4.dp else 0.dp)) {
        if (!floating) Box(Modifier.fillMaxWidth().height(1.dp).background(acc.copy(alpha = 0.18f)))
        Row(
            Modifier.fillMaxWidth().height(if (compact) 48.dp else 54.dp).clip(shape).background(barBg)
                .then(if (floating) Modifier.border(1.dp, acc.copy(alpha = 0.28f), shape) else Modifier).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            nav.order.forEachIndexed { pos, i ->
                if (i in nav.hidden && i != sel) return@forEachIndexed
                val (n, ic) = tabIcons[i]
                val on = i == sel
                val showText = (on || nav.labels) && !compact
                Box(Modifier.weight(1f).fillMaxHeight().combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
                    onClick = { onSel(i) }, onLongClick = { moving = pos }
                ), contentAlignment = Alignment.Center) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(if (on) acc.copy(alpha = 0.18f) else Color.Transparent).padding(horizontal = if (on) 12.dp else 6.dp, vertical = 7.dp).animateContentSize(),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(ic, n, modifier = Modifier.size(22.dp), tint = if (on) acc else ink.copy(alpha = 0.6f))
                        if (showText && (on || !nav.labels)) Text(if (s.caps) n.uppercase() else n, style = MaterialTheme.typography.labelMedium, maxLines = 1, color = acc)
                        else if (nav.labels) { /* etiquetas siempre: debajo no cabe en 54 dp, solo la activa lleva texto */ }
                    }
                }
            }
            Box(Modifier.width(44.dp).fillMaxHeight().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onOnline() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Radio, "Música en línea", modifier = Modifier.size(22.dp), tint = acc)
            }
        }
    }
    }
    if (moving >= 0) {
        val nm = tabIcons[nav.order.getOrElse(moving) { 0 }].first
        AlertDialog(onDismissRequest = { moving = -1 }, title = { Text("Mover \"$nm\"") },
            text = { Text("Cambia el lugar de este icono en la barra. También puedes ordenarlos en Ajustes > Barra inferior.") },
            confirmButton = { Row {
                TextButton(enabled = moving > 0, onClick = { nav.move(moving, -1); moving -= 1 }) { Text("◀ Izquierda") }
                TextButton(enabled = moving < nav.order.size - 1, onClick = { nav.move(moving, 1); moving += 1 }) { Text("Derecha ▶") }
            } },
            dismissButton = { TextButton(onClick = { moving = -1 }) { Text("Listo") } })
    }
}

/** Revisa que la carpeta de musica siga accesible y, si la biblioteca quedo vacia, la recarga. */
@Composable
private fun FolderGuard(ctx: Context, prefs: SharedPreferences, count: Int, treeUri: Uri?) {
    LaunchedEffect(treeUri) {
        try {
            val u = treeUri ?: sS(prefs, "last_folder_uri", "").takeIf { it.isNotBlank() }?.let { Uri.parse(it) } ?: return@LaunchedEffect
            prefs.edit().putString("music_folder_backup", u.toString()).apply()
            try { ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (t: Throwable) { }
        } catch (t: Throwable) { }
    }
    LaunchedEffect(count) {
        delay(1500)
        try { if (count > 0) Extras.appendExtras(ctx, prefs, false); if (sB(prefs, "scan_all", false)) Extras.scanAll(ctx, prefs, true) } catch (t: Throwable) { }
    }
    LaunchedEffect(Unit) {
        delay(6000)
        try {
            if (count > 0) return@LaunchedEffect
            val raw = sS(prefs, "last_folder_uri", "").ifBlank { sS(prefs, "music_folder_backup", "") }
            if (raw.isBlank()) return@LaunchedEffect
            if (sS(prefs, "last_folder_uri", "").isBlank()) prefs.edit().putString("last_folder_uri", raw).apply()
            FolderTools.reload(ctx, Uri.parse(raw), false)
        } catch (t: Throwable) { }
    }
}

object FolderTools {
    fun hasPermission(ctx: Context, u: Uri): Boolean = try {
        ctx.contentResolver.persistedUriPermissions.any { it.uri == u && it.isReadPermission }
    } catch (t: Throwable) { false }
    /** Vuelve a cargar la carpeta con el metodo original de la actividad (privado). */
    fun reload(ctx: Context, u: Uri, force: Boolean): Boolean = try {
        val m = ctx.javaClass.getDeclaredMethod("loadAudioFilesFromTree", Uri::class.java, java.lang.Boolean.TYPE)
        m.isAccessible = true; m.invoke(ctx, u, force); true
    } catch (t: Throwable) { false }
}

@Composable
fun SettingsTab(
    skinId: Int, setSkin: (Int) -> Unit, colorTheme: ColorThemeStyle, onColorTheme: (ColorThemeStyle) -> Unit,
    coverStyle: AnimatedCoverStyle, onCover: (AnimatedCoverStyle) -> Unit, vizStyle: MusicVisualizerStyle, onViz: (MusicVisualizerStyle) -> Unit,
    integrate: Boolean, onIntegrate: (Boolean) -> Unit, aura: Boolean, onAura: (Boolean) -> Unit, compact: Boolean, onCompact: (Boolean) -> Unit,
    prefs: SharedPreferences, onPickFolder: () -> Unit, nav: NavState, keepOn: MutableState<Boolean>, treeUri: Uri?, trackCount: Int,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ajustes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (SectionHeaderF(prefs, Icons.Rounded.FolderOpen, "Música")) {
        val ctx0 = androidx.compose.ui.platform.LocalContext.current
        val folderRaw = treeUri?.toString() ?: sS(prefs, "last_folder_uri", "")
        if (folderRaw.isNotBlank()) {
            val fu = Uri.parse(folderRaw)
            val ok = FolderTools.hasPermission(ctx0, fu)
            Text("Carpeta guardada: " + (fu.lastPathSegment ?: folderRaw) + "\nPermiso: " + (if (ok) "activo" else "perdido, vuelve a elegirla") + "  ·  Pistas: " + trackCount, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { FolderTools.reload(ctx0, fu, false) }) { Text("Recargar biblioteca") }
        }
        Button(onClick = onPickFolder) { Text("Elegir carpeta de música") }
        val scanAllS = rememberScanAll(prefs)
        OutlinedButton(onClick = scanAllS) { Text("Escanear toda la música del teléfono") }
        val onlineS = rememberOnline()
        OutlinedButton(onClick = onlineS) { Text("Música en línea (Audius y radio)") }
        if (Extras.msg.value.isNotBlank()) Text(Extras.msg.value, style = MaterialTheme.typography.bodySmall)
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Palette, "Skins")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cambia el aspecto de todo el reproductor.", style = MaterialTheme.typography.bodySmall)
                Skins.all.forEach { sp ->
                    SCard(Modifier.fillMaxWidth(), radius = 14, selected = sp.id == skinId, onClick = { setSkin(sp.id) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sp.label + if (sp.id == 0) " (por defecto)" else "", fontWeight = FontWeight.SemiBold)
                                Text(sp.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                            }
                            if (sp.id == skinId) Icon(Icons.Rounded.CheckCircle, null, tint = skinAccent())
                        }
                    }
                }
            }
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.ColorLens, "Apariencia")) {
        StyleChipSection("Temas de color", ColorThemeStyle.values().map { it.label }, colorTheme.ordinal) { onColorTheme(ColorThemeStyle.values()[it]) }
        StyleChipSection("Carátulas animadas", AnimatedCoverStyle.values().map { it.label } + extraCoverNames.map { "$it ✦" }, ExtraStyle.coverIndex(coverStyle)) { ExtraStyle.pickCover(prefs, it, onCover) }
        StyleChipSection("Efectos de graficado", MusicVisualizerStyle.values().map { it.label } + extraVizNames.map { "$it ✦" }, ExtraStyle.vizIndex(vizStyle)) { ExtraStyle.pickViz(prefs, it, onViz) }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Face, "Teti (la carita)")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var mOn by remember { mutableStateOf(sB(prefs, "mascot_on", true)) }
                var mAn by remember { mutableStateOf(sB(prefs, "mascot_anim", true)) }
                SwitchRowI(Icons.Rounded.Face, "Mostrar a Teti", "La carita junto al nombre, con el color del tema o de la carátula", mOn) { mOn = it; MascotUi.on = it; prefs.edit().putBoolean("mascot_on", it).apply() }
                SwitchRowI(Icons.Rounded.Animation, "Movimientos de Teti", "Reacciona a cambiar de canción, mantener adelantar o retroceder, favoritos, volumen, ecualizador, temporizador de sueño, pausas largas y la hora del día. Tócala: guiño. Doble toque: mira a los lados. Apagado = solo cambia de color", mAn) { mAn = it; MascotUi.anim = it; prefs.edit().putBoolean("mascot_anim", it).apply() }
                Text("Modo de uso", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Ahorro de batería", "Balanceado", "Rendimiento").forEachIndexed { i, l ->
                        FilterChip(PerfMode.mode == i, { PerfMode.mode = i; prefs.edit().putInt("perf_mode", i).apply() }, { Text(l) })
                    }
                }
                Text("Solo cambia la interfaz: Ahorro anima menos (sin rayos ni espectro, ritmo más lento). Balanceado es el punto medio. Rendimiento anima todo a máxima fluidez. El sonido es idéntico en los tres.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Text("Mini-logo (barra de arriba)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Carita clásica", "Teti mini", "Teti Pro").forEachIndexed { i, l ->
                        FilterChip(MascotUi.miniStyle == i, { MascotUi.miniStyle = i; prefs.edit().putInt("mini_style", i).apply() }, { Text(l) })
                    }
                }
                Text("Pro: rayos con el ecualizador, flow al ritmo y reacciones a shuffle/repetir. Mini: aro y caras sin extras. Clásica: la carita de antes. Triple toque cambia el tema en Mini y Pro.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                FxSlider("Tamaño de Teti (${MascotUi.sizeDp.toInt()} dp)", MascotUi.sizeDp, 28f..80f) { MascotUi.sizeDp = Math.round(it).toFloat(); prefs.edit().putFloat("mascot_size", MascotUi.sizeDp).apply() }
                var tiOn by remember { mutableStateOf(sB(prefs, "teti_info", true)) }
                SwitchRowI(Icons.Rounded.Info, "Teti te explica (icono i)", "Muestra la i junto a cada ajuste de sonido para que Teti diga qué hace, qué buscar y qué escuchar", tiOn) { tiOn = it; TetiInfoUi.on = it; prefs.edit().putBoolean("teti_info", it).apply() }
                var spOn by remember { mutableStateOf(sB(prefs, "splash_on", true)) }
                var wzOn by remember { mutableStateOf(sB(prefs, "wizard_on", true)) }
                SwitchRowI(Icons.Rounded.Face, "Teti al abrir la app", "Muestra el logo de Teti un momento al abrir", spOn) { spOn = it; prefs.edit().putBoolean("splash_on", it).apply() }
                SwitchRowI(Icons.Rounded.School, "Asistente de bienvenida", "Teti te enseña la app con un tour la primera vez. Apagado = no aparece solo", wzOn) { wzOn = it; prefs.edit().putBoolean("wizard_on", it).apply() }
                OutlinedButton(onClick = { TetiOverlay.tourRequest++ }) { Text("Ver el tour ahora") }
                OutlinedButton(onClick = { TetiOverlay.comicReq++ }) { Text("Ver la historia de Teti otra vez") }
                OutlinedButton(onClick = { TetiOverlay.legalReq++ }) { Text("Avisos legales") }
                var sfx by remember { mutableStateOf(sB(prefs, "sfx_on", true)) }
                var bart by remember { mutableStateOf(sB(prefs, "big_art", true)) }
                SwitchRowI(Icons.Rounded.VolumeUp, "Sonidito de Teti", "Un pitido corto al tocarla y en sus menús. Apagado = silencio", sfx) { sfx = it; TetiSfx.on = it; prefs.edit().putBoolean("sfx_on", it).apply() }
                SwitchRowI(Icons.Rounded.Palette, "Teti grande con colores de la carátula", "Su color cambia con la portada de cada canción", bart) { bart = it; prefs.edit().putBoolean("big_art", it).apply() }
                OutlinedButton(onClick = { TetiOverlay.fxGuideReq++ }) { Text("Guía de efectos") }
                OutlinedButton(onClick = { for (i in 0..4) prefs.edit().remove("hint_$i").apply(); TetiOverlay.hintReset++ }) { Text("Ver otra vez las ayudas de cada pestaña") }
                OutlinedButton(onClick = { MascotUi.sizeDp = 40f; prefs.edit().putFloat("mascot_size", 40f).apply() }) { Text("Tamaño original de Teti (40 dp)") }
            }
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.AspectRatio, "Tamaños del reproductor")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                SwitchRow("Ajustar todo a la pantalla", "El reproductor cabe completo sin deslizar; la carátula se adapta al espacio libre", Sizes.fit) { Sizes.setB(prefs, "fit_screen", it) }
                FxSlider("Carátula (${(Sizes.cover * 100).toInt()}%)", Sizes.cover, 0.4f..1f) { Sizes.setF(prefs, "sz_cover", it) }
                FxSlider("Visualizador (${(Sizes.viz * 100).toInt()}%)", Sizes.viz, 0.4f..1.4f) { Sizes.setF(prefs, "sz_viz", it) }
                FxSlider("Botones de control (${(Sizes.ctl * 100).toInt()}%)", Sizes.ctl, 0.7f..1.3f) { Sizes.setF(prefs, "sz_ctl", it) }
                FxSlider("Título (${(Sizes.text * 100).toInt()}%)", Sizes.text, 0.7f..1.3f) { Sizes.setF(prefs, "sz_text", it) }
                SwitchRow("Mostrar visualizador", "Apágalo para ganar espacio", Sizes.showViz) { Sizes.setB(prefs, "show_viz", it) }
                OutlinedButton(onClick = { Sizes.reset(prefs) }) { Text("Restablecer tamaños") }
            }
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Fullscreen, "Pantalla completa")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRow("Ocultar Cola", "En pantalla completa no se muestra el botón de cola", Sizes.hideQueueFocus) { Sizes.setB(prefs, "focus_hide_queue", it) }
                SwitchRow("Ocultar Velocidad", "En pantalla completa no se muestra el control de velocidad", Sizes.hideSpeedFocus) { Sizes.setB(prefs, "focus_hide_speed", it) }
                var fsRoute by remember { mutableStateOf(sB(prefs, "fs_route", true)) }
                var fsSleep by remember { mutableStateOf(sB(prefs, "fs_hide_sleep", false)) }
                var fsDsp by remember { mutableStateOf(sB(prefs, "fs_hide_dsp", false)) }
                SwitchRow("Mostrar ruta y formato de salida", "Chip con la salida y el formato que Android informa (no promete el camino exacto del sonido)", fsRoute) { fsRoute = it; prefs.edit().putBoolean("fs_route", it).apply() }
                SwitchRow("Ocultar Dormir", "Quita el chip del temporizador de sueño del reproductor", fsSleep) { fsSleep = it; prefs.edit().putBoolean("fs_hide_sleep", it).apply() }
                SwitchRow("Ocultar chip de Efectos", "Quita el chip del preset de efectos del reproductor", fsDsp) { fsDsp = it; prefs.edit().putBoolean("fs_hide_dsp", it).apply() }
            }
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.TouchApp, "Controles del reproductor")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                var gOn by remember { mutableStateOf(sB(prefs, "ctl_gestures", true)) }
                SwitchRow("Gestos en los controles", "Desliza a los lados sobre los botones para adelantar o retroceder, y arriba o abajo para subir o bajar el volumen", gOn) { gOn = it; prefs.edit().putBoolean("ctl_gestures", it).apply() }
                SwitchRow("Textos de instrucciones", "Los avisos \"mantén pulsado para cambiar\" y similares", UiPrefs.showLabels) { UiPrefs.setShowLabels(prefs, it) }
            }
        }
        StyleChipSection("Volumen", volStyleNames, Sizes.volStyle) { Sizes.setVol(prefs, it) }
        StyleChipSection("Barra de progreso", seekBarNames, UiPrefs.seekStyle) { UiPrefs.setSeek(prefs, it) }
        StyleChipSection("Botones", ctlStyleNames, UiPrefs.ctlStyle) { UiPrefs.setCtl(prefs, it) }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Lyrics, "Letras en el reproductor")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRow("Mostrar letras", "Línea de letra y panel sobre la carátula", UiPrefs.showLyrics) { UiPrefs.setShowLyrics(prefs, it) }
                
            }
        }
        StyleChipSection("Estilo de letra sobre la carátula", lyricStyleNames, UiPrefs.lyricStyle) { UiPrefs.setLyric(prefs, it) }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Palette, "Colores y visualizador")) {
        SwitchRow("Colores según la carátula", "El color de acento sigue a la portada de cada pista", ArtAccent.on.value) { ArtAccent.on.value = it; prefs.edit().putBoolean("art_colors", it).apply() }
        StyleChipSection("Visualizador real (lee el audio)", listOf("Original", "Barras", "Espejo", "Círculo"), VizReal.mode.intValue) { VizReal.set(prefs, it) }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.ViewCarousel, "Barra inferior")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Orden de los iconos (también: mantén pulsado un icono en la barra).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                nav.order.forEachIndexed { pos, i ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(tabIcons[i].second, null, tint = skinAccent(), modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(tabIcons[i].first, modifier = Modifier.weight(1f))
                        IconButton(enabled = pos > 0, onClick = { nav.move(pos, -1) }) { Icon(Icons.Rounded.ArrowUpward, "Subir") }
                        IconButton(enabled = pos < nav.order.size - 1, onClick = { nav.move(pos, 1) }) { Icon(Icons.Rounded.ArrowDownward, "Bajar") }
                    }
                }
                OutlinedButton(onClick = { nav.reset() }) { Text("Orden original") }
            }
        }
        StyleChipSection("Estilo de la barra", listOf("Flotante integrada", "Pegada abajo", "Cápsula (solo iconos)", "Minimal sin fondo"), nav.style) { nav.putStyle(it) }
        Text("Pestañas visibles (Ajustes siempre queda visible; mínimo 2)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            for (ti in 0..3) FilterChip(selected = ti !in nav.hidden, onClick = { nav.toggleHidden(ti) }, label = { Text(tabIcons[ti].first) })
        }
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRowI(Icons.Rounded.MusicNote, "Mini reproductor", "Muestra la canción y play/pausa sobre la barra cuando estás en otra pestaña", nav.mini) { nav.putMini(it) }
            }
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Timer, "Temporizador de sueño")) {
        Text("Baja el volumen poco a poco y pausa. Se inicia aquí o con el botón de luna del reproductor.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        StyleChipSection("Duración de la bajada", listOf("5 s", "10 s", "20 s", "30 s", "60 s"), listOf(5, 10, 20, 30, 60).indexOf(SleepTimer.fadeSec.intValue).coerceAtLeast(1)) { SleepTimer.fadeSec.intValue = listOf(5, 10, 20, 30, 60)[it] }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf(15, 30, 45, 60, 90).forEach { m -> AssistChip(onClick = { SleepTimer.startMinutes(m) }, label = { Text("$m min") }) }
            AssistChip(onClick = { SleepTimer.cancel() }, label = { Text("Cancelar") })
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.GraphicEq, "Transición entre pistas")) {
        StyleChipSection("Fundido de salida y entrada", listOf("Apagado", "2 s", "4 s", "6 s"), listOf(0, 2000, 4000, 6000).indexOf(Sizes.xfade).coerceAtLeast(0)) { Sizes.setXfade(prefs, listOf(0, 2000, 4000, 6000)[it]) }
        Text("Baja el volumen al final de cada pista y lo sube al empezar la siguiente. No mezcla dos pistas a la vez. El audio y los efectos no se tocan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        }
        if (SectionHeaderF(prefs, Icons.Rounded.LibraryMusic, "Biblioteca y fondo")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRow("Integrar tema con la carátula", "Los colores salen de la portada", integrate, onIntegrate)
                SwitchRow("Aura de la carátula", "Resplandor detrás (skin Nativa)", aura, onAura)
                SwitchRow("Lista compacta", "Tarjetas más pequeñas", compact, onCompact)
            }
        }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.Tune, "General")) {
        SCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRowI(Icons.Rounded.ScreenLockPortrait, "Mantener pantalla encendida", "Evita que se apague mientras usas la app", keepOn.value) { keepOn.value = it; prefs.edit().putBoolean("keep_awake", it).apply() }
            }
        }
        StyleChipSection("Pestaña al abrir la app", listOf("Reproductor", "Letras", "Efectos", "Biblioteca", "Ajustes"), sI(prefs, "start_tab", 0).coerceIn(0, 4)) { prefs.edit().putInt("start_tab", it).apply() }
        }
        if (SectionHeaderF(prefs, Icons.Rounded.HighQuality, "Calidad de sonido y salida")) {
        HelpI(Icons.Rounded.Info, "Los ajustes de sonido ahora están en la pestaña Efectos, separados por categoría (desliza o toca las pestañas de arriba). El respaldo de ajustes está en Efectos > Salida y calidad.")
        }
        if (SectionHeaderF(prefs, Icons.Rounded.BugReport, "Diagnóstico")) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        OutlinedButton(onClick = { AppLog.share(ctx) }) { Text("Compartir registro de la app") }
        Text("Si algo falla, comparte el registro para poder revisarlo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        }
        Spacer(Modifier.height(24.dp))
    }
}

fun sB(p: SharedPreferences, k: String, d: Boolean): Boolean = try { p.getBoolean(k, d) } catch (e: Throwable) { d }
fun sF(p: SharedPreferences, k: String, d: Float): Float = try { p.getFloat(k, d) } catch (e: Throwable) { (p.all[k] as? Number)?.toFloat() ?: d }
fun sI(p: SharedPreferences, k: String, d: Int): Int = try { p.getInt(k, d) } catch (e: Throwable) { d }
fun sS(p: SharedPreferences, k: String, d: String): String = try { p.getString(k, d) ?: d } catch (e: Throwable) { d }
fun readLyricColor(p: SharedPreferences): Long {
    val v = (try { p.all["lyric_active_color"] } catch (e: Throwable) { null }) as? Number ?: return 0L
    val n = v.toLong()
    return if (n in 0..5) lyricColors[n.toInt()] else (n and 0xFFFFFFFFL)
}


/** Perfil por salida: los Bluetooth se guardan por nombre del dispositivo (cada audifono su perfil). */
object RouteKey {
    @Volatile var name: String = ""
    val tick = androidx.compose.runtime.mutableIntStateOf(0)
    fun key(route: Int): String = if (route == 2 && name.isNotBlank()) "prof_bt_" + name.take(70) else "prof_" + route
    /** Clave vieja (solo nombre del producto), para no perder perfiles guardados antes de 29.40. */
    fun legacyKey(route: Int): String? = if (route == 2 && name.contains("#")) "prof_bt_" + name.substringBefore("#").take(40) else null
    /** Todo apagado y plano para un dispositivo nuevo. El limitador no cambia. */
    val BLANK: String = (listOf(1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f) + List(5) { 0f } + List(10) { 0f } + listOf(0.5f, 0f, 0f, 0f, 0f) + listOf(0f) + List(20) { 0f }).joinToString("|")
}
