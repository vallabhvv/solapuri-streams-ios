package top.iptv18.streams.core.data

import top.iptv18.streams.source.xtream.XtreamException

/** Problems the user can act on (bad input, unreachable server, wrong password). */
class UserFacingException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A short, user-readable explanation. Never includes URLs (they may contain credentials). */
fun Throwable.userMessage(): String = when (this) {
    is UserFacingException -> message ?: "Something went wrong."
    is XtreamException -> message ?: "The server returned an error."
    else -> platformUserMessage()
}

/** Network/file errors of the platform, else "Something went wrong (<error type>)." */
internal expect fun Throwable.platformUserMessage(): String
