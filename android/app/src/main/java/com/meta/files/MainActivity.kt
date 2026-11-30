package com.meta.files

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import android.webkit.MimeTypeMap
import android.content.ActivityNotFoundException
import android.widget.Toast
import com.meta.files.storage.StorageTransferEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private data class FsItem(val file: File) {
    val isDirectory get() = file.isDirectory
    val name get() = file.name.ifBlank { file.absolutePath }
}

private class BrowserPane(root: String) {
    var path by mutableStateOf(root)
    var items by mutableStateOf<List<FsItem>>(emptyList())
    val selected = mutableStateListOf<String>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

class MainActivity : ComponentActivity() {
    private fun roots(): List<File> {
        val result = linkedMapOf<String, File>()
        val primary = Environment.getExternalStorageDirectory().canonicalFile
        result[primary.path] = primary
        getExternalFilesDirs(null).filterNotNull().forEach { dir ->
            val marker = File.separator + "Android" + File.separator + "data" + File.separator
            val raw = dir.absolutePath.substringBefore(marker)
            runCatching { File(raw).canonicalFile }.getOrNull()?.takeIf { it.exists() }?.let { result[it.path] = it }
        }
        return result.values.toList()
    }

    private fun hasStorageAccess(): Boolean =
        Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")))
            }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initial = roots().firstOrNull()?.absolutePath ?: Environment.getExternalStorageDirectory().absolutePath
        setContent {
            MetaFilesNativeApp(
                initialPath = initial,
                hasAccess = { hasStorageAccess() },
                requestAccess = { requestStorageAccess() },
                roots = { roots() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MetaFilesNativeApp(
    initialPath: String,
    hasAccess: () -> Boolean,
    requestAccess: () -> Unit,
    roots: () -> List<File>
) {
    val context = LocalContext.current
    val left = remember { BrowserPane(initialPath) }
    val right = remember { BrowserPane(initialPath) }
    var active by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    var appearance by remember { mutableStateOf("Светлая") }
    var shell by remember { mutableStateOf("Dual Pane") }
    val pane = if (active == 0) left else right
    val other = if (active == 0) right else left
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(left.path, right.path, refresh) {
        listOf(left, right).forEach { it.loading = true; it.error = null }
        withContext(Dispatchers.IO) {
            listOf(left, right).forEach { target ->
                val result = runCatching {
                    val dir = File(target.path).canonicalFile
                    require(dir.isDirectory) { "Папка недоступна" }
                    (dir.listFiles() ?: emptyArray()).sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })).map(::FsItem)
                }
                result.onSuccess { target.items = it }.onFailure { target.error = it.message ?: "Не удалось прочитать папку" }
                target.loading = false
            }
        }
    }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); message = null }
    }

    val lightColors = lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF087F5B),
        onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        secondary = androidx.compose.ui.graphics.Color(0xFF2A9D78),
        onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        background = androidx.compose.ui.graphics.Color(0xFFF4F6F5),
        onBackground = androidx.compose.ui.graphics.Color(0xFF17221E),
        surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        onSurface = androidx.compose.ui.graphics.Color(0xFF17221E),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE8EFEB),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF65736C),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFFD8F1E5),
        onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF064B35),
        secondaryContainer = androidx.compose.ui.graphics.Color(0xFFDDF2EA),
        onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF174D3A),
        outline = androidx.compose.ui.graphics.Color(0xFFD5DED9)
    )
    val darkColors = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFFB69CFF),
        secondary = androidx.compose.ui.graphics.Color(0xFF55C7E8),
        background = androidx.compose.ui.graphics.Color(0xFF080D18),
        surface = androidx.compose.ui.graphics.Color(0xFF111827),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFF202A3B),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFF33265A),
        secondaryContainer = androidx.compose.ui.graphics.Color(0xFF173A4B),
        outline = androidx.compose.ui.graphics.Color(0xFF3A465B)
    )
    val metaColors = if (appearance == "Тёмная") darkColors else lightColors
    MaterialTheme(colorScheme = metaColors) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Column {
                            Text("MetaFiles", fontWeight = FontWeight.Bold)
                            Text("Dual Pane · Профессиональный режим", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    actions = {
                        IconButton(onClick = { active = 1 - active }) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Сменить панель")
                        }
                        IconButton(onClick = { refresh++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                        }
                        IconButton(onClick = { pending = "settings" }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Меню")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(color = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                    tonalElevation = 5.dp, shadowElevation = 8.dp) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 5.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        ActionItem(Icons.Default.ContentCopy, "Копировать", pane.selected.isNotEmpty()) {
                            val sources = pane.selected.toList().map(::File)
                            val destination = File(other.path)
                            scope.launch {
                                sources.forEach { source -> runTransfer(source, destination, false,
                                    onDone = { message = "Скопировано: ${it.name}"; refresh++ }, onError = { message = it }) }
                                pane.selected.clear()
                            }
                        }
                        ActionItem(Icons.Default.DriveFileMove, "Переместить", pane.selected != null) {
                            val source = File(pane.selected!!)
                            val destination = File(other.path)
                            scope.launch { runTransfer(source, destination, true,
                                onDone = { message = "Перемещено: ${it.name}"; refresh++ },
                                onError = { message = it }) }
                            pane.selected = null
                        }
                        ActionItem(Icons.Default.SelectAll, "Снять выбор", pane.selected != null) {
                            pane.selected = null
                        }
                        ActionItem(Icons.Default.Home, "Хранилища", true) {
                            pane.path = roots().firstOrNull()?.absolutePath ?: initialPath
                            pane.selected = null
                        }
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!hasAccess()) {
                    Card(Modifier.fillMaxWidth().padding(12.dp), colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Нужен доступ к файлам", fontWeight = FontWeight.Bold)
                            Text("Разреши MetaFiles доступ к общему хранилищу в настройках Android.")
                            Button(onClick = requestAccess, modifier = Modifier.fillMaxWidth()) {
                                Text("Открыть настройки доступа")
                            }
                        }
                    }
                }
                if (pane.path == initialPath) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Хранилища", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            roots().forEachIndexed { index, root ->
                                val total = root.totalSpace.coerceAtLeast(1L)
                                val used = (total - root.freeSpace).coerceAtLeast(0L)
                                Card(onClick = { pane.path = root.absolutePath; pane.selected = null }, modifier = Modifier.weight(1f).heightIn(min = 92.dp)) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(if (index == 0) Icons.Default.PhoneAndroid else Icons.Default.SdStorage, null,
                                                tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(7.dp))
                                            Text(if (index == 0) "Внутренняя память" else "SD-карта", fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                        }
                                        Text("\u0024{formatSize(used)} / \u0024{formatSize(total)}", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        LinearProgressIndicator(progress = { used.toFloat() / total.toFloat() }, Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                        Text("Быстрый доступ", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Download" to Icons.Default.Download, "Documents" to Icons.Default.Description,
                                "DCIM" to Icons.Default.Photo, "Movies" to Icons.Default.VideoLibrary).forEach { (folder, icon) ->
                                val target = File(initialPath, folder)
                                if (target.isDirectory) {
                                    FilledTonalButton(onClick = { pane.path = target.absolutePath; pane.selected = null }) {
                                        Icon(icon, null); Spacer(Modifier.width(5.dp)); Text(folder)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaneTab("ЛЕВАЯ · ${left.selected.size}", active == 0, Modifier.weight(1f)) { active = 0 }
                    PaneTab("ПРАВАЯ · ${right.selected.size}", active == 1, Modifier.weight(1f)) { active = 1 }
                }
                Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        IconButton(onClick = {
                            val parent = File(pane.path).parentFile
                            if (parent != null) { pane.path = parent.absolutePath; pane.selected = null }
                        }, enabled = File(pane.path).parent != null) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                        Column(Modifier.weight(1f)) {
                            Text(File(pane.path).name.ifBlank { "Внутренняя память" }, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(pane.path, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { pane.path = initialPath; pane.selected = null }) {
                            Icon(Icons.Default.Home, contentDescription = "Домой")
                        }
                    }
                }
                when {
                    pane.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    pane.error != null -> EmptyState("Не удалось открыть папку", pane.error ?: "")
                    pane.items.isEmpty() -> EmptyState("Папка пуста", "Здесь пока нет файлов")
                    else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(pane.items, key = { it.file.absolutePath }) { item ->
                            val chosen = pane.selected.contains(item.file.absolutePath)
                            Surface(
                                color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.fillMaxWidth().combinedClickable(
                                    onClick = {
                                        if (pane.selected != null) if (chosen) pane.selected.remove(item.file.absolutePath) else pane.selected.add(item.file.absolutePath)
                                        else if (item.isDirectory) pane.path = item.file.absolutePath
                                        else {
                                            runCatching {
                                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", item.file)
                                                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "*/*"
                                                val intent = Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                                context.startActivity(intent)
                                            }.onFailure {
                                                if (it is ActivityNotFoundException) Toast.makeText(context, "Нет приложения для открытия этого файла", Toast.LENGTH_SHORT).show()
                                                else Toast.makeText(context, it.message ?: "Не удалось открыть файл", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onLongClick = { pane.selected = if (chosen) null else item.file.absolutePath }
                                )
                            ) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = if (shell == "Material Minimal") 7.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Icon(if (item.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                            contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(11.dp).size(23.dp))
                                    }
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text(item.name, fontWeight = FontWeight.Medium, maxLines = 1, style = if (shell == "Material Minimal") MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall)
                                        Text(if (item.isDirectory) "Папка" else "${formatSize(item.file.length())} · ${DateFormat.getDateInstance().format(Date(item.file.lastModified()))}",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (chosen) Icon(Icons.Default.CheckCircle, contentDescription = "Выбрано", tint = MaterialTheme.colorScheme.primary)
                                    else if (item.isDirectory) Icon(Icons.Default.ChevronRight, contentDescription = "Открыть")
                                }
                            }
                        }
                    }
                }
            }
        }
        if (pending == "settings") {
            AlertDialog(onDismissRequest = { pending = null }, title = { Text("Настройки интерфейса") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Оболочка интерфейса", fontWeight = FontWeight.SemiBold)
                    listOf("Dual Pane", "Visual Cards", "Material Minimal").forEach { option ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = shell == option, onClick = { shell = option })
                            Text(option, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    Divider()
                    Text("Тема", fontWeight = FontWeight.SemiBold)
                    listOf("Светлая", "Тёмная").forEach { option ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = appearance == option, onClick = { appearance = option })
                            Text(option, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    Divider()
                    Text("Хранилища", fontWeight = FontWeight.SemiBold)
                    roots().forEach { root ->
                        TextButton(onClick = { pane.path = root.absolutePath; pane.selected = null; pending = null }) {
                            Icon(Icons.Default.Storage, null); Spacer(Modifier.width(8.dp)); Text(root.name.ifBlank { "Внутренняя память" })
                        }
                    }
                } }, confirmButton = { TextButton(onClick = { pending = null }) { Text("Готово") } })
        }
    }
}

@Composable
private fun PaneTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)) {
        Text(label)
    }
}

@Composable
private fun ActionItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 5.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = label)
            Text(label, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyState(title: String, detail: String) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private suspend fun runTransfer(source: File, destination: File, move: Boolean, onDone: (File) -> Unit, onError: (String) -> Unit) {
    val result = withContext(Dispatchers.IO) {
        runCatching { if (move) StorageTransferEngine.move(source, destination) else StorageTransferEngine.copy(source, destination) }
    }
    result.onSuccess { onDone(it.destination) }.onFailure { onError(it.message ?: "Операция не выполнена") }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes Б"
    bytes < 1024 * 1024 -> "${bytes / 1024} КБ"
    bytes < 1024L * 1024 * 1024 -> "${bytes / (1024 * 1024)} МБ"
    else -> "${bytes / (1024L * 1024 * 1024)} ГБ"
}
