package top.iptv18.streams.feature.catalog

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSDateFormatterStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970

internal actual fun formatCount(n: Int): String = NSNumberFormatter().apply {
    numberStyle = NSNumberFormatterDecimalStyle
    locale = NSLocale.currentLocale
    usesGroupingSeparator = true
}.stringFromNumber(NSNumber(int = n)) ?: n.toString()

private fun dateText(epochMs: Long, date: NSDateFormatterStyle, time: NSDateFormatterStyle): String = NSDateFormatter().apply {
    dateStyle = date
    timeStyle = time
    locale = NSLocale.currentLocale
}.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))

internal actual fun formatDate(epochMs: Long): String = dateText(epochMs, NSDateFormatterMediumStyle, NSDateFormatterNoStyle)

internal actual fun formatDateTime(epochMs: Long): String = dateText(epochMs, NSDateFormatterMediumStyle, NSDateFormatterShortStyle)

internal actual fun formatTime(epochMs: Long): String = dateText(epochMs, NSDateFormatterNoStyle, NSDateFormatterShortStyle)

internal actual fun formatDecimal(value: Double, digits: Int, deviceLocale: Boolean): String = NSNumberFormatter().apply {
    numberStyle = NSNumberFormatterDecimalStyle
    locale = if (deviceLocale) NSLocale.currentLocale else NSLocale(localeIdentifier = "en_US_POSIX")
    usesGroupingSeparator = false
    minimumFractionDigits = digits.toULong()
    maximumFractionDigits = digits.toULong()
}.stringFromNumber(NSNumber(double = value)) ?: value.toString()