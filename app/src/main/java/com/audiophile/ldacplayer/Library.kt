@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.audiophile.ldacplayer

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val subTabs = listOf("Pistas", "Álbumes", "Artistas", "Listas")

@Composable
fun LibraryTab(
    ctx: Context, tracksAll: List<AudioTrackItem>, currentIndex0: Int, prefs: SharedPreferences,
    favs: Set<String>, onFav: (String) -> Unit, onPlayAt: (List<AudioTrackItem>, Int) -> Unit, onPickFolder: () -> Unit,
) {
    // selector de biblioteca (solo Teti YT): 0 = telefono, 1 = Teti Play guardado, 2 = todo junto. En la publica siempre 2 (sin cambios).
    var libMode by remember { mutableStateOf(if (YtHook.enabled) sI(prefs, "lib_mode", 0).coerceIn(0, 2) else 2) }
    LaunchedEffect(libMode) { try { YtHook.restoreTracks(ctx) } catch (t: Throwable) { } }
    val curUri = tracksAll.getOrNull(currentIndex0)?.uri
    var selMode by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    val dlAction = YtHook.rememberDownloader()
    val tracks = if (libMode == 2) tracksAll else tracksAll.filter { (it.uri.scheme == "ytm") == (libMode == 1) }
    val currentIndex = if (libMode == 2) currentIndex0 else tracks.indexOfFirst { it.uri == curUri }
    var sub by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var onlyFav by remember { mutableStateOf(false) }
    var drill by remember { mutableStateOf<Pair<String, String>?>(null) }   // (kind, name)
    var lists by remember { mutableStateOf(Playlists.lists) }
    var addFor by remember { mutableStateOf<AudioTrackItem?>(null) }
    var newListOpen by remember { mutableStateOf(false) }
    var delList by remember { mutableStateOf<String?>(null) }
    val refresh = { lists = Playlists.lists }
    BackHandler(enabled = drill != null) { drill = null }

    val byUri = remember(tracksAll, tracksAll.size) { tracksAll.associateBy { it.uri.toString() } }
    fun smart(name: String): List<AudioTrackItem> = when (name) {
        "Favoritas" -> tracks.filter { it.uri.toString() in favs }
        "Más escuchadas" -> PlayStats.counts.entries.sortedByDescending { it.value.first }.take(50).mapNotNull { byUri[it.key] }
        "Reproducidas hace poco" -> PlayStats.counts.entries.sortedByDescending { it.value.second }.take(50).mapNotNull { byUri[it.key] }
        "Añadidas hace poco" -> PlayStats.firstSeen.entries.sortedByDescending { it.value }.take(50).mapNotNull { byUri[it.key] }
        "Nunca reproducidas" -> tracks.filter { PlayStats.counts[it.uri.toString()] == null }
        "Posibles duplicadas" -> tracks.groupBy { it.title.trim().lowercase() + "|" + it.artist.trim().lowercase() }.values.filter { it.size > 1 }.flatten()
        "Sin etiquetas" -> tracks.filter { it.artist.isBlank() || it.artist == "Artista desconocido" || it.album.isBlank() || it.album == "Álbum local" || it.title.isBlank() }
        "Sin carátula" -> tracks.filter { it.artwork == null }
        "Sin pérdida (FLAC, WAV)" -> tracks.filter { val f = it.fileName.lowercase(); f.endsWith(".flac") || f.endsWith(".wav") }
        else -> emptyList()
    }
    val smartNames = listOf("Favoritas", "Más escuchadas", "Reproducidas hace poco", "Añadidas hace poco", "Nunca reproducidas", "Sin pérdida (FLAC, WAV)", "Posibles duplicadas", "Sin etiquetas", "Sin carátula")
    fun matches(t: AudioTrackItem): Boolean {
        if (onlyFav && t.uri.toString() !in favs) return false
        if (query.isBlank()) return true
        val q = query.trim().lowercase()
        return t.title.lowercase().contains(q) || t.artist.lowercase().contains(q) || t.album.lowercase().contains(q)
    }
    val drillList: List<AudioTrackItem>? = drill?.let { (k, n) ->
        when (k) {
            "album" -> tracks.filter { it.album == n }
            "artist" -> tracks.filter { it.artist == n }
            "list" -> (lists[n] ?: emptyList()).mapNotNull { byUri[it] }.filter { libMode == 2 || (it.uri.scheme == "ytm") == (libMode == 1) }
            "smart" -> smart(n)
            else -> emptyList()
        }.filter { matches(it) }
    }

        var sortMode by remember { mutableStateOf(sI(prefs, "lib_sort", 0).coerceIn(0, 4)) }
        var dates by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
        LaunchedEffect(tracks.size, sortMode >= 3) {
            if (sortMode >= 3 && dates.size < tracks.size) {
                val m = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { LibDates.load(ctx, tracks) }
                dates = m
            }
        }
        var view by remember { mutableStateOf(sI(prefs, "lib_view", 0).coerceIn(0, libViewNames.size - 1)) }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(drill?.second ?: "Biblioteca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (drill != null) TextButton(onClick = { drill = null }) { Text("Atrás") }
            IconButton(onClick = { AppLog.share(ctx) }) { Icon(Icons.Rounded.BugReport, "Registro") }
            val scanAllL = rememberScanAll(prefs)
            val onlineL = rememberOnline()
            var ytSearchOpen by remember { mutableStateOf(false) }
            if (ytSearchOpen) OnlineDialog(onClose = { ytSearchOpen = false }, initialQuery = query)
            if (YtHook.enabled && libMode == 1) IconButton(onClick = { ytSearchOpen = true }) { Icon(Icons.Rounded.Search, "Buscar en Teti Play") }
            IconButton(onClick = onlineL) { Icon(Icons.Rounded.Radio, "Música en línea") }
            IconButton(onClick = scanAllL) { Icon(Icons.Rounded.Sync, "Escanear toda la música del teléfono") }
            IconButton(onClick = onPickFolder) { Icon(Icons.Rounded.FolderOpen, "Carpeta") }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Buscar") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Borrar") } },
            shape = skinShape(16)
        )
        if (YtHook.enabled && libMode == 1 && query.isNotBlank()) { var yo by remember { mutableStateOf(false) }; if (yo) OnlineDialog(onClose = { yo = false }, initialQuery = query); FilledTonalButton(onClick = { yo = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.SmartDisplay, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Buscar \"" + query.trim() + "\" en Teti Play") } }
        if (YtHook.enabled && libMode != 0) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = selMode, onClick = { selMode = !selMode; sel = emptySet() }, label = { Text("Seleccionar") }, leadingIcon = { Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp)) })
            if (selMode) {
                TextButton(onClick = { sel = tracks.filter { it.uri.scheme == "ytm" && matches(it) }.map { it.uri.toString() }.toSet() }) { Text("Todo Teti Play") }
                TextButton(onClick = { sel = emptySet() }) { Text("Ninguno") }
                if (YtHook.personal) Button(enabled = sel.isNotEmpty(), onClick = { dlAction(tracks.filter { it.uri.toString() in sel && it.uri.scheme == "ytm" }.map { OTrack(it.uri.lastPathSegment ?: "", it.title, it.artist, null, it.uri.toString(), "") }) }) { Icon(Icons.Rounded.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(DlHook.dl + " (" + sel.size + ")") }
            }
        }
        var clearYt by remember { mutableStateOf(false) }
        if (clearYt) AlertDialog(onDismissRequest = { clearYt = false }, title = { Text("¿Vaciar la biblioteca Teti Play?") }, text = { Text("Quita los temas de Teti Play de la biblioteca. Los temas que estén en tus listas NO se borran (esos se quitan desde la lista). Tampoco toca tu música del teléfono ni lo descargado.") },
            confirmButton = { TextButton(onClick = { val k = YtHook.forget(ctx, null); clearYt = false; if (k > 0) android.widget.Toast.makeText(ctx, "Se conservaron $k temas que están en tus listas", android.widget.Toast.LENGTH_LONG).show() }) { Text("Vaciar") } }, dismissButton = { TextButton(onClick = { clearYt = false }) { Text("Cancelar") } })
        var wipeYt by remember { mutableStateOf(false) }
        if (wipeYt) AlertDialog(onDismissRequest = { wipeYt = false }, title = { Text("¿Borrar TODO lo de Teti Play?") }, text = { Text("Borra la biblioteca Teti Play, los temas de Teti Play dentro de TUS LISTAS, el historial de búsqueda, 'Para ti' y las carátulas guardadas. No borra los archivos que descargaste ni tu música del teléfono. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { YtHook.forgetEverything(ctx); refresh(); wipeYt = false }) { Text("Borrar todo") } }, dismissButton = { TextButton(onClick = { wipeYt = false }) { Text("Cancelar") } })
        if (YtHook.enabled && libMode == 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { clearYt = true }) { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Vaciar biblioteca Teti Play") }
            TextButton(onClick = { wipeYt = true }) { Icon(Icons.Rounded.DeleteForever, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Borrar TODO lo de Teti Play") }
        }
        if (YtHook.enabled) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Teléfono", "Teti Play", "Todo junto").forEachIndexed { i, n -> FilterChip(selected = libMode == i, onClick = { libMode = i; drill = null; prefs.edit().putInt("lib_mode", i).apply() }, label = { Text(n) }) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = onlyFav, onClick = { onlyFav = !onlyFav }, label = { Text("Favoritas") }, leadingIcon = { Icon(if (onlyFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, modifier = Modifier.size(16.dp)) })
            if (drill == null) LibDrop("Agrupar", Icons.Rounded.Folder, subTabs, sub) { sub = it }
            if (drill == null && sub == 0) LibDrop("Vista", libViewIcons[view], libViewNames, view) { view = it; prefs.edit().putInt("lib_view", it).apply() }
            if (drill == null && sub == 0) LibDrop("Orden", Icons.Rounded.SwapVert, listOf("Normal", "Nombre A-Z", "Nombre Z-A", "Último agregado", "Primer agregado"), sortMode) { sortMode = it; prefs.edit().putInt("lib_sort", it).apply() }
        }
        if (drill != null) {
            val dl = drillList ?: emptyList()
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(dl, key = { it.uri.toString() }) { t -> if (selMode) SelRow(t, sel) { u -> sel = if (u in sel) sel - u else sel + u } else TrackRow(t, tracks, currentIndex, favs, onFav, { onPlayAt(dl, dl.indexOf(t)) }, { addFor = t }, if (drill?.first == "list") ({ Playlists.removeTrack(prefs, drill!!.second, t.uri.toString()); refresh() }) else null, if (t.uri.scheme == "ytm") ({ if (YtHook.forget(ctx, t.uri.toString()) > 0) android.widget.Toast.makeText(ctx, "Está en una de tus listas: quítala desde la lista", android.widget.Toast.LENGTH_LONG).show() }) else null) }
            }
        } else when (sub) {
            0 -> {
                val shown = tracks.filter { matches(it) }.let { l ->
                    when (sortMode) {
                        1 -> l.sortedBy { it.title.lowercase() }
                        2 -> l.sortedByDescending { it.title.lowercase() }
                        3 -> l.sortedByDescending { dates[it.uri.toString()] ?: 0L }
                        4 -> l.sortedBy { dates[it.uri.toString()] ?: Long.MAX_VALUE }
                        else -> l
                    }
                }
                if (selMode) SelGrid(shown, sel) { u -> sel = if (u in sel) sel - u else sel + u }
                else if (view != 0) LibraryStyled(view, shown, tracks.getOrNull(currentIndex)?.uri?.toString(), favs, onFav) { i -> onPlayAt(shown, i) }
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(shown, key = { it.uri.toString() }) { t -> if (selMode) SelRow(t, sel) { u -> sel = if (u in sel) sel - u else sel + u } else TrackRow(t, tracks, currentIndex, favs, onFav, { onPlayAt(shown, shown.indexOf(t)) }, { addFor = t }, null, if (t.uri.scheme == "ytm") ({ if (YtHook.forget(ctx, t.uri.toString()) > 0) android.widget.Toast.makeText(ctx, "Está en una de tus listas: quítala desde la lista", android.widget.Toast.LENGTH_LONG).show() }) else null) }
                }
            }
            1 -> GroupList(tracks.filter { matches(it) }.groupBy { it.album }.toSortedMap(), "álbum") { drill = "album" to it }
            2 -> GroupList(tracks.filter { matches(it) }.groupBy { it.artist }.toSortedMap(), "artista") { drill = "artist" to it }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                item { Text("Inteligentes", style = MaterialTheme.typography.labelLarge, color = skinAccent()) }
                items(smartNames) { n ->
                    SCard(Modifier.fillMaxWidth(), onClick = { drill = "smart" to n }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = skinAccent()); Spacer(Modifier.width(10.dp))
                            Text(n, Modifier.weight(1f)); Text("${smart(n).size}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tus listas", style = MaterialTheme.typography.labelLarge, color = skinAccent(), modifier = Modifier.weight(1f))
                        TextButton(onClick = { PlaylistBridge.importM3u() }) { Text("Importar .m3u8") }
                        TextButton(onClick = { newListOpen = true }) { Text("Nueva") }
                    }
                }
                items(lists.keys.toList()) { n ->
                    SCard(Modifier.fillMaxWidth(), onClick = { drill = "list" to n }) {
                        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.QueueMusic, null, tint = skinAccent()); Spacer(Modifier.width(10.dp))
                            Text(n, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${lists[n]?.size ?: 0}", style = MaterialTheme.typography.labelMedium)
                            IconButton(onClick = {
                                val body = (lists[n] ?: emptyList()).joinToString("\n") { byUri[it]?.let { t -> "#EXTINF:-1,${t.artist} - ${t.title}\n$it" } ?: it }
                                val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "$n.m3u8"); putExtra(Intent.EXTRA_TEXT, "#EXTM3U\n$body") }
                                ctx.startActivity(Intent.createChooser(i, "Exportar lista").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }) { Icon(Icons.Rounded.Share, "Exportar") }
                            if (YtHook.personal && (lists[n] ?: emptyList()).any { it.startsWith("ytm://") }) IconButton(onClick = { dlAction((lists[n] ?: emptyList()).filter { it.startsWith("ytm://") }.map { u -> byUri[u]?.let { t -> OTrack(u.substringAfterLast('/'), t.title, t.artist, null, u, "") } ?: OTrack(u.substringAfterLast('/'), u.substringAfterLast('/'), "Teti Play", null, u, "") }) }) { Icon(Icons.Rounded.Download, DlHook.dlList) }
                            IconButton(onClick = { delList = n }) { Icon(Icons.Rounded.Delete, "Borrar") }
                        }
                    }
                }
            }
        }
    }
    delList?.let { n ->
        AlertDialog(onDismissRequest = { delList = null }, title = { Text("¿Borrar la lista?") }, text = { Text("\"$n\" se eliminará. Las canciones no se borran.") },
            confirmButton = { TextButton(onClick = { Playlists.delete(prefs, n); refresh(); if (drill?.second == n) drill = null; delList = null }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { delList = null }) { Text("Cancelar") } })
    }
    if (newListOpen) NewListDialog({ newListOpen = false }) { Playlists.create(prefs, it, emptyList()); refresh() }
    addFor?.let { t ->
        AlertDialog(onDismissRequest = { addFor = null }, title = { Text("Añadir a una lista o compartir") },
            text = {
                Column {
                    lists.keys.forEach { n -> TextButton(onClick = { Playlists.addTrack(prefs, n, t.uri.toString()); refresh(); addFor = null }) { Text(n) } }
                    TextButton(onClick = { addFor = null; newListOpen = true }) { Text("+ Nueva lista") }
                    TextButton(onClick = {
                        try {
                            val i = Intent(Intent.ACTION_SEND).apply { type = "audio/*"; putExtra(Intent.EXTRA_STREAM, t.uri); putExtra(Intent.EXTRA_SUBJECT, t.title); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            ctx.startActivity(Intent.createChooser(i, "Compartir canción").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Throwable) { }
                        addFor = null
                    }) { Text("Compartir archivo") }
                }
            }, confirmButton = { TextButton(onClick = { addFor = null }) { Text("Cerrar") } })
    }
}

@Composable
fun NewListDialog(onClose: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onClose, title = { Text("Nueva lista") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Nombre") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim()); onClose() }) { Text("Crear") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } })
}

@Composable
fun GroupList(groups: Map<String, List<AudioTrackItem>>, kind: String, onOpen: (String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
        items(groups.keys.toList(), key = { it }) { n ->
            val g = groups[n] ?: emptyList()
            Row(Modifier.fillMaxWidth().clip(skinShape(14)).clickable { onOpen(n) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                QueueThumb(g.firstOrNull { it.artwork != null }?.artwork, 52)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.ifBlank { "Sin $kind" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text("${g.size} pistas", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                }
            }
        }
    }
}

@Composable
fun TrackRow(
    t: AudioTrackItem, all: List<AudioTrackItem>, currentIndex: Int, favs: Set<String>, onFav: (String) -> Unit,
    onPlay: () -> Unit, onAddList: () -> Unit, onRemoveFromList: (() -> Unit)?, onForget: (() -> Unit)? = null,
) {
    val cur = all.getOrNull(currentIndex)?.uri == t.uri
    var menu by remember { mutableStateOf(false) }
    val shareCtx = androidx.compose.ui.platform.LocalContext.current
    val isFav = t.uri.toString() in favs
    Row(
        Modifier.fillMaxWidth().clip(skinShape(14))
            .background(if (cur) skinAccent().copy(alpha = 0.16f) else Color.Transparent)
            .clickable { onPlay() }.padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QueueThumb(t.artwork, 48, cur)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (cur) FontWeight.Bold else FontWeight.Medium)
            Text("${t.artist} • ${t.album}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        }
        IconButton(onClick = { onFav(t.uri.toString()) }, modifier = Modifier.size(36.dp)) {
            Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorita", tint = if (isFav) skinAccent() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.MoreVert, "Más") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Reproducir a continuación") }, onClick = { QueueBridge.playNext(t.uri.toString()); menu = false })
                DropdownMenuItem(text = { Text("Añadir al final de la cola") }, onClick = { QueueBridge.addEnd(t.uri.toString()); menu = false })
                DropdownMenuItem(text = { Text("Añadir a una lista") }, onClick = { menu = false; onAddList() })
                DropdownMenuItem(text = { Text("Copiar nombre") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menu = false; copyTrackName(shareCtx, t) })
                DropdownMenuItem(text = { Text("Compartir archivo") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false; ShareFile.share(shareCtx, t) })
                if (onRemoveFromList != null) DropdownMenuItem(text = { Text("Quitar de esta lista") }, onClick = { menu = false; onRemoveFromList() })
                if (onForget != null) DropdownMenuItem(text = { Text("Quitar de la biblioteca Teti Play") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onForget() })
            }
        }
    }
}


/** Fecha en que cada archivo se agrego o modifico (para ordenar). Se lee una vez en segundo plano; sin permisos nuevos. */
object LibDates {
    fun load(ctx: Context, tracks: List<AudioTrackItem>): Map<String, Long> {
        val out = HashMap<String, Long>(tracks.size * 2)
        val cr = ctx.contentResolver
        for (t in tracks) {
            val key = t.uri.toString()
            var v = 0L
            try {
                val media = t.uri.authority == "media"
                val col = if (media) "date_added" else "last_modified"
                cr.query(t.uri, arrayOf(col), null, null, null)?.use { c -> if (c.moveToFirst()) { v = c.getLong(0); if (media) v *= 1000L } }
            } catch (e: Throwable) { }
            if (v <= 0L) v = PlayStats.firstSeen[key] ?: 0L
            out[key] = v
        }
        return out
    }
}


/** Boton desplegable compacto: muestra la opcion actual y abre un menu con las demas. */
@Composable
fun LibDrop(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { open = true }, label = { Text(title + ": " + items.getOrElse(selected) { "" }, maxLines = 1) },
            leadingIcon = { Icon(icon, null, modifier = Modifier.size(16.dp)) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, modifier = Modifier.size(18.dp)) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEachIndexed { i, n ->
                DropdownMenuItem(text = { Text(n, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal) }, onClick = { open = false; onSelect(i) },
                    trailingIcon = { if (i == selected) Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)) })
            }
        }
    }
}


@Composable
fun SelRow(t: AudioTrackItem, sel: Set<String>, onToggle: (String) -> Unit) {
    val u = t.uri.toString(); val yt = t.uri.scheme == "ytm"
    Row(Modifier.fillMaxWidth().clip(skinShape(14)).clickable(enabled = yt) { onToggle(u) }.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = u in sel, onCheckedChange = if (yt) ({ onToggle(u) }) else null, enabled = yt)
        QueueThumb(t.artwork, 44, false)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(if (yt) t.artist else "Del teléfono (no se descarga)", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        }
    }
}


@Composable
fun SelGrid(shown: List<AudioTrackItem>, sel: Set<String>, onToggle: (String) -> Unit) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(104.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
        gridItems(shown, key = { it.uri.toString() }) { t ->
            val u = t.uri.toString(); val yt = t.uri.scheme == "ytm"; val on = u in sel
            Column(Modifier.clip(skinShape(14)).clickable(enabled = yt) { onToggle(u) }.background(if (on) skinAccent().copy(alpha = 0.22f) else Color.Transparent).padding(4.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    Box(Modifier.fillMaxSize()) { QueueThumb(t.artwork, 96, false) }
                    if (yt) Checkbox(checked = on, onCheckedChange = { onToggle(u) }, modifier = Modifier.align(Alignment.TopEnd))
                }
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                Text(if (yt) t.artist else "Teléfono", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
            }
        }
    }
}


/** Copia "artista - título" (o solo el título) al portapapeles. */
fun copyTrackName(ctx: android.content.Context, t: AudioTrackItem) {
    try {
        val n = if (t.artist.isNotBlank() && t.artist != "Teti Play" && t.artist != "YouTube") t.artist + " - " + t.title else t.title
        (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("canción", n))
        android.widget.Toast.makeText(ctx, "Nombre copiado", android.widget.Toast.LENGTH_SHORT).show()
    } catch (e: Throwable) { }
}
