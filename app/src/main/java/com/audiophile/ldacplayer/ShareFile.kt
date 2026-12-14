package com.audiophile.ldacplayer

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Comparte el archivo de audio de una pista con la hoja de compartir de Android (FileProvider, sin permisos de red). */
object ShareFile {
    fun safeName(name: String, mime: String?): String {
        var n = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trim('.')
        if (n.isEmpty()) n = "audio"
        if (n.length > 120) n = n.take(120)
        if (!n.contains('.')) {
            val ext = mime?.let { try { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } catch (t: Throwable) { null } }
            if (!ext.isNullOrEmpty()) n += ".$ext"
        }
        return n
    }

    fun mimeFor(ctx: Context, uri: Uri, fileName: String): String {
        val fromRes = try { ctx.contentResolver.getType(uri) } catch (t: Throwable) { null }
        if (fromRes != null && fromRes.startsWith("audio/")) return fromRes
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val fromExt = if (ext.isNotEmpty()) try { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) } catch (t: Throwable) { null } else null
        return fromExt ?: "audio/*"
    }

    fun share(ctx: Context, t: AudioTrackItem) {
        val main = Handler(Looper.getMainLooper())
        Toast.makeText(ctx, "Preparando el archivo...", Toast.LENGTH_SHORT).show()
        Thread {
            var out: Uri? = null
            var mime = "audio/*"
            try {
                val rawName = t.fileName.ifBlank { t.title }
                mime = mimeFor(ctx, t.uri, rawName)
                val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                dir.listFiles()?.forEach { try { it.delete() } catch (e: Throwable) { } }
                val f = File(dir, safeName(rawName, mime))
                ctx.contentResolver.openInputStream(t.uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                out = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)
            } catch (e: Throwable) {
            }
            main.post {
                val uri = out
                if (uri == null) { Toast.makeText(ctx, "No se pudo preparar el archivo", Toast.LENGTH_LONG).show(); return@post }
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, t.title)
                    clipData = ClipData.newRawUri(t.title, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try { ctx.startActivity(Intent.createChooser(i, "Compartir " + t.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: Throwable) { Toast.makeText(ctx, "No hay app para compartir", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }
}
