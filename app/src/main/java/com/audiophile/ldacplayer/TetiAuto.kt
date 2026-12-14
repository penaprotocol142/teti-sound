package com.audiophile.ldacplayer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Arbol de biblioteca para Android Auto y otros controladores. Solo lectura de lo que ya hay en el telefono; sin red. */
class TetiLibraryCallback(private val ctx: Context) : MediaLibraryService.MediaLibrarySession.Callback {
    private val prefs get() = ctx.getSharedPreferences("pulseldac_ultra_prefs", 0)
    var currentQueue: () -> List<MediaItem> = { emptyList() }

    private fun folder(id: String, title: String): MediaItem = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()

    private fun trackItem(ctxId: String, uri: String, title: String?, artist: String?, art: Uri?): MediaItem =
        MediaItem.Builder().setMediaId("$ctxId|$uri").setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setArtworkUri(art).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()).build()

    private class Row(val uri: String, val title: String?, val artist: String?, val art: Uri?, val dir: String)

    private fun scan(): List<Row> {
        val out = ArrayList<Row>()
        try {
            val proj = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.RELATIVE_PATH)
            ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")?.use { c ->
                while (c.moveToNext() && out.size < 3000) {
                    val id = c.getLong(0)
                    out.add(Row(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString(), c.getString(1), c.getString(2),
                        Uri.parse("content://media/external/audio/albumart/" + c.getLong(3)), (c.getString(4) ?: "").trimEnd('/')))
                }
            }
        } catch (t: Throwable) { AppLog.e("Auto.scan", t) }
        return out
    }

    private fun byUri(uriStr: String, rows: Map<String, Row>): Row? = rows[uriStr] ?: try {
        val u = Uri.parse(uriStr)
        var name: String? = null
        ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) }
        Row(uriStr, name?.substringBeforeLast('.') ?: uriStr.substringAfterLast('/'), null, null, "")
    } catch (t: Throwable) { null }

    private fun children(parent: String): List<MediaItem> {
        try { Playlists.load(prefs); PlayStats.load(prefs) } catch (t: Throwable) { }
        val rows = scan(); val map = rows.associateBy { it.uri }
        fun list(id: String, uris: List<String>) = uris.mapNotNull { byUri(it, map) }.take(300).map { trackItem(id, it.uri, it.title, it.artist, it.art) }
        return when {
            parent == "root" -> listOf(folder("now", "Reproduciendo"), folder("lists", "Listas"), folder("favs", "Favoritas"), folder("top", "Más escuchadas"), folder("dirs", "Carpetas"))
            parent == "now" -> currentQueue()
            parent == "lists" -> Playlists.lists.keys.map { folder("list:$it", it) }
            parent.startsWith("list:") -> list(parent, Playlists.lists[parent.removePrefix("list:")] ?: emptyList())
            parent == "favs" -> list(parent, (prefs.getStringSet("fav_uris", emptySet()) ?: emptySet()).toList())
            parent == "top" -> list(parent, PlayStats.counts.entries.sortedByDescending { it.value.first }.take(50).map { it.key })
            parent == "dirs" -> rows.map { it.dir }.filter { it.isNotBlank() }.distinct().sorted().map { folder("dir:$it", it.substringAfterLast('/').ifBlank { it }) } +
                Extras.folders(prefs).mapIndexed { i, f -> folder("saf:$i", try { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(f)).substringAfterLast(':').substringAfterLast('/').ifBlank { "Carpeta extra" } } catch (t: Throwable) { "Carpeta extra " + (i + 1) }) }
            parent.startsWith("saf:") -> { val f = Extras.folders(prefs).getOrNull(parent.removePrefix("saf:").toIntOrNull() ?: -1); if (f == null) emptyList() else Extras.scan(ctx, Uri.parse(f)).take(500).map { trackItem(parent, it.uri.toString(), it.title, null, null) } }
            parent.startsWith("dir:") -> { val d = parent.removePrefix("dir:"); rows.filter { it.dir == d }.map { trackItem(parent, it.uri, it.title, it.artist, it.art) } }
            else -> emptyList()
        }
    }

    override fun onGetLibraryRoot(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Teti Sound"), params))

    override fun onGetChildren(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.immediateFuture(try { LibraryResult.ofItemList(ImmutableList.copyOf(children(parentId)), params) } catch (t: Throwable) { LibraryResult.ofItemList(ImmutableList.of(), params) })

    override fun onGetItem(session: MediaLibraryService.MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
        val it = if (mediaId.contains('|')) trackItem(mediaId.substringBefore('|'), mediaId.substringAfter('|'), mediaId.substringAfterLast('/'), null, null) else folder(mediaId, mediaId)
        return Futures.immediateFuture(LibraryResult.ofItem(it, null))
    }

    /** Al elegir una pista dentro de una lista, se pone en cola toda esa lista desde esa pista. */
    override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        try {
            val first = mediaItems.firstOrNull()
            if (mediaItems.size == 1 && first != null && first.mediaId.contains('|')) {
                val parent = first.mediaId.substringBefore('|')
                if (parent != "now") {
                    val all = children(parent).filter { it.mediaMetadata.isPlayable == true }
                    val i = all.indexOfFirst { it.mediaId == first.mediaId }
                    if (i >= 0) return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(all.map { resolved(it) }, i, startPositionMs))
                }
            }
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems.map { resolved(it) }, startIndex, startPositionMs))
        } catch (t: Throwable) { return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs) }
    }

    override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
        Futures.immediateFuture(mediaItems.map { resolved(it) }.toMutableList())

    private fun resolved(it: MediaItem): MediaItem {
        if (it.localConfiguration != null) return it
        val uri = it.mediaId.substringAfter('|')
        return it.buildUpon().setUri(uri).build()
    }
}
