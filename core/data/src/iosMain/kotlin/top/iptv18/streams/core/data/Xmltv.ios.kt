package top.iptv18.streams.core.data

import top.iptv18.streams.source.xmltv.XmltvReader
import top.iptv18.streams.source.xtream.SourceResponse
import top.iptv18.streams.source.xmltv.xmltvReaderOf as readGuide

internal actual fun xmltvReaderOf(response: SourceResponse): XmltvReader = readGuide(response.body)
