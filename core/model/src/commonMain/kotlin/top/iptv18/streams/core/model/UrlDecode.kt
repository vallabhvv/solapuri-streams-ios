package top.iptv18.streams.core.model

/** Percent-decodes [value] as UTF-8 ("+" is decoded to a space); throws IllegalArgumentException when it is malformed. */
internal expect fun decodeUrlComponent(value: String): String
