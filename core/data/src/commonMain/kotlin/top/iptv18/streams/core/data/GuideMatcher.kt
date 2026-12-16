package top.iptv18.streams.core.data


/**
 * Maps XMLTV channel ids to the playlist's guide keys (`epgChannelId`).
 * 1. Direct match on normalised id (case/space/punctuation-insensitive).
 * 2. For playlist channels without a guide id, match the XMLTV display names against channel names
 *    (quality tags like HD/FHD/4K and punctuation ignored). Such matches are reported in [assignedByName]
 *    so the caller can store the XMLTV id on the channel.
 */
class GuideMatcher(channels: List<Row>) {
    data class Row(val channelId: String, val name: String, val epgChannelId: String?)

    private val keysByNormId = HashMap<String, MutableSet<String>>()
    private val unmatchedByName = HashMap<String, MutableList<String>>() // normalised name -> channel ids
    private val resolved = HashMap<String, Set<String>>() // normalised xmltv id -> playlist keys

    /** channelId -> xmltv id assigned by display-name matching. */
    val assignedByName = LinkedHashMap<String, String>()

    init {
        channels.forEach { row ->
            val key = row.epgChannelId?.trim()?.ifEmpty { null }
            if (key != null) {
                keysByNormId.getOrPut(normalizeId(key)) { LinkedHashSet() } += key
            } else {
                normalizeName(row.name).takeIf { it.isNotEmpty() }?.let { unmatchedByName.getOrPut(it) { mutableListOf() } += row.channelId }
            }
        }
    }

    val hasAnyKeys: Boolean get() = keysByNormId.isNotEmpty() || unmatchedByName.isNotEmpty()

    /** Called for each `<channel>`: links unmatched playlist channels by display name. */
    fun onChannel(xmltvId: String, displayNames: List<String>) {
        val norm = normalizeId(xmltvId)
        if (keysByNormId.containsKey(norm)) return
        for (name in displayNames) {
            val ids = unmatchedByName.remove(normalizeName(name)) ?: continue
            ids.forEach { assignedByName[it] = xmltvId }
            keysByNormId.getOrPut(norm) { LinkedHashSet() } += xmltvId
            resolved.remove(norm)
            return
        }
    }

    /** Playlist guide keys that should receive programmes of this XMLTV channel (empty if none). */
    fun keysFor(xmltvChannelId: String): Set<String> {
        val norm = normalizeId(xmltvChannelId)
        return resolved.getOrPut(norm) { keysByNormId[norm]?.toSet() ?: emptySet() }
    }

    val matchedKeyCount: Int get() = keysByNormId.size

    companion object {
        fun normalizeId(id: String): String = id.trim().lowercase()

        private val qualityTags = Regex("""\b(hd|fhd|uhd|sd|4k|hevc|h265|1080p|720p)\b""")
        private val nonAlnum = Regex("""[^a-z0-9]""")
        private val diacritics = Regex("""\p{Mn}+""")

        fun normalizeName(name: String): String {
            val ascii = diacritics.replace(normalizeNfd(name.lowercase()), "")
                .replace("+", "plus") // "Canal+" must not collide with "Canal"
                .replace("&", "and")
            return nonAlnum.replace(qualityTags.replace(ascii, " "), "")
        }
    }
}
