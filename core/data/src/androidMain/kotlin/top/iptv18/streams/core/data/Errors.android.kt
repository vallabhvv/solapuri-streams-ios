package top.iptv18.streams.core.data

import java.io.FileNotFoundException
import java.io.IOException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal actual fun Throwable.platformUserMessage(): String = when (this) {
    is UnknownHostException -> "Server not found. Check the address."
    is SSLException -> "Secure connection failed. Try http:// instead of https://, or check the address."
    is FileNotFoundException -> "The playlist file could not be opened."
    is IOException -> "Network error. Check the server address and your connection."
    else -> "Something went wrong (${javaClass.simpleName})."
}
