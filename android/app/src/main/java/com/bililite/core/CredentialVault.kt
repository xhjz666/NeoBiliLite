package com.bililite.core

/** Optional login data in a backup is bound to this installation's Android Keystore. */
object CredentialVault {
    const val FORMAT_VERSION = 2

    fun seal(plain: String): String = CryptoUtil.encrypt(plain)

    fun open(sealed: String): String? = CryptoUtil.decrypt(sealed).takeIf { it.isNotBlank() }

    /** Cookie 串 → (SESSDATA, bili_jct, DedeUserID)。 */
    fun parseCookie(cookie: String): Triple<String, String, String> {
        var sessdata = ""
        var csrf = ""
        var mid = ""
        cookie.split(';').forEach { part ->
            val value = part.trim()
            when {
                value.startsWith("SESSDATA=") -> sessdata = value.removePrefix("SESSDATA=")
                value.startsWith("bili_jct=") -> csrf = value.removePrefix("bili_jct=")
                value.startsWith("DedeUserID=") -> mid = value.removePrefix("DedeUserID=")
            }
        }
        return Triple(sessdata, csrf, mid)
    }
}
