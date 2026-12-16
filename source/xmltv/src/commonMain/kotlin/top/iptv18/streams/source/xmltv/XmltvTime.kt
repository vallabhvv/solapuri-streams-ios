package top.iptv18.streams.source.xmltv

/**
 * XMLTV timestamps: `YYYYMMDDhhmmss +hhmm` (offset optional, UTC if absent). Shorter forms
 * (`YYYYMMDDhhmm`, `YYYYMMDDhh`, `YYYYMMDD`) are accepted. Returns epoch milliseconds or null.
 */
object XmltvTime {

    fun parse(value: String?): Long? {
        val text = value?.trim() ?: return null
        if (text.length < 8) return null
        val digits = text.takeWhile { it.isDigit() }
        if (digits.length < 8) return null
        val rest = text.substring(digits.length).trim()

        fun part(from: Int, len: Int, default: Int): Int =
            if (digits.length >= from + len) digits.substring(from, from + len).toInt() else default

        // UTC fields; out-of-range values roll over like a lenient java.util.Calendar did.
        val month0 = part(4, 2, 1) - 1
        val days = daysToFirstOfMonth(part(0, 4, 1970) + month0.floorDiv(12), month0.mod(12) + 1) + part(6, 2, 1) - 1
        var millis = days * 86_400_000L + part(8, 2, 0) * 3_600_000L + part(10, 2, 0) * 60_000L + part(12, 2, 0) * 1_000L
        val offset = parseOffset(rest) ?: return if (rest.isEmpty() || rest.equals("Z", true) || rest.equals("UTC", true) || rest.equals("GMT", true)) millis else null
        millis -= offset
        return millis
    }

    /** Days from 1970-01-01 to the 1st of [month] (1-12) of [year], Gregorian calendar (H. Hinnant's days_from_civil). */
    private fun daysToFirstOfMonth(year: Int, month: Int): Long {
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097L + dayOfEra - 719_468
    }

    /** "+0100" / "-0530" / "+01:00" → offset in ms; null if absent or malformed. */
    private fun parseOffset(text: String): Long? {
        if (text.isEmpty()) return null
        val sign = when (text[0]) {
            '+' -> 1
            '-' -> -1
            else -> return null
        }
        val digits = text.substring(1).replace(":", "")
        if (digits.length != 4 || !digits.all { it.isDigit() }) return null
        val hours = digits.substring(0, 2).toInt()
        val minutes = digits.substring(2, 4).toInt()
        return sign * (hours * 3_600_000L + minutes * 60_000L)
    }
}