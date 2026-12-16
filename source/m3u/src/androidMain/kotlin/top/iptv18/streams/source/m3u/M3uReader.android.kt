package top.iptv18.streams.source.m3u

import java.io.BufferedReader
import java.io.Reader

/** [M3uReader] over a character stream (line breaks: \n, \r\n or \r). */
fun M3uReader(reader: Reader): M3uReader =
    (reader as? BufferedReader ?: BufferedReader(reader, 64 * 1024)).let { buffered -> M3uReader(buffered::readLine) }
