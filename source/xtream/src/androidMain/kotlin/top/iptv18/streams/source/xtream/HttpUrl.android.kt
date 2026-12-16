package top.iptv18.streams.source.xtream

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull as okHttpUrlOrNull

actual typealias HttpUrl = okhttp3.HttpUrl

actual fun String.toHttpUrlOrNull(): HttpUrl? = okHttpUrlOrNull()

internal actual fun formatServerTime(epochMs: Long, timeZoneId: String?): String {
    val zone = timeZoneId?.let { java.util.TimeZone.getTimeZone(it) } ?: java.util.TimeZone.getTimeZone("UTC")
    val format = java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", java.util.Locale.US).apply { timeZone = zone }
    return format.format(java.util.Date(epochMs))
}
