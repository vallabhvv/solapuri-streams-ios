package top.iptv18.streams.core.data

import android.util.Xml
import top.iptv18.streams.source.xmltv.XmltvReader
import top.iptv18.streams.source.xtream.SourceResponse

internal actual fun xmltvReaderOf(response: SourceResponse): XmltvReader = XmltvReader(response.body.inputStream(), Xml.newPullParser())
