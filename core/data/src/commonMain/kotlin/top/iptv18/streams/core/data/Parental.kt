package top.iptv18.streams.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import top.iptv18.streams.core.database.LockedCategoryEntity
import top.iptv18.streams.core.database.StreamsDatabase
import top.iptv18.streams.core.model.ContentKind

/**
 * PIN hashing: PBKDF2-HMAC-SHA1 (available on every supported API level), 16-byte random salt.
 * Record format: `v1:<iterations>:<salt hex>:<hash hex>`. The PIN itself is never stored.
 */
object PinHasher {
    private const val ITERATIONS = 40_000
    private const val KEY_BITS = 256

    fun isValidPin(pin: String) = pin.length in 4..8 && pin.all { it.isDigit() }

    fun hash(pin: String, salt: ByteArray = secureRandomBytes(16), iterations: Int = ITERATIONS): String =
        "v1:$iterations:${salt.toHex()}:${derive(pin, salt, iterations).toHex()}"

    fun verify(pin: String, record: String): Boolean {
        val parts = record.split(':')
        if (parts.size != 4 || parts[0] != "v1") return false
        val iterations = parts[1].toIntOrNull() ?: return false
        val expected = parts[3].fromHex() ?: return false
        val salt = parts[2].fromHex() ?: return false
        return constantTimeEquals(expected, derive(pin, salt, iterations))
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray = pbkdf2HmacSha1(pin, salt, iterations, KEY_BITS)

    /** Like MessageDigest.isEqual: time does not depend on where the arrays differ. */
    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }
    private fun String.fromHex(): ByteArray? =
        if (length % 2 != 0) null else runCatching { chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.getOrNull()
}

sealed interface PinResult {
    data object Ok : PinResult
    data object Wrong : PinResult
    data object Invalid : PinResult
    data class CoolingDown(val seconds: Int) : PinResult
}

/** Decides when an unlock session ends because the app spent too long in the background. */
class RelockTimer(private val afterMs: Long = RELOCK_AFTER_MS) {
    private var backgroundSince: Long? = null

    fun onBackground(now: Long) {
        if (backgroundSince == null) backgroundSince = now
    }

    /** True when the session must be locked again: the app was in the background for at least [afterMs]. */
    fun onForeground(now: Long): Boolean {
        val since = backgroundSince ?: return false
        backgroundSince = null
        return now - since >= afterMs
    }

    companion object {
        const val RELOCK_AFTER_MS = 5 * 60_000L
    }
}

/**
 * Parental control: optional PIN, locked categories per playlist and an in-memory unlock session.
 * The session ends when the app process ends, when [lock] is called, or after the app has been in the
 * background for [RelockTimer.RELOCK_AFTER_MS]. Without a PIN nothing is hidden.
 */
class ParentalRepository(private val db: StreamsDatabase, private val settings: SettingsRepository) {
    private val relock = RelockTimer()

    fun onAppBackground(now: Long = nowMs()) = relock.onBackground(now)

    fun onAppForeground(now: Long = nowMs()) {
        if (relock.onForeground(now)) lock()
    }

    private val unlockedState = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = unlockedState.asStateFlow()

    val pinSet: Flow<Boolean> = settings.pinRecord.map { it != null }

    /** True when locked categories should be visible (no PIN, or unlocked this session). */
    val includeLocked: Flow<Boolean> = combine(pinSet, unlockedState) { set, unlocked -> !set || unlocked }

    private var failures = 0
    private var cooldownUntil = 0L

    /** Locked categories as "KIND:categoryId" keys. */
    fun lockedKeys(playlistId: Long): Flow<Set<String>> =
        db.lockedCategories().observe(playlistId).map { list -> list.map { "${it.kind}:${it.categoryId}" }.toSet() }

    suspend fun setLocked(playlistId: Long, kind: ContentKind, categoryId: String, locked: Boolean) {
        if (locked) db.lockedCategories().upsert(LockedCategoryEntity(playlistId, kind.name, categoryId))
        else db.lockedCategories().delete(playlistId, kind.name, categoryId)
    }

    suspend fun unlock(pin: String): PinResult {
        val now = nowMs()
        if (now < cooldownUntil) return PinResult.CoolingDown(((cooldownUntil - now) / 1000 + 1).toInt())
        val record = settings.pinRecordNow() ?: run { unlockedState.value = true; return PinResult.Ok }
        return if (PinHasher.verify(pin, record)) {
            failures = 0
            unlockedState.value = true
            PinResult.Ok
        } else {
            failures++
            if (failures >= 5) {
                cooldownUntil = now + 30_000
                failures = 0
            }
            PinResult.Wrong
        }
    }

    fun lock() {
        unlockedState.value = false
    }

    /** Sets or changes the PIN. If a PIN exists, [current] must match. */
    suspend fun setPin(current: String?, newPin: String): PinResult {
        if (!PinHasher.isValidPin(newPin)) return PinResult.Invalid
        val record = settings.pinRecordNow()
        if (record != null && (current == null || !PinHasher.verify(current, record))) return PinResult.Wrong
        settings.setPinRecord(PinHasher.hash(newPin))
        unlockedState.value = false
        return PinResult.Ok
    }

    /** Removes the PIN (and with it all hiding). [current] must match. */
    suspend fun clearPin(current: String): PinResult {
        val record = settings.pinRecordNow() ?: return PinResult.Ok
        if (!PinHasher.verify(current, record)) return PinResult.Wrong
        settings.setPinRecord(null)
        unlockedState.value = false
        return PinResult.Ok
    }
}
