package top.iptv18.streams.core.model

import platform.Foundation.NSString
import platform.Foundation.stringByRemovingPercentEncoding

// Like java.net.URLDecoder: "+" is a space (Foundation leaves it as is).
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun decodeUrlComponent(value: String): String =
    (value.replace('+', ' ') as NSString).stringByRemovingPercentEncoding
        ?: throw IllegalArgumentException("Malformed percent-encoding")
