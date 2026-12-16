package top.iptv18.streams.feature.catalog

import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal actual fun formatCount(n: Int): String = String.format(Locale.getDefault(), "%,d", n)

internal actual fun formatDate(epochMs: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))

internal actual fun formatDateTime(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

internal actual fun formatTime(epochMs: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))

internal actual fun formatDecimal(value: Double, digits: Int, deviceLocale: Boolean): String =
    String.format(if (deviceLocale) Locale.getDefault() else Locale.US, "%.${digits}f", value)

/** Opens [url] in the device's browser; shows a short message if no browser app is installed. */
fun openWebsite(context: android.content.Context, url: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
        if (context !is android.app.Activity) addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(context, "No browser app found to open $url", android.widget.Toast.LENGTH_LONG).show()
    }
}
