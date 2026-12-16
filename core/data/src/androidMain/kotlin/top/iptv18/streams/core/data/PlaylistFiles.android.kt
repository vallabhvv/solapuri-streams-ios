package top.iptv18.streams.core.data

import android.content.Context
import java.io.File
import java.util.UUID

actual typealias PickedFile = android.net.Uri

/** M3U files the user picked, copied to files/playlists/<uuid>.m3u (as the app always did). */
class AndroidPlaylistFiles(private val context: Context) : PlaylistFiles {
    override fun import(picked: PickedFile): String {
        val dir = File(context.filesDir, "playlists").apply { mkdirs() }
        val target = File(dir, "${UUID.randomUUID()}.m3u")
        context.contentResolver.openInputStream(picked)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw UserFacingException("The playlist file could not be opened.")
        if (target.length() == 0L) {
            target.delete()
            throw UserFacingException("The playlist file is empty.")
        }
        return target.absolutePath
    }

    override fun open(path: String): TextLines = File(path).bufferedReader().let { TextLines(it::readLine, it::close) }

    override fun delete(path: String) {
        File(path).delete()
    }
}