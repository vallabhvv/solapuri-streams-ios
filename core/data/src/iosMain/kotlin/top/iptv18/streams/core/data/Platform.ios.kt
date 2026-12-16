@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package top.iptv18.streams.core.data

import co.touchlab.stately.collections.ConcurrentMutableMap
import co.touchlab.stately.collections.ConcurrentMutableSet
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.CC_MD5
import platform.CoreCrypto.CC_MD5_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA1
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSString
import platform.Foundation.NSTimeZone
import platform.Foundation.NSUUID
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneWithName
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

actual fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

internal actual fun <K : Any, V : Any> concurrentMapOf(): MutableMap<K, V> = ConcurrentMutableMap()

internal actual fun <E : Any> concurrentSetOf(): MutableSet<E> = ConcurrentMutableSet()

internal actual fun <K : Any, V : Any> MutableMap<K, V>.getOrPutConcurrent(key: K, create: () -> V): V =
    (this as ConcurrentMutableMap<K, V>).block { it.getOrPut(key, create) }

internal actual fun randomUuid(): String = NSUUID().UUIDString.lowercase()

internal actual fun digestHex(algorithm: String, text: String): String {
    val data = text.encodeToByteArray()
    val out = UByteArray(if (algorithm == "MD5") CC_MD5_DIGEST_LENGTH else CC_SHA256_DIGEST_LENGTH)
    data.usePinned { d ->
        out.usePinned { o ->
            val src = if (data.isEmpty()) null else d.addressOf(0)
            when (algorithm) {
                "MD5" -> @Suppress("DEPRECATION") CC_MD5(src, data.size.convert(), o.addressOf(0))
                "SHA-256" -> CC_SHA256(src, data.size.convert(), o.addressOf(0))
                else -> throw IllegalArgumentException("Unsupported digest $algorithm")
            }
        }
    }
    return out.asByteArray().toHex()
}

internal actual fun pbkdf2HmacSha1(password: String, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
    val out = UByteArray(keyBits / 8)
    val saltU = salt.asUByteArray()
    val status = saltU.usePinned { s ->
        out.usePinned { o ->
            CCKeyDerivationPBKDF(
                kCCPBKDF2, password, password.encodeToByteArray().size.convert(),
                if (salt.isEmpty()) null else s.addressOf(0), salt.size.convert(),
                kCCPRFHmacAlgSHA1, iterations.convert(), o.addressOf(0), out.size.convert(),
            )
        }
    }
    check(status == 0) { "PBKDF2 failed ($status)" }
    return out.asByteArray()
}

internal actual fun secureRandomBytes(count: Int): ByteArray {
    val out = ByteArray(count)
    if (count == 0) return out
    val status = out.usePinned { SecRandomCopyBytes(kSecRandomDefault, count.convert(), it.addressOf(0)) }
    check(status == 0) { "Secure random failed ($status)" }
    return out
}

@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun normalizeNfd(text: String): String = (text as NSString).decomposedStringWithCanonicalMapping

internal actual fun defaultTimeZoneId(): String = NSTimeZone.localTimeZone.name

internal actual fun timeZoneOffsetMs(id: String?, epochMs: Long): Int? {
    val zone = if (id == null) NSTimeZone.localTimeZone else NSTimeZone.timeZoneWithName(id)?.takeIf { it.name == id } ?: return null
    return (zone.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)) * 1000).toInt()
}

internal actual fun parseDateTime(text: String, pattern: String, zoneId: String?): Long? {
    val formatter = NSDateFormatter()
    formatter.locale = NSLocale(localeIdentifier = "en_US_POSIX")
    formatter.dateFormat = pattern
    formatter.timeZone = zoneId?.let { NSTimeZone.timeZoneWithName(it) } ?: NSTimeZone.localTimeZone
    return formatter.dateFromString(text)?.let { (it.timeIntervalSince1970 * 1000).toLong() }
}
