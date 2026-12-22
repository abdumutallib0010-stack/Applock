package uz.applock.premium

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.applock.premium.domain.*
import uz.applock.premium.security.ChunkedCrypto

private class MemoryStore : KeyValueStore {
    val map = mutableMapOf<String, String>()
    override fun get(key: String) = map[key]
    override fun put(values: Map<String, String?>) {
        values.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
    }
}

class CoreTest {
    private var now = 1_000_000L
    private val store = MemoryStore()
    private val pepper = Pepper { data ->
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(ByteArray(32) { 7 }, "HmacSHA256")) }.doFinal(data)
    }
    private fun repo() = AuthRepository(store, pepper, { now }, iterations = 1_000)

    @Test fun correctPinSucceedsAndIsNotStoredInPlaintext() {
        repo().set(SecretType.PIN, "66256646")
        assertEquals(AuthResult.Success, repo().verify(SecretType.PIN, "66256646"))
        assertFalse(store.map.values.any { it.contains("66256646") })
    }

    @Test fun threeWrongTriesLockEvenForTheRightPin() {
        val auth = repo()
        auth.set(SecretType.PIN, "66256646")
        assertEquals(AuthResult.Wrong(2), auth.verify(SecretType.PIN, "11112222"))
        assertEquals(AuthResult.Wrong(1), auth.verify(SecretType.PIN, "11112222"))
        assertEquals(AuthResult.Locked(30_000), auth.verify(SecretType.PIN, "11112222"))
        assertEquals(AuthResult.Locked(30_000), repo().verify(SecretType.PIN, "66256646"))
        now += 30_000
        assertEquals(AuthResult.Success, repo().verify(SecretType.PIN, "66256646"))
    }

    @Test fun lockoutDoubles() {
        val auth = repo()
        auth.set(SecretType.PIN, "66256646")
        repeat(3) { auth.verify(SecretType.PIN, "11112222") }
        now += 30_000
        repeat(2) { auth.verify(SecretType.PIN, "11112222") }
        assertEquals(AuthResult.Locked(60_000), auth.verify(SecretType.PIN, "11112222"))
    }

    @Test fun weakSecretsAreRejected() {
        listOf("1234567", "12345678", "00000000", "abcdefgh").forEach {
            assertNotNull(SecretPolicy.error(SecretType.PIN, it))
        }
        assertNotNull(SecretPolicy.error(SecretType.PATTERN, "0-1-2"))
        assertNotNull(SecretPolicy.error(SecretType.PASSWORD, "short"))
    }

    @Test fun leavingAnAppLocksItAgain() {
        val decider = LockDecider("me")
        val locked = setOf("bank")
        assertTrue(decider.onForeground("bank", locked))
        decider.unlock("bank")
        assertFalse(decider.onForeground("me", locked))
        assertFalse(decider.onForeground("bank", locked))
        assertFalse(decider.onForeground("home", locked))
        assertTrue(decider.onForeground("bank", locked))
    }

    @Test fun vaultEncryptionRoundTripAndTamperDetection() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        for (size in listOf(0, 1, 65_536, 200_000)) {
            val plain = ByteArray(size) { (it % 251).toByte() }
            val sealed = ByteArrayOutputStream().also { ChunkedCrypto.encrypt(ByteArrayInputStream(plain), it, key) }.toByteArray()
            val opened = ByteArrayOutputStream().also { ChunkedCrypto.decrypt(ByteArrayInputStream(sealed), it, key) }.toByteArray()
            assertArrayEquals(plain, opened)

            fun fails(bytes: ByteArray) =
                runCatching { ChunkedCrypto.decrypt(ByteArrayInputStream(bytes), ByteArrayOutputStream(), key) }.isFailure
            assertTrue(fails(sealed.copyOf(sealed.size - 1)))
            assertTrue(fails(sealed.clone().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }))
        }
    }
}
