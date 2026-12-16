package top.iptv18.streams.core.data

actual abstract class PickedFile {
    actual abstract override fun toString(): String
}

/** A file picked in the Files app (path of the security-scoped URL). */
class IosPickedFile(val path: String) : PickedFile() {
    override fun toString(): String = path
}
