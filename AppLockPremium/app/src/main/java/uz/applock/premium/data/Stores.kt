package uz.applock.premium.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uz.applock.premium.domain.KeyValueStore
import uz.applock.premium.security.ChunkedCrypto
import uz.applock.premium.security.Keystore

class PrefsStore(context: Context) : KeyValueStore {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(values: Map<String, String?>) {
        val editor = prefs.edit()
        values.forEach { (k, v) -> if (v == null) editor.remove(k) else editor.putString(k, v) }
        editor.commit() // synchronous: the failure counter must survive a force stop
    }
}

class LockedApps(context: Context) {
    private val prefs = context.getSharedPreferences("apps", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.getStringSet("locked", emptySet()).orEmpty().toSet())
    val packages: StateFlow<Set<String>> = state

    fun set(pkg: String, locked: Boolean) {
        val next = if (locked) state.value + pkg else state.value - pkg
        prefs.edit().putStringSet("locked", next).apply()
        state.value = next
    }
}

data class SecurityEvent(val time: Long, val text: String)

class EventLog(context: Context) {
    private val file = File(context.filesDir, "events.log")

    @Synchronized
    fun add(text: String) {
        val lines = read().takeLast(199) + SecurityEvent(System.currentTimeMillis(), text.replace('\n', ' '))
        file.writeText(lines.joinToString("\n") { "${it.time}|${it.text}" })
    }

    @Synchronized
    fun read(): List<SecurityEvent> =
        if (!file.exists()) emptyList()
        else file.readLines().mapNotNull { line ->
            val time = line.substringBefore('|').toLongOrNull() ?: return@mapNotNull null
            SecurityEvent(time, line.substringAfter('|'))
        }

    @Synchronized
    fun clear() { file.delete() }
}

/** Private photo and video vault: files are kept encrypted in app-private storage. */
class MediaVault(private val context: Context) {
    private val dir = File(context.filesDir, "vault").apply { mkdirs() }

    fun list(): List<File> = dir.listFiles().orEmpty()
        .filter { it.extension == "img" || it.extension == "vid" }
        .sortedByDescending { it.lastModified() }

    fun import(uri: Uri) {
        val video = context.contentResolver.getType(uri)?.startsWith("video") == true
        val temp = File(dir, "${UUID.randomUUID()}.tmp")
        try {
            val input = requireNotNull(context.contentResolver.openInputStream(uri))
            input.use { source -> temp.outputStream().use { ChunkedCrypto.encrypt(source, it, Keystore.vaultKey()) } }
            check(temp.renameTo(File(dir, "${temp.nameWithoutExtension}.${if (video) "vid" else "img"}")))
        } finally {
            temp.delete()
        }
    }

    /** Temporary decrypted copy for viewing. The caller must delete it. */
    fun open(file: File): File {
        val out = File.createTempFile("view", if (file.extension == "vid") ".mp4" else ".jpg", context.cacheDir)
        file.inputStream().use { source -> out.outputStream().use { ChunkedCrypto.decrypt(source, it, Keystore.vaultKey()) } }
        return out
    }

    fun delete(file: File) { file.delete() }

    fun clearTemporary() {
        context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("view") }.forEach { it.delete() }
    }
}
