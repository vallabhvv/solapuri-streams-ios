package top.iptv18.streams.core.data.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * Saved videos go to the shared Download folder: `Download/Solapuri/<folder>/`, visible in the Files app and kept
 * when the app is uninstalled. Android 10+ uses MediaStore (no storage permission); older versions write the file
 * directly (needs the storage permission, asked for by the app).
 */
class MediaStorage(private val context: Context) {

    /** Creates an empty file; returns its address (content:// or file://) and the file name actually used. */
    fun create(folder: String, fileName: String, mime: String): Pair<Uri, String> {
        val relative = "${Environment.DIRECTORY_DOWNLOADS}/$ROOT/$folder"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "$relative/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create a file in Download/$ROOT/$folder.")
            val name = context.contentResolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: fileName
            uri to name
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "$ROOT/$folder").apply { mkdirs() }
            var file = File(dir, fileName)
            var n = 1
            while (file.exists()) file = File(dir, fileName.substringBeforeLast('.') + " ($n)." + fileName.substringAfterLast('.', "ts")).also { n++ }
            file.createNewFile()
            Uri.fromFile(file) to file.name
        }
    }

    /** Opens the file for writing; [append] continues an interrupted download. */
    fun open(uri: Uri, append: Boolean): OutputStream =
        if (uri.scheme == "file") {
            FileOutputStream(File(requireNotNull(uri.path)), append)
        } else {
            context.contentResolver.openOutputStream(uri, if (append) "wa" else "wt")
                ?: throw IllegalStateException("Could not open the file for writing.")
        }

    /** Size of what is already saved (to resume a download). */
    fun size(uri: Uri): Long = runCatching {
        if (uri.scheme == "file") File(requireNotNull(uri.path)).length()
        else context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
    }.getOrDefault(0L)

    /** Makes the finished file visible to other apps (gallery, file manager). */
    fun publish(uri: Uri) {
        if (uri.scheme == "file") {
            MediaScannerConnection.scanFile(context, arrayOf(uri.path), null, null)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null) }
        }
    }

    fun delete(uri: Uri) {
        runCatching {
            if (uri.scheme == "file") File(requireNotNull(uri.path)).delete() else context.contentResolver.delete(uri, null, null)
        }
    }

    /** Saves a small text file (backups) to Download/Solapuri/[folder]; returns the file name used. */
    fun writeText(folder: String, fileName: String, mime: String, text: String): String {
        val (uri, name) = create(folder, fileName, mime)
        open(uri, append = false).use { it.write(text.toByteArray()) }
        publish(uri)
        return name
    }

    /** The newest file in Download/Solapuri/[folder] whose name ends with [suffix] (one this app saved), or null. */
    fun newest(folder: String, suffix: String): Uri? {
        val relative = "${Environment.DIRECTORY_DOWNLOADS}/$ROOT/$folder"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf("$relative%"),
                "${MediaStore.Downloads.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1)?.endsWith(suffix, ignoreCase = true) == true) {
                        return android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                    }
                }
                null
            }
        } else {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "$ROOT/$folder")
                .listFiles { f -> f.name.endsWith(suffix, ignoreCase = true) }
                ?.maxByOrNull { it.lastModified() }
                ?.let { Uri.fromFile(it) }
        }
    }

    fun readText(uri: Uri): String =
        (if (uri.scheme == "file") File(requireNotNull(uri.path)).inputStream() else context.contentResolver.openInputStream(uri))
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IllegalStateException("Could not read the file.")

    companion object {
        const val ROOT = "Solapuri"
        const val BACKUP = "Backup"
        const val MOVIES = "Movie"
        const val SERIES = "Series"
        const val CATCH_UP = "Catch-Up"
        const val RECORDINGS = "Recordings"

        /** Removes characters that file systems do not allow. */
        fun safeName(text: String): String =
            text.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(120).ifEmpty { "Video" }

        fun mimeFor(extension: String): String = when (extension.lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            else -> "video/mp2t"
        }
    }
}
