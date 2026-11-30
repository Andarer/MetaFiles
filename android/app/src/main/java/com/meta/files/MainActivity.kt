package com.meta.files

import android.content.Intent
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.rounded.*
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
    var nameInput by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var screen by remember { mutableStateOf("Главная") }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val operationHistory = remember { mutableStateListOf<String>() }
    val prefs = remember { context.getSharedPreferences("metafiles-ui", Context.MODE_PRIVATE) }
    val favorites = remember { mutableStateListOf<String>().apply { addAll(prefs.getStringSet("favorites", emptySet()) ?: emptySet()) } }
    val recent = remember { mutableStateListOf<String>().apply { addAll(prefs.getString("recent", "").orEmpty().split("\n").filter { it.isNotBlank() }) } }
    var design by remember { mutableStateOf(prefs.getString("design", "Warm Material") ?: "Warm Material") }
    var shell by remember { mutableStateOf(prefs.getString("shell", "Dual Pane") ?: "Dual Pane") }
    LaunchedEffect(design, shell) { prefs.edit().putString("design", design).putString("shell", shell).apply() }
    val pane = if (active == 0) left else right
    val other = if (active == 0) right else left
    fun toggleFavorite(path: String) { if (favorites.contains(path)) favorites.remove(path) else favorites.add(path); prefs.edit().putStringSet("favorites", favorites.toSet()).apply() }
    fun markRecent(path: String) { recent.remove(path); recent.add(0, path); while (recent.size > 30) recent.removeAt(recent.lastIndex); prefs.edit().putString("recent", recent.joinToString("\n")).apply() }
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

    val warmColors = lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF5265D8),
        onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        secondary = androidx.compose.ui.graphics.Color(0xFF16A88A),
        background = androidx.compose.ui.graphics.Color(0xFFF2F5FA),
        surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        onSurface = androidx.compose.ui.graphics.Color(0xFF172238),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFFE8EDF6),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF66738A),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFFE0E7FF),
        onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF24358D),
        secondaryContainer = androidx.compose.ui.graphics.Color(0xFFDDF7F0),
        outline = androidx.compose.ui.graphics.Color(0xFFD5DDE9)
    )
    val neonColors = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF8B7CFF),
        onPrimary = androidx.compose.ui.graphics.Color(0xFF111225),
        secondary = androidx.compose.ui.graphics.Color(0xFF45D6C5),
        background = androidx.compose.ui.graphics.Color(0xFF101522),
        surface = androidx.compose.ui.graphics.Color(0xFF192234),
        onSurface = androidx.compose.ui.graphics.Color(0xFFEAF0FF),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFF25334A),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFAAB9D0),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFF34345F),
        onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFE8E5FF),
        secondaryContainer = androidx.compose.ui.graphics.Color(0xFF173F43),
        outline = androidx.compose.ui.graphics.Color(0xFF43536D)
    )
    val aquaColors = lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF087F9E),
        onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        secondary = androidx.compose.ui.graphics.Color(0xFF2AAB91),
        background = androidx.compose.ui.graphics.Color(0xFFEFF8F8),
        surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        onSurface = androidx.compose.ui.graphics.Color(0xFF12333D),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFFDDEFF0),
        onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF58777D),
        primaryContainer = androidx.compose.ui.graphics.Color(0xFFCDEDF2),
        onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF064B60),
        secondaryContainer = androidx.compose.ui.graphics.Color(0xFFD5F4E9),
        outline = androidx.compose.ui.graphics.Color(0xFFC8DFE0)
    )
    val metaColors = when (design) {
        "Neon Cyber" -> neonColors
        "Aqua Glass" -> aquaColors
        else -> warmColors
    }
    MaterialTheme(colorScheme = metaColors) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                    DrawerBrand(design)
                    Divider()
                    listOf(
                        "Главная" to Icons.Rounded.Home,
                        "Файлы" to Icons.Rounded.Folder,
                        "Очередь операций" to Icons.Rounded.Sync,
                        "Избранное" to Icons.Rounded.Star,
                        "Недавние" to Icons.Rounded.History,
                        "Настройки" to Icons.Rounded.Settings
                    ).forEach { (label, icon) ->
                        NavigationDrawerItem(
                            icon = { Icon(icon, null) },
                            label = { Text(label) },
                            selected = screen == label,
                            onClick = {
                                screen = label
                                scope.launch { drawerState.close() }
                                if (label == "Настройки") pending = "settings"
                            },
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
            }
        ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Открыть навигацию")
                        }
                    },
                    title = {
                        if (searchOpen) {
                            OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                placeholder = { Text("Поиск в текущей папке") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                trailingIcon = { IconButton(onClick = { searchQuery = ""; searchOpen = false }) { Icon(Icons.Rounded.Close, "Закрыть поиск") } })
                        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(38.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(23.dp))
                                }
                            }
                            Column {
                                Text("MetaFiles", fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                                Text(when (shell) { "Visual Cards" -> "Карточный обзор"; "Material Minimal" -> "Минималистичный режим"; else -> "Рабочее пространство" },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    actions = {
                        if (!searchOpen) IconButton(onClick = { searchOpen = true }) { Icon(Icons.Rounded.Search, contentDescription = "Поиск") }
                        IconButton(onClick = { active = 1 - active }) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = "Сменить панель")
                        }
                        IconButton(onClick = { refresh++ }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Обновить")
                        }
                        IconButton(onClick = { pending = "settings" }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Меню")
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp
                ) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 5.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        ActionItem(Icons.Rounded.ContentCopy, "Копировать", pane.selected.isNotEmpty()) {
                            val sources = pane.selected.toList().map(::File)
                            val destination = File(other.path)
                            scope.launch {
                                sources.forEach { source -> runTransfer(source, destination, false,
                                    onDone = { message = "Скопировано: ${it.name}"; operationHistory.add("Копирование: ${it.name}"); refresh++ }, onError = { message = it }) }
                                pane.selected.clear()
                            }
                        }
                        ActionItem(Icons.Rounded.DriveFileMove, "Переместить", pane.selected.isNotEmpty()) {
                            val sources = pane.selected.toList().map(::File)
                            val destination = File(other.path)
                            scope.launch {
                                sources.forEach { source -> runTransfer(source, destination, true,
                                    onDone = { message = "Перемещено: ${it.name}"; operationHistory.add("Перемещение: ${it.name}"); refresh++ }, onError = { message = it }) }
                                pane.selected.clear()
                            }
                        }
                        ActionItem(Icons.Rounded.SelectAll, if (pane.selected.isEmpty()) "Выбрать всё" else "Снять выбор", true) {
                            if (pane.selected.isEmpty()) pane.items.forEach { pane.selected.add(it.file.absolutePath) } else pane.selected.clear()
                        }
                        ActionItem(Icons.Rounded.Home, "Хранилища", true) {
                            pane.path = roots().firstOrNull()?.absolutePath ?: initialPath
                            pane.selected.clear()
                        }
                        ActionItem(Icons.Rounded.CreateNewFolder, "Новая папка", true) {
                            nameInput = ""; pending = "create"
                        }
                        ActionItem(Icons.Rounded.Edit, "Переимен.", pane.selected.size == 1) {
                            nameInput = File(pane.selected.first()).name; pending = "rename"
                        }
                        ActionItem(Icons.Rounded.Delete, "Удалить", pane.selected.isNotEmpty()) {
                            pending = "delete"
                        }
                    }
                }
            }
        ) { padding ->
            if (screen == "Очередь операций") {
                OperationsScreen(operationHistory, Modifier.fillMaxSize().padding(padding))
            } else if (screen == "Избранное" || screen == "Недавние") {
                CollectionScreen(screen, if (screen == "Избранное") favorites.toList() else recent.toList(),
                    onOpen = { path -> val file = File(path); pane.path = if (file.isDirectory) file.absolutePath else file.parentFile?.absolutePath ?: initialPath; screen = "Файлы" },
                    onRemove = { path -> if (screen == "Избранное") toggleFavorite(path) else { recent.remove(path); prefs.edit().putString("recent", recent.joinToString("\\n")).apply() } })
            } else {
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (screen == "Главная" && pane.path == initialPath) {
                    ScenicHero(design, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
                }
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
                                Card(onClick = { pane.path = root.absolutePath; pane.selected.clear() },
                                    modifier = Modifier.weight(1f).heightIn(min = 104.dp),
                                    shape = RoundedCornerShape(22.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(if (index == 0) Icons.Rounded.PhoneAndroid else Icons.Rounded.SdStorage, null,
                                                tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(7.dp))
                                            Text(if (index == 0) "Внутренняя память" else "SD-карта", fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                        }
                                        Text("${formatSize(used)} / ${formatSize(total)}", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        LinearProgressIndicator(progress = { used.toFloat() / total.toFloat() }, Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                        Text("Быстрый доступ", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Download" to Icons.Rounded.Download, "Documents" to Icons.Rounded.Description,
                                "DCIM" to Icons.Rounded.Photo, "Movies" to Icons.Rounded.VideoLibrary).forEach { (folder, icon) ->
                                val target = File(initialPath, folder)
                                if (target.isDirectory) {
                                    FilledTonalButton(onClick = { pane.path = target.absolutePath; pane.selected.clear() }) {
                                        Icon(icon, null); Spacer(Modifier.width(5.dp)); Text(folder)
                                    }
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                    if (maxWidth >= 700.dp && shell == "Dual Pane") {
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaneSurface(left, "ЛЕВАЯ", Modifier.weight(1f), active == 0, { active = 0 }, initialPath, shell, searchQuery, favorites.toSet(), ::toggleFavorite, ::markRecent)
                            PaneSurface(right, "ПРАВАЯ", Modifier.weight(1f), active == 1, { active = 1 }, initialPath, shell, searchQuery, favorites.toSet(), ::toggleFavorite, ::markRecent)
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaneTab("ЛЕВАЯ · ${left.selected.size}", active == 0, Modifier.weight(1f)) { active = 0 }
                                PaneTab("ПРАВАЯ · ${right.selected.size}", active == 1, Modifier.weight(1f)) { active = 1 }
                            }
                            PaneSurface(pane, if (active == 0) "ЛЕВАЯ" else "ПРАВАЯ", Modifier.weight(1f), true, {}, initialPath, shell, searchQuery, favorites.toSet(), ::toggleFavorite, ::markRecent)
                        }
                    }
                }
            }
            }
        }
        if (pending == "create" || pending == "rename") {
            val creating = pending == "create"
            AlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(if (creating) "Создать папку" else "Переименовать") },
                text = {
                    OutlinedTextField(value = nameInput, onValueChange = { nameInput = it },
                        singleLine = true, label = { Text("Название") })
                },
                confirmButton = {
                    TextButton(onClick = {
                        val name = nameInput.trim()
                        val target = if (creating) File(pane.path, name) else File(pane.selected.first()).resolveSibling(name)
                        if (name.isBlank() || name in listOf(".", "..") || name.contains(File.separator)) {
                            message = "Недопустимое имя"
                        } else scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (creating) {
                                        check(!target.exists()) { "Папка уже существует" }
                                        check(target.mkdir()) { "Не удалось создать папку" }
                                    } else {
                                        val source = File(pane.selected.first())
                                        check(!target.exists()) { "Объект с таким именем уже существует" }
                                        check(source.renameTo(target)) { "Не удалось переименовать объект" }
                                    }
                                }
                            }
                            result.onSuccess { message = if (creating) "Папка создана" else "Переименовано"; operationHistory.add(if (creating) "Создание папки: $name" else "Переименование: $name"); pane.selected.clear(); refresh++ }
                                .onFailure { message = it.message ?: "Операция не выполнена" }
                            pending = null
                        }
                    }) { Text("Сохранить") }
                },
                dismissButton = { TextButton(onClick = { pending = null }) { Text("Отмена") } }
            )
        }
        if (pending == "delete") {
            val count = pane.selected.size
            AlertDialog(
                onDismissRequest = { pending = null },
                title = { Text("Удалить выбранное?") },
                text = { Text("Будет удалено объектов: $count. Папки удаляются вместе с содержимым. Отменить операцию будет нельзя.") },
                confirmButton = {
                    TextButton(onClick = {
                        val targets = pane.selected.toList().map(::File)
                        pending = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    targets.forEach { target ->
                                        check(target.exists()) { "Объект уже отсутствует: ${target.name}" }
                                        check(target.deleteRecursively()) { "Не удалось удалить: ${target.name}" }
                                    }
                                }
                            }
                            result.onSuccess { message = "Удалено объектов: $count"; operationHistory.add("Удаление объектов: $count"); pane.selected.clear(); refresh++ }
                                .onFailure { message = it.message ?: "Удаление не выполнено" }
                        }
                    }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { pending = null }) { Text("Отмена") } }
            )
        }
        if (pending == "settings") {
            AlertDialog(onDismissRequest = { pending = null }, title = { Text("Настройки интерфейса") },
                text = { Column(modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Оболочка интерфейса", fontWeight = FontWeight.SemiBold)
                    listOf("Dual Pane", "Visual Cards", "Material Minimal").forEach { option ->
                        Row(Modifier.fillMaxWidth().clickable { shell = option }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = shell == option, onClick = { shell = option })
                            Text(option, modifier = Modifier.padding(start = 6.dp).weight(1f))
                        }
                    }
                    Divider()
                    Text("Визуальный стиль", fontWeight = FontWeight.SemiBold)
                    listOf("Warm Material", "Neon Cyber", "Aqua Glass").forEach { option ->
                        Row(Modifier.fillMaxWidth().clickable { design = option }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = design == option, onClick = { design = option })
                            Column(Modifier.padding(start = 6.dp).weight(1f)) {
                                Text(option, fontWeight = FontWeight.Medium)
                                Text(when (option) {
                                    "Warm Material" -> "Кремовый фон и оранжевые акценты"
                                    "Neon Cyber" -> "Тёмная графитовая тема, фиолетовый и циан"
                                    else -> "Голубое стекло, бирюза и мягкие панели"
                                }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Divider()
                    Text("Хранилища", fontWeight = FontWeight.SemiBold)
                    roots().forEachIndexed { index, root ->
                        val label = if (index == 0) "Внутренняя память" else "SD-карта"
                        val total = root.totalSpace
                        val used = total - root.freeSpace
                        TextButton(onClick = { pane.path = root.absolutePath; pane.selected.clear(); screen = "Файлы"; pending = null }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Storage, null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label)
                                Text(formatSize(used) + " занято · " + formatSize(total) + " всего", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } }, confirmButton = { TextButton(onClick = { pending = null }) { Text("Готово") } })
        }
        }
    }
}

@Composable
private fun CollectionScreen(title: String, paths: List<String>, onOpen: (String) -> Unit, onRemove: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (paths.isEmpty()) EmptyState("Пока пусто", "Добавляй файлы в избранное или открывай их, чтобы увидеть здесь")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(paths, key = { it }) { path ->
                val file = File(path)
                Card(onClick = { onOpen(path) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(file.name.ifBlank { path }, maxLines = 1, fontWeight = FontWeight.Medium)
                            Text(path, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onRemove(path) }) { Icon(Icons.Rounded.Close, contentDescription = "Убрать") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerBrand(design: String) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(142.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer))
            ).padding(18.dp), contentAlignment = Alignment.BottomStart) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)) {
                        Icon(Icons.Rounded.FolderSpecial, null, tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp).size(28.dp))
                    }
                    Text("MetaFiles", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text("Файлы под контролем", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text("ОБОЛОЧКА · $design", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun ScenicHero(design: String, modifier: Modifier = Modifier) {
    val cyber = design == "Neon Cyber"
    val skyTop = if (cyber) androidx.compose.ui.graphics.Color(0xFF17132D) else if (design == "Aqua Glass") androidx.compose.ui.graphics.Color(0xFFB9E7FA) else androidx.compose.ui.graphics.Color(0xFFDB9C72)
    val skyBottom = if (cyber) androidx.compose.ui.graphics.Color(0xFF3A245B) else if (design == "Aqua Glass") androidx.compose.ui.graphics.Color(0xFFE9F8FF) else androidx.compose.ui.graphics.Color(0xFFFFD9A6)
    Card(modifier.height(174.dp), shape = RoundedCornerShape(28.dp), elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)) {
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.verticalGradient(listOf(skyTop, skyBottom)))
                drawCircle(if (cyber) androidx.compose.ui.graphics.Color(0xFFB96CFF) else androidx.compose.ui.graphics.Color(0xFFFFE6A3),
                    radius = size.minDimension * 0.13f, center = Offset(size.width * 0.78f, size.height * 0.34f))
                val back = Path().apply {
                    moveTo(0f, size.height * 0.78f); lineTo(size.width * 0.22f, size.height * 0.28f)
                    lineTo(size.width * 0.39f, size.height * 0.68f); lineTo(size.width * 0.58f, size.height * 0.2f)
                    lineTo(size.width * 0.83f, size.height * 0.7f); lineTo(size.width, size.height * 0.42f)
                    lineTo(size.width, size.height); lineTo(0f, size.height); close()
                }
                drawPath(back, if (cyber) androidx.compose.ui.graphics.Color(0xFF211A3B) else androidx.compose.ui.graphics.Color(0xFF536F7D))
                val front = Path().apply {
                    moveTo(0f, size.height * 0.88f); lineTo(size.width * 0.3f, size.height * 0.55f)
                    lineTo(size.width * 0.52f, size.height * 0.82f); lineTo(size.width * 0.76f, size.height * 0.52f)
                    lineTo(size.width, size.height * 0.83f); lineTo(size.width, size.height)
                    lineTo(0f, size.height); close()
                }
                drawPath(front, if (design == "Aqua Glass") androidx.compose.ui.graphics.Color(0xFF5DA9B1) else androidx.compose.ui.graphics.Color(0xFF243E48))
            }
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text("MetaFiles", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                Text("Твои файлы. Твоё пространство.", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OperationsScreen(history: List<String>, modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Очередь операций", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("История файловых действий", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (history.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Пока нет операций", fontWeight = FontWeight.SemiBold)
                    Text("Здесь будут отображаться выполненные копирования и перемещения.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history.reversed()) { entry ->
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(entry) },
                        supportingContent = { Text("Завершено") }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaneSurface(
    pane: BrowserPane,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean,
    onActivate: () -> Unit,
    initialPath: String,
    shell: String,
    searchQuery: String,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onRecent: (String) -> Unit
) {
    val context = LocalContext.current
    val visibleItems = pane.items.filter { it.name.contains(searchQuery, ignoreCase = true) }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(24.dp)).padding(9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(8.dp))
            Text(pane.selected.size.toString() + " выбрано", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onActivate) { Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Активировать панель") }
            IconButton(onClick = { pane.path = initialPath; pane.selected.clear() }) { Icon(Icons.Rounded.Home, contentDescription = "Домой") }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                IconButton(onClick = { File(pane.path).parentFile?.let { pane.path = it.absolutePath; pane.selected.clear() } },
                    enabled = File(pane.path).parent != null) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад") }
                Text(File(pane.path).name.ifBlank { "Внутренняя память" }, Modifier.weight(1f), maxLines = 1,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        when {
            pane.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            pane.error != null -> EmptyState("Ошибка", pane.error ?: "")
            visibleItems.isEmpty() -> EmptyState(if (searchQuery.isBlank()) "Папка пуста" else "Ничего не найдено",
                if (searchQuery.isBlank()) "Нет файлов для отображения" else "Попробуй изменить запрос")
            shell == "Visual Cards" -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 142.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                gridItems(visibleItems, key = { it.file.absolutePath }) { item ->
                    val chosen = pane.selected.contains(item.file.absolutePath)
                    Surface(
                        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(18.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.height(112.dp).combinedClickable(
                            onClick = {
                                if (pane.selected.isNotEmpty()) {
                                    if (chosen) pane.selected.remove(item.file.absolutePath) else pane.selected.add(item.file.absolutePath)
                                } else if (item.isDirectory) pane.path = item.file.absolutePath
                                else runCatching {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", item.file)
                                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "*/*"
                                    context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                                }.onFailure { Toast.makeText(context, it.message ?: "Не удалось открыть файл", Toast.LENGTH_SHORT).show() }
                            },
                            onLongClick = { if (chosen) pane.selected.remove(item.file.absolutePath) else pane.selected.add(item.file.absolutePath) }
                        )
                    ) {
                        Column(Modifier.fillMaxSize().padding(11.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Icon(if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null,
                                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp).size(24.dp))
                                }
                                if (chosen) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Column {
                                Text(item.name, maxLines = 1, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text(if (item.isDirectory) "Папка" else formatSize(item.file.length()),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 5.dp),
                verticalArrangement = Arrangement.spacedBy(if (shell == "Material Minimal") 1.dp else 5.dp)) {
                items(visibleItems, key = { it.file.absolutePath }) { item ->
                    val chosen = pane.selected.contains(item.file.absolutePath)
                    Surface(
                        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(if (shell == "Visual Cards") 14.dp else 9.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp,
                            if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth().combinedClickable(
                            onClick = {
                                if (pane.selected.isNotEmpty()) {
                                    if (chosen) pane.selected.remove(item.file.absolutePath) else pane.selected.add(item.file.absolutePath)
                                } else if (item.isDirectory) pane.path = item.file.absolutePath
                                else runCatching {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", item.file)
                                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "*/*"
                                    context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    })
                                }.onFailure { Toast.makeText(context, it.message ?: "Не удалось открыть файл", Toast.LENGTH_SHORT).show() }
                            },
                            onLongClick = { if (chosen) pane.selected.remove(item.file.absolutePath) else pane.selected.add(item.file.absolutePath) }
                        )
                    ) {
                        Row(Modifier.padding(horizontal = 9.dp, vertical = if (shell == "Material Minimal") 5.dp else 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Icon(if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null,
                                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp).size(21.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                Text(item.name, maxLines = 1, fontWeight = FontWeight.Medium,
                                    style = if (shell == "Material Minimal") MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
                                Text(if (item.isDirectory) "Папка" else formatSize(item.file.length()),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (chosen) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            else if (item.isDirectory) Icon(Icons.Rounded.ChevronRight, null)
                        }
                    }
                }
            }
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
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 5.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Surface(shape = RoundedCornerShape(12.dp),
                color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                Icon(icon, contentDescription = label, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(7.dp).size(19.dp))
            }
            Text(label, fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun EmptyState(title: String, detail: String) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(44.dp),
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
