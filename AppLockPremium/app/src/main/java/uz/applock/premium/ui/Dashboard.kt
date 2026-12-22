package uz.applock.premium.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.applock.premium.AppContainer
import uz.applock.premium.domain.AuthResult
import uz.applock.premium.domain.SecretPolicy
import uz.applock.premium.domain.SecretType
import uz.applock.premium.service.Permissions

/** @param beforeLeaving keeps the session while a system screen (picker, settings) is open. */
@Composable
fun Dashboard(container: AppContainer, resumes: Int, beforeLeaving: () -> Unit, startMonitor: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Ilovalar", "Seyf", "Tarix", "Sozlash")
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, name ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Text(listOf("🔒", "🖼", "📋", "⚙")[i]) }, label = { Text(name) },
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> Apps(container, resumes, beforeLeaving, startMonitor)
                1 -> Vault(container, beforeLeaving)
                2 -> History(container)
                else -> SecuritySettings(container)
            }
        }
    }
}

private data class InstalledApp(val pkg: String, val name: String)

private fun launcherApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0)
        .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != context.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.name.lowercase() }
}

@Composable
private fun Apps(container: AppContainer, resumes: Int, beforeLeaving: () -> Unit, startMonitor: () -> Unit) {
    val context = LocalContext.current
    val locked by container.lockedApps.packages.collectAsState()
    val apps by produceState(emptyList<InstalledApp>()) { value = withContext(Dispatchers.IO) { launcherApps(context) } }
    // Re-read after the user comes back from system settings.
    val usage = remember(resumes) { Permissions.usage(context) }
    val overlay = remember(resumes) { Settings.canDrawOverlays(context) }
    LaunchedEffect(usage, overlay, locked) { if (usage && overlay && locked.isNotEmpty()) startMonitor() }

    fun openSettings(action: String) {
        beforeLeaving()
        context.startActivity(Intent(action, Uri.parse("package:${context.packageName}")))
    }

    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        if (!usage) item {
            Permission("Qaysi ilova ochilganini bilish uchun \"Foydalanish ma'lumotlari\" ruxsati kerak.") {
                beforeLeaving()
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }
        if (!overlay) item {
            Permission("Qulf ekranini ilova ustida ko'rsatish uchun \"Boshqa ilovalar ustida chiqish\" ruxsati kerak.") {
                openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            }
        }
        items(apps, key = { it.pkg }) { app ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(app.name, Modifier.weight(1f))
                Switch(checked = app.pkg in locked, onCheckedChange = {
                    container.lockedApps.set(app.pkg, it)
                    container.events.add("${app.name}: qulf ${if (it) "yoqildi" else "o'chirildi"}")
                })
            }
        }
    }
}

@Composable
private fun Permission(text: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(text)
            Button(onClick = onClick, modifier = Modifier.padding(top = 8.dp)) { Text("Ruxsat berish") }
        }
    }
}

@Composable
private fun Vault(container: AppContainer, beforeLeaving: () -> Unit) {
    var files by remember { mutableStateOf(container.vault.list()) }
    var status by remember { mutableStateOf("") }
    var viewing by remember { mutableStateOf<Pair<File, File>?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        scope.launch {
            status = if (uris.isEmpty()) "" else "Shifrlanmoqda…"
            val failed = withContext(Dispatchers.IO) { uris.count { runCatching { container.vault.import(it) }.isFailure } }
            files = container.vault.list()
            status = when {
                uris.isEmpty() -> ""
                failed > 0 -> "$failed ta faylni qo'shib bo'lmadi"
                else -> "Qo'shildi. Asl nusxani galereyadan o'zingiz o'chiring."
            }
        }
    }
    Column(Modifier.padding(16.dp)) {
        Button(onClick = {
            beforeLeaving()
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }) { Text("Rasm yoki video qo'shish") }
        Text(status)
        LazyColumn {
            items(files, key = { it.name }) { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (file.extension == "vid") "Video · " else "Rasm · ") +
                            DateFormat.getDateTimeInstance().format(Date(file.lastModified())),
                        Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        scope.launch {
                            val opened = withContext(Dispatchers.IO) { runCatching { container.vault.open(file) }.getOrNull() }
                            if (opened == null) status = "Faylni ochib bo'lmadi" else viewing = file to opened
                        }
                    }) { Text("Ochish") }
                    TextButton(onClick = { container.vault.delete(file); files = container.vault.list() }) { Text("O'chirish") }
                }
            }
        }
    }
    viewing?.let { (source, plain) ->
        DisposableEffect(plain) { onDispose { plain.delete() } }
        Dialog(onDismissRequest = { viewing = null }) {
            Surface {
                if (source.extension == "vid") {
                    AndroidView(
                        factory = { context ->
                            VideoView(context).apply {
                                setMediaController(MediaController(context))
                                setVideoPath(plain.absolutePath)
                                start()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(360.dp),
                    )
                } else {
                    val bitmap = remember(plain) { decodeSampled(plain) }
                    if (bitmap != null) Image(bitmap.asImageBitmap(), "Rasm", Modifier.fillMaxWidth())
                    else Text("Rasmni ko'rsatib bo'lmadi", Modifier.padding(16.dp))
                }
            }
        }
    }
}

private fun decodeSampled(file: File): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}

@Composable
private fun History(container: AppContainer) {
    var events by remember { mutableStateOf(container.events.read().reversed()) }
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        item { TextButton(onClick = { container.events.clear(); events = emptyList() }) { Text("Tarixni tozalash") } }
        items(events) { event ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(event.text)
                Text(DateFormat.getDateTimeInstance().format(Date(event.time)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Any change to PIN, password or pattern requires the current PIN. */
@Composable
private fun SecuritySettings(container: AppContainer) {
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pattern by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun change(action: () -> Unit, problem: String? = null) {
        if (problem != null) { status = problem; return }
        scope.launch {
            val result = withContext(Dispatchers.Default) { container.auth.verify(SecretType.PIN, current) }
            status = when (result) {
                AuthResult.Success -> {
                    withContext(Dispatchers.Default) { action() }
                    container.events.add("Xavfsizlik sozlamasi o'zgartirildi")
                    "Saqlandi"
                }
                is AuthResult.Locked -> "Bloklandi, biroz kuting"
                else -> "Joriy PIN noto'g'ri"
            }
        }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Secret("Joriy PIN", current) { current = it } }
        item { Text(status, color = MaterialTheme.colorScheme.primary) }
        item { Secret("Yangi PIN (8 raqam)", pin) { pin = it } }
        item {
            Button(onClick = {
                change({ container.auth.set(SecretType.PIN, pin) }, SecretPolicy.error(SecretType.PIN, pin))
            }) { Text("PIN'ni almashtirish") }
        }
        item { Secret("Parol (kamida 8 belgi)", password) { password = it } }
        item {
            Button(onClick = {
                change({ container.auth.set(SecretType.PASSWORD, password) }, SecretPolicy.error(SecretType.PASSWORD, password))
            }) { Text("Parolni saqlash") }
        }
        item { Text(if (pattern.isEmpty()) "Grafik kalitni chizing" else "Chizildi. Endi saqlang.") }
        item {
            Box(Modifier.width(240.dp)) {
                PatternPad(MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.primary) { pattern = it }
            }
        }
        item {
            Button(onClick = {
                change({ container.auth.set(SecretType.PATTERN, pattern) }, SecretPolicy.error(SecretType.PATTERN, pattern))
            }) { Text("Grafik kalitni saqlash") }
        }
        item {
            TextButton(onClick = {
                change({ container.auth.remove(SecretType.PASSWORD); container.auth.remove(SecretType.PATTERN) })
            }) { Text("Parol va grafik kalitni o'chirish") }
        }
    }
}

@Composable
private fun Secret(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
    )
}
