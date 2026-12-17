@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package top.iptv18.streams.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSLog
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy

/** Library/Application Support: the app's private, backed-up storage. */
internal fun appSupportDir(): String =
    NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String

/** A preferences file (the iOS counterpart of Android's "settings"/"options" DataStore files). */
internal fun preferencesStore(path: String): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(produceFile = { path.toPath().also { FileSystem.SYSTEM.createDirectories(it.parent!!) } })

/**
 * Secrets in the iOS Keychain (this device only, readable after the first unlock), like Android's non-exportable
 * Keystore key. The database keeps only `kc1:<id>`. If the item is gone, decrypt fails and the user re-enters it.
 */
class KeychainCredentialVault(private val service: String = "solapuristreams.credentials") : CredentialVault {
    override fun encrypt(plain: String): String {
        val id = randomUuid()
        val bytes = plain.encodeToByteArray()
        val data = memScoped { NSData.create(bytes = allocArrayOf(bytes), length = bytes.size.toULong()) }
        val dataRef = CFBridgingRetain(data)
        val status = try {
            withQuery(id, kSecValueData to dataRef, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly) { SecItemAdd(it, null) }
        } finally {
            CFRelease(dataRef)
        }
        if (status != errSecSuccess) NSLog("Keychain add failed: $status")
        if (status != errSecSuccess) throw UserFacingException("The password could not be stored securely on this device (Keychain error $status).")
        return PREFIX + id
    }

    override fun decrypt(sealed: String): String {
        require(sealed.startsWith(PREFIX)) { "Not a keychain reference" }
        val data = memScoped {
            val out = alloc<CFTypeRefVar>()
            val status = withQuery(sealed.removePrefix(PREFIX), kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne) {
                SecItemCopyMatching(it, out.ptr)
            }
            if (status != errSecSuccess) NSLog("Keychain read failed: $status")
            if (status != errSecSuccess) throw UserFacingException("The saved password could not be read (Keychain error $status). Enter it again in the playlist settings.")
            CFBridgingRelease(out.value) as NSData
        }
        val bytes = ByteArray(data.length.toInt())
        if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return bytes.decodeToString()
    }

    /**
     * Generic-password query for [account] plus [extra] entries, built with CoreFoundation itself: values must reach the
     * Keychain as Apple's own constants (a Kotlin-bridged true is not kCFBooleanTrue and gives errSecParam, -50).
     */
    private fun withQuery(account: String, vararg extra: Pair<CFStringRef?, CFTypeRef?>, call: (CFDictionaryRef?) -> Int): Int {
        val dict = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val serviceRef = CFBridgingRetain(service)
        val accountRef = CFBridgingRetain(account)
        try {
            CFDictionaryAddValue(dict, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(dict, kSecAttrService, serviceRef)
            CFDictionaryAddValue(dict, kSecAttrAccount, accountRef)
            extra.forEach { (k, v) -> CFDictionaryAddValue(dict, k, v) }
            return call(dict)
        } finally {
            CFRelease(serviceRef)
            CFRelease(accountRef)
            CFRelease(dict)
        }
    }

    private companion object {
        const val PREFIX = "kc1:"
    }
}

/** M3U files the user picked in the Files app, copied to Application Support/playlists/<uuid>.m3u. */
class IosPlaylistFiles(private val dir: String = appSupportDir() + "/playlists") : PlaylistFiles {
    override fun import(picked: PickedFile): String {
        val source = (picked as IosPickedFile).path.toPath()
        FileSystem.SYSTEM.createDirectories(dir.toPath())
        val target = "$dir/${randomUuid()}.m3u".toPath()
        runCatching { FileSystem.SYSTEM.copy(source, target) }
            .onFailure { throw UserFacingException("The playlist file could not be opened.") }
        if ((FileSystem.SYSTEM.metadataOrNull(target)?.size ?: 0L) == 0L) {
            FileSystem.SYSTEM.delete(target, mustExist = false)
            throw UserFacingException("The playlist file is empty.")
        }
        return target.toString()
    }

    override fun open(path: String): TextLines =
        FileSystem.SYSTEM.source(path.toPath()).buffer().let { s -> TextLines({ s.readUtf8Line() }, s::close) }

    override fun delete(path: String) {
        FileSystem.SYSTEM.delete(path.toPath(), mustExist = false)
    }
}
