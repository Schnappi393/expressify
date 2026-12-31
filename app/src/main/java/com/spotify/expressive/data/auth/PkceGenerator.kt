package com.spotify.expressive.data.auth

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/** Ein PKCE-Paar gemäß RFC 7636. */
data class PkcePair(val codeVerifier: String, val codeChallenge: String) {
    val method: String get() = "S256"
}

/**
 * Erzeugt PKCE-Werte:
 * - `code_verifier`: 64 Bytes aus [SecureRandom], Base64 URL-safe ohne Padding (86 Zeichen,
 *   innerhalb der RFC-Grenze 43..128).
 * - `code_challenge`: SHA-256 des Verifiers, Base64 URL-safe ohne Padding.
 */
object PkceGenerator {
    private const val VERIFIER_BYTES = 64
    private const val STATE_BYTES = 16
    private const val BASE64_FLAGS = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

    private val secureRandom = SecureRandom()

    fun generate(): PkcePair {
        val verifier = randomUrlSafe(VERIFIER_BYTES)
        return PkcePair(codeVerifier = verifier, codeChallenge = challengeFor(verifier))
    }

    fun challengeFor(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, BASE64_FLAGS)
    }

    fun generateState(): String = randomUrlSafe(STATE_BYTES)

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, BASE64_FLAGS)
    }
}
