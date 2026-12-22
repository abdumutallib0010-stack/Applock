package uz.applock.premium.domain

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class SecretType { PIN, PASSWORD, PATTERN }

/** Persistent storage. put() writes all values at once; a null value removes the key. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(values: Map<String, String?>)
}

/** A keyed MAC whose key never leaves the device (Android Keystore in production). */
fun interface Pepper {
    fun mac(data: ByteArray): ByteArray
}

sealed interface AuthResult {
    data object Success : AuthResult
    data class Wrong(val triesLeft: Int) : AuthResult
    data class Locked(val remainingMs: Long) : AuthResult
    data object NotSet : AuthResult
}

object SecretPolicy {
    const val PIN_LENGTH = 8

    fun error(type: SecretType, secret: String): String? = when (type) {
        SecretType.PIN -> when {
            secret.length != PIN_LENGTH || !secret.all { it in '0'..'9' } -> "PIN 8 ta raqam bo'lishi kerak"
            secret.toSet().size == 1 || secret == "12345678" || secret == "87654321" -> "Bu PIN juda oson"
            else -> null
        }
        SecretType.PASSWORD -> if (secret.length < 8) "Parol kamida 8 belgi bo'lsin" else null
        SecretType.PATTERN -> if (secret.split('-').toSet().size < 4) "Kamida 4 ta nuqtani ulang" else null
    }
}

/** The single authentication system used by every screen. Secrets are never stored in plaintext. */
class AuthRepository(
    private val store: KeyValueStore,
    private val pepper: Pepper,
    private val clock: () -> Long = System::currentTimeMillis,
    private val iterations: Int = 210_000,
) {
    fun isSet(type: SecretType): Boolean = store.get("hash_$type") != null

    fun set(type: SecretType, secret: String) {
        require(SecretPolicy.error(type, secret) == null) { "weak secret" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        store.put(mapOf("salt_$type" to salt.hex(), "hash_$type" to hash(secret, salt).hex()))
    }

    fun remove(type: SecretType) {
        require(type != SecretType.PIN) { "PIN is mandatory" }
        store.put(mapOf("salt_$type" to null, "hash_$type" to null))
    }

    fun lockRemainingMs(): Long {
        val until = store.get("locked_until")?.toLongOrNull() ?: return 0
        val length = store.get("lock_length")?.toLongOrNull() ?: 0
        // Capped, so turning the clock back cannot make the lock longer than it was.
        return (until - clock()).coerceIn(0, length)
    }

    @Synchronized
    fun verify(type: SecretType, secret: String): AuthResult {
        val locked = lockRemainingMs()
        if (locked > 0) return AuthResult.Locked(locked)
        val salt = store.get("salt_$type")?.unhex() ?: return AuthResult.NotSet
        val expected = store.get("hash_$type")?.unhex() ?: return AuthResult.NotSet

        if (MessageDigest.isEqual(expected, hash(secret, salt))) {
            resetFailures()
            return AuthResult.Success
        }
        val failures = (store.get("failures")?.toIntOrNull() ?: 0) + 1
        if (failures % TRIES == 0) {
            val length = (BASE_LOCK_MS shl (failures / TRIES - 1).coerceAtMost(7)).coerceAtMost(MAX_LOCK_MS)
            store.put(
                mapOf(
                    "failures" to failures.toString(),
                    "lock_length" to length.toString(),
                    "locked_until" to (clock() + length).toString(),
                )
            )
            return AuthResult.Locked(length)
        }
        store.put(mapOf("failures" to failures.toString()))
        return AuthResult.Wrong(TRIES - failures % TRIES)
    }

    /** Also called after a verified biometric unlock. */
    fun resetFailures() = store.put(mapOf("failures" to null, "locked_until" to null, "lock_length" to null))

    private fun hash(secret: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, 256)
        val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return pepper.mac(derived)
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        const val TRIES = 3
        const val BASE_LOCK_MS = 30_000L
        const val MAX_LOCK_MS = 3_600_000L
    }
}
