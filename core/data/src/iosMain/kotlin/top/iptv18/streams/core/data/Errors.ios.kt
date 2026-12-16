package top.iptv18.streams.core.data

// shortcut: one message for every network failure; split by NSURLError code (no host, TLS) when the iOS transport reports it.
internal actual fun Throwable.platformUserMessage(): String = when (this) {
    is okio.IOException -> "Network error. Check the server address and your connection."
    else -> "Something went wrong (${this::class.simpleName})."
}
