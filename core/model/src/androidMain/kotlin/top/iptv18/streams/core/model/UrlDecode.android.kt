package top.iptv18.streams.core.model

internal actual fun decodeUrlComponent(value: String): String = java.net.URLDecoder.decode(value, "UTF-8")
