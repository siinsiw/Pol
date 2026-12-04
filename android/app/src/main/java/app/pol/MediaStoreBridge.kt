package app.pol

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Size
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * Local file & MediaStore bridge:
 *  - Lists recent phone photos & screenshots with crisp JPEG thumbnails.
 *  - Saves incoming files from the PC into Downloads/Pol (and Pictures/Pol for images) using scoped MediaStore.
 *  - Resolves metadata & streams outgoing Android content URIs in 256 KB chunks with SHA-256 verification.
 */
object MediaStoreBridge {

    const val CHUNK_SIZE = 256 * 1024

    fun hasPhotoPermission(ctx: Context): Boolean = if (Build.VERSION.SDK_INT >= 33) {
        SmsStore.has(ctx, Manifest.permission.READ_MEDIA_IMAGES)
    } else {
        SmsStore.has(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** Latest images & screenshots on the phone, newest first. */
    fun photos(ctx: Context, limit: Int, offset: Int): JSONObject {
        val items = JSONArray()
        if (!hasPhotoPermission(ctx)) return JSONObject().put("items", items).put("more", false)
        val cols = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.MIME_TYPE,
        )
        var more = false
        try {
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                cols,
                null,
                null,
                MediaStore.Images.Media.DATE_MODIFIED + " DESC",
            )?.use { c ->
                if (offset > 0 && !c.move(offset)) return JSONObject().put("items", items).put("more", false)
                while (c.moveToNext()) {
                    if (items.length() >= limit) {
                        more = true
                        break
                    }
                    items.put(
                        JSONObject()
                            .put("id", c.getLong(0))
                            .put("name", c.getString(1) ?: "photo.jpg")
                            .put("size", c.getLong(2))
                            .put("date", c.getLong(3) * 1000L)
                            .put("w", c.getInt(4))
                            .put("h", c.getInt(5))
                            .put("mime", c.getString(6) ?: "image/jpeg")
                    )
                }
            }
        } catch (_: Exception) {
        }
        return JSONObject().put("items", items).put("more", more)
    }

    /** Crisp ~280px JPEG thumbnail encoded as Base64. */
    fun thumbnail(ctx: Context, id: Long): String? {
        if (!hasPhotoPermission(ctx)) return null
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
        var bmp: Bitmap? = null
        return try {
            bmp = if (Build.VERSION.SDK_INT >= 29) {
                ctx.contentResolver.loadThumbnail(uri, Size(280, 280), null)
            } else {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                val sample = (maxDim / 280).coerceAtLeast(1)
                ctx.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            }
            bmp ?: return null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        } finally {
            bmp?.recycle()
        }
    }

    fun photoUri(id: Long): Uri =
        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

    fun latestPhotoId(ctx: Context): Long {
        if (!hasPhotoPermission(ctx)) return 0L
        return try {
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                null,
                null,
                MediaStore.Images.Media._ID + " DESC",
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    /** Returns newly added image (id, uri) pairs strictly newer than `afterId`, excluding Pol's own incoming folder. */
    fun newPhotosSince(ctx: Context, afterId: Long): List<Pair<Long, Uri>> {
        val out = ArrayList<Pair<Long, Uri>>()
        if (!hasPhotoPermission(ctx) || afterId <= 0L) return out
        val cols = if (Build.VERSION.SDK_INT >= 29) {
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.IS_PENDING)
        } else {
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATA)
        }
        try {
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                cols,
                "${MediaStore.Images.Media._ID}>?",
                arrayOf(afterId.toString()),
                MediaStore.Images.Media._ID + " ASC",
            )?.use { c ->
                while (c.moveToNext() && out.size < 10) {
                    val id = c.getLong(0)
                    val path = c.getString(1) ?: ""
                    if (Build.VERSION.SDK_INT >= 29 && c.getInt(2) != 0) continue
                    // Never echo-sync images that arrived from the PC into Pictures/Pol
                    if (path.contains("/Pol", ignoreCase = true) || path.endsWith("Pol/")) continue
                    out.add(id to photoUri(id))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun queryMeta(ctx: Context, uri: Uri): Triple<String, Long, String> {
        var name = "file"
        var size = 0L
        val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)?.takeIf { it.isNotBlank() } ?: name
                    size = c.getLong(1)
                }
            }
        } catch (_: Exception) {
        }
        return Triple(name, size, mime)
    }

    class IncomingSink(
        val name: String,
        val mime: String,
        val purpose: String,
        val output: OutputStream,
        val sha: MessageDigest,
        val uri: Uri?,
        val file: File?,
    ) {
        fun finish(ctx: Context, ok: Boolean) {
            try {
                output.flush()
                output.close()
            } catch (_: Exception) {
            }
            if (Build.VERSION.SDK_INT >= 29 && uri != null) {
                try {
                    if (ok) {
                        val cv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        ctx.contentResolver.update(uri, cv, null, null)
                    } else {
                        ctx.contentResolver.delete(uri, null, null)
                    }
                } catch (_: Exception) {
                }
            } else if (file != null) {
                if (!ok) {
                    file.delete()
                } else {
                    MediaScannerConnection.scanFile(ctx, arrayOf(file.absolutePath), arrayOf(mime), null)
                }
            }
        }
    }

    /** Creates a scoped output file in Downloads/Pol (or Pictures/Pol for images on API 29+). */
    fun openDownloadSink(ctx: Context, rawName: String, mime: String, purpose: String = "file"): IncomingSink? {
        val safeName = rawName.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_").ifBlank { "file" }
        val safeMime = mime.ifBlank { "application/octet-stream" }
        val sha = MessageDigest.getInstance("SHA-256")

        if (Build.VERSION.SDK_INT >= 29) {
            val isImage = safeMime.startsWith("image/")
            val collection = if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val relDir = if (isImage) "${Environment.DIRECTORY_PICTURES}/Pol"
            else "${Environment.DIRECTORY_DOWNLOADS}/Pol"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, safeMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(collection, values) ?: return null
            val os = ctx.contentResolver.openOutputStream(uri) ?: run {
                ctx.contentResolver.delete(uri, null, null)
                return null
            }
            return IncomingSink(safeName, safeMime, purpose, os, sha, uri, null)
        }

        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Pol").apply { mkdirs() }
        var target = File(dir, safeName)
        var i = 1
        while (target.exists()) {
            val dot = safeName.lastIndexOf('.')
            val alt = if (dot > 0) "${safeName.substring(0, dot)} ($i)${safeName.substring(dot)}" else "$safeName ($i)"
            target = File(dir, alt)
            i++
        }
        return IncomingSink(target.name, safeMime, purpose, FileOutputStream(target), sha, null, target)
    }

    fun shaHex(md: MessageDigest): String = md.digest().joinToString("") { "%02x".format(it) }
}
