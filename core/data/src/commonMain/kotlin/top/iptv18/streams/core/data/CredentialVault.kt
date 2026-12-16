package top.iptv18.streams.core.data

/** Encrypts small secrets (passwords, private playlist URLs) before they are stored. */
interface CredentialVault {
    fun encrypt(plain: String): String
    fun decrypt(sealed: String): String
}
