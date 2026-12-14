@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.audiophile.ldacplayer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs

val libViewNames = listOf("Lista", "Compacta", "Cuadrícula", "Cartelera", "3D") + libViewNames2
val libViewIcons = listOf(Icons.Rounded.ViewList, Icons.Rounded.ViewHeadline, Icons.Rounded.GridView, Icons.Rounded.ViewCarousel, Icons.Rounded.ViewInAr) + libViewIcons2

@Composable
fun ArtBox(t: AudioTrackItem, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = skinShape(16)) {
    val img = remember(t.artwork) { t.artwork?.let { try { it.asImageBitmap() } catch (e: Throwable) { null } } }
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Rounded.MusicNote, null, tint = skinAccent().copy(alpha = 0.85f), modifier = Modifier.fillMaxSize(0.45f))
    }
}

/** Vista de toda la biblioteca segun el estilo elegido. view: 1 compacta, 2 cuadricula, 3 cartelera, 4 3D. */
@Composable
fun LibraryStyled(view: Int, shown: List<AudioTrackItem>, currentUri: String?, favs: Set<String>, onFav: (String) -> Unit, onPlay: (Int) -> Unit) {
    val acc = skinAccent()
    if (view >= 5) { LibraryWheelViews(view, shown, currentUri, favs, onFav, onPlay); return }
    when (view) {
        1 -> LazyColumn(verticalArrangement = Arrangement.spacedBy(1.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(shown, key = { it.uri.toString() }) { t ->
                val cur = t.uri.toString() == currentUri
                Row(Modifier.fillMaxWidth().clip(skinShape(10)).background(if (cur) acc.copy(alpha = 0.16f) else Color.Transparent).clickable { onPlay(shown.indexOf(t)) }.padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtBox(t, Modifier.size(34.dp), skinShape(8)); Spacer(Modifier.width(10.dp))
                    Text(t.title, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (cur) FontWeight.Bold else FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
                    Text("  " + t.artist, Modifier.weight(0.7f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Spacer(Modifier.weight(0.01f))
                    if (t.uri.toString() in favs) Icon(Icons.Rounded.Favorite, null, tint = acc, modifier = Modifier.size(16.dp))
                }
            }
        }
        2 -> LazyVerticalGrid(columns = GridCells.Adaptive(112.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(shown, key = { it.uri.toString() }) { t ->
                val cur = t.uri.toString() == currentUri
                Column(Modifier.clip(skinShape(14)).clickable { onPlay(shown.indexOf(t)) }) {
                    Box {
                        ArtBox(t, Modifier.fillMaxWidth().aspectRatio(1f))
                        if (cur) Icon(Icons.Rounded.GraphicEq, null, tint = acc, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(22.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(3.dp))
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f)).clickable { onFav(t.uri.toString()) }, contentAlignment = Alignment.Center) {
                            val f = t.uri.toString() in favs
                            Icon(if (f) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorita", tint = if (f) acc else Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (cur) FontWeight.Bold else FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp), color = if (cur) acc else MaterialTheme.colorScheme.onSurface)
                    Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        }
        else -> if (shown.isEmpty()) Text("Nada que mostrar", Modifier.padding(16.dp)) else {
            val is3d = view == 4
            val start = remember(shown.size) { shown.indexOfFirst { it.uri.toString() == currentUri }.coerceAtLeast(0) }
            val pager = rememberPagerState(initialPage = start.coerceIn(0, shown.size - 1), pageCount = { shown.size })
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val cardW = (maxWidth * if (is3d) 0.58f else 0.62f).coerceAtMost(300.dp)
                val pad = (maxWidth - cardW) / 2
                val dens = LocalDensity.current
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalPager(
                        state = pager, pageSize = androidx.compose.foundation.pager.PageSize.Fixed(cardW), contentPadding = PaddingValues(horizontal = pad),
                        pageSpacing = if (is3d) (-cardW * 0.18f) else 12.dp,
                        flingBehavior = PagerDefaults.flingBehavior(pager, pagerSnapDistance = PagerSnapDistance.atMost(6)),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { page ->
                        val t = shown[page]
                        val off = (pager.currentPage - page) + pager.currentPageOffsetFraction   // 0 = centrada
                        val d = abs(off).coerceAtMost(2f)
                        Column(
                            Modifier.width(cardW).graphicsLayer {
                                if (is3d) {
                                    rotationY = (off * 48f).coerceIn(-70f, 70f); cameraDistance = 14f * dens.density
                                    val sc = 1f - 0.16f * d.coerceAtMost(1.5f); scaleX = sc; scaleY = sc
                                    alpha = 1f - 0.3f * d.coerceAtMost(2f)
                                } else {
                                    val sc = 1f - 0.12f * d.coerceAtMost(1f); scaleX = sc; scaleY = sc; alpha = 1f - 0.35f * d.coerceAtMost(1f)
                                }
                            }.clickable { if (pager.currentPage == page) onPlay(page) else { } },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ArtBox(t, Modifier.fillMaxWidth().aspectRatio(1f), skinShape(if (is3d) 22 else 18))
                        }
                    }
                    val t = shown[pager.currentPage.coerceIn(0, shown.size - 1)]
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(t.artist + " • " + t.album, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val f = t.uri.toString() in favs
                            FilledTonalIconButton(onClick = { onFav(t.uri.toString()) }) { Icon(if (f) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorita", tint = if (f) acc else LocalContentColor.current) }
                            Button(onClick = { onPlay(pager.currentPage) }) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Reproducir") }
                        }
                        Text("${pager.currentPage + 1} de ${shown.size} · desliza para explorar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}
