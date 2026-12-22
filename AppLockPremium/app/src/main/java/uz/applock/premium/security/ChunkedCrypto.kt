package uz.applock.premium.security

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM in 64 KB chunks, so large videos never have to fit in memory.
 * Chunk index and "last" flag are authenticated, so chunks cannot be reordered or cut off.
 */
object ChunkedCrypto {
    private const val CHUNK = 64 * 1024

    fun encrypt(input: InputStream, output: OutputStream, key: SecretKey) {
        val out = DataOutputStream(output)
        var current = input.readChunk()
        var index = 0
        do {
            val next = input.readChunk()
            val last = next.isEmpty()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(aad(index, last))
            val sealed = cipher.doFinal(current)
            out.writeBoolean(last)
            out.writeByte(cipher.iv.size)
            out.write(cipher.iv)
            out.writeInt(sealed.size)
            out.write(sealed)
            current = next
            index++
        } while (!last)
        out.flush()
    }

    fun decrypt(input: InputStream, output: OutputStream, key: SecretKey) {
        val source = DataInputStream(input)
        var index = 0
        do {
            val last = source.readBoolean() // throws EOFException on a truncated file
            val iv = ByteArray(source.readUnsignedByte()).also { source.readFully(it) }
            val size = source.readInt()
            require(size in 16..CHUNK + 16) { "corrupt file" }
            val sealed = ByteArray(size).also { source.readFully(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad(index, last))
            output.write(cipher.doFinal(sealed))
            index++
        } while (!last)
        output.flush()
    }

    private fun aad(index: Int, last: Boolean): ByteArray =
        ByteBuffer.allocate(5).putInt(index).put(if (last) 1.toByte() else 0.toByte()).array()

    private fun InputStream.readChunk(): ByteArray {
        val buffer = ByteArray(CHUNK)
        var filled = 0
        while (filled < CHUNK) {
            val n = read(buffer, filled, CHUNK - filled)
            if (n < 0) break
            filled += n
        }
        return buffer.copyOf(filled)
    }
}
