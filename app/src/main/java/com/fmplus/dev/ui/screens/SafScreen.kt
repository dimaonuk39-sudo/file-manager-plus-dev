package com.fmplus.dev.ui.screens

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.App
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.FileKinds
import com.fmplus.dev.ui.components.ConfirmDialog
import com.fmplus.dev.ui.components.EmptyState
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.components.ItemIcon
import com.fmplus.dev.ui.components.TextInputDialog
import com.fmplus.dev.ui.theme.AccentOrange
import com.fmplus.dev.ui.theme.DividerColor
import com.fmplus.dev.ui.theme.TextPrimary
import com.fmplus.dev.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class SafViewModel(app: Application) : AndroidViewModel(app) {

    data class SafEntry(
        val uri: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long
    )

    data class UiState(
        val treeUri: String? = null,
        val stack: List<Pair<String, String>> = emptyList(),
        val entries: List<SafEntry> = emptyList(),
        val loading: Boolean = true,
        val message: String? = null
    )

    private val repo = App.instance.settings
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uri = repo.settings.first().safTreeUri
            if (uri.isNullOrBlank()) {
                _state.update { it.copy(loading = false) }
            } else {
                _state.update { it.copy(treeUri = uri) }
                loadDir(uri, resetStack = true)
            }
        }
    }

    fun setTree(uriString: String) {
        viewModelScope.launch {
            repo.setSafTree(uriString)
            _state.update { it.copy(treeUri = uriString, stack = emptyList(), entries = emptyList()) }
            loadDir(uriString, resetStack = true)
        }
    }

    fun clearTree() {
        viewModelScope.launch {
            repo.setSafTree(null)
            _state.value = UiState(loading = false)
        }
    }

    private fun openDoc(uri: String): DocumentFile? =
        DocumentFile.fromSingleUri(getApplication(), Uri.parse(uri))

    private fun treeDoc(uri: String): DocumentFile? =
        DocumentFile.fromTreeUri(getApplication(), Uri.parse(uri))

    fun openDir(entry: SafEntry) = loadDir(entry.uri, addToStack = true)

    fun goUp() {
        val st = _state.value
        if (st.stack.size > 1) loadDir(st.stack[st.stack.size - 2].second, replaceWithParent = true)
    }

    fun refresh() {
        _state.value.stack.lastOrNull()?.let { loadDir(it.second, keepStack = true) }
    }

    private fun loadDir(
        uriString: String,
        resetStack: Boolean = false,
        addToStack: Boolean = false,
        replaceWithParent: Boolean = false,
        keepStack: Boolean = false
    ) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = treeDoc(uriString) ?: throw IOException("Нет доступа к выбранной папке SAF")
                    if (!dir.isDirectory) throw IOException("Выбранный объект не является папкой")
                    val name = dir.name ?: "Папка"
                    val entries = dir.listFiles().map { f ->
                        SafEntry(
                            uri = f.uri.toString(),
                            name = f.name ?: "(без имени)",
                            isDirectory = f.isDirectory,
                            size = f.length(),
                            lastModified = f.lastModified()
                        )
                    }.sortedWith(compareByDescending<SafEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                    name to entries
                }
            }
            res.onSuccess { (name, list) ->
                _state.update { st ->
                    val stack = when {
                        resetStack -> listOf(name to uriString)
                        keepStack -> st.stack
                        addToStack -> st.stack + (name to uriString)
                        replaceWithParent -> st.stack.dropLast(1)
                        else -> st.stack
                    }
                    st.copy(stack = stack, entries = list, loading = false)
                }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, message = e.message ?: "Ошибка SAF") }
            }
        }
    }

    fun createFolder(name: String) = op("Папка создана") { dir ->
        if (dir.findFile(name) != null) throw IOException("«$name» уже существует")
        dir.createDirectory(name) ?: throw IOException("Поставщик документа не разрешил создание папки")
    }

    fun createFile(name: String) = op("Файл создан") { dir ->
        if (dir.findFile(name) != null) throw IOException("«$name» уже существует")
        dir.createFile(FileRepository.mimeOf(name), name) ?: throw IOException("Поставщик документа не разрешил создание файла")
    }

    fun delete(entry: SafEntry) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val doc = openDoc(entry.uri) ?: throw IOException("Документ не найден")
                    if (!doc.delete()) throw IOException("Не удалось удалить «${entry.name}»")
                }
            }
            res.onSuccess {
                _state.update { it.copy(message = "Удалено: ${entry.name}") }
                refresh()
            }.onFailure { e -> _state.update { it.copy(message = "Ошибка: ${e.message}") } }
        }
    }

    private fun op(success: String, block: (DocumentFile) -> Unit) {
        val currentUri = _state.value.stack.lastOrNull()?.second ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = treeDoc(currentUri) ?: throw IOException("Нет доступа к папке")
                    block(dir)
                }
            }
            res.onSuccess {
                _state.update { it.copy(message = success) }
                refresh()
            }.onFailure { e -> _state.update { it.copy(message = "Ошибка: ${e.message}") } }
        }
    }

    fun readText(entry: SafEntry): String {
        val ctx = getApplication<Application>()
        return ctx.contentResolver.openInputStream(Uri.parse(entry.uri))?.use { input ->
            val bytes = input.readBytes()
            if (bytes.size > 1024 * 1024) throw IOException("Файл больше 1 МБ — слишком большой для встроенного просмотра")
            String(bytes, Charsets.UTF_8)
        } ?: throw IOException("Не удалось открыть файл")
    }

    fun writeText(entry: SafEntry, text: String): Result<Unit> = runCatching {
        val ctx = getApplication<Application>()
        val out = ctx.contentResolver.openOutputStream(Uri.parse(entry.uri), "wt")
            ?: throw IOException("Нет доступа на запись")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
}

private sealed interface SafDialog {
    data object NewFolder : SafDialog
    data object NewFile : SafDialog
    data class Delete(val entry: SafViewModel.SafEntry) : SafDialog
    data class Edit(val entry: SafViewModel.SafEntry) : SafDialog
}

@Composable
fun SafScreen(
    vm: SafViewModel = viewModel(),
    onMenu: () -> Unit,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<SafDialog?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            vm.setTree(uri.toString())
        }
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = "SAF-хранилище",
                subtitle = when {
                    state.treeUri == null -> "Storage Access Framework"
                    state.stack.isNotEmpty() -> "Документов: ${state.entries.size} • ${state.stack.joinToString("/") { it.first }}"
                    else -> "Storage Access Framework"
                },
                onMenu = onMenu,
                onBack = onBack,
                actions = {
                    if (state.treeUri != null) {
                        IconButton(onClick = vm::refresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить", tint = Color.White)
                        }
                        IconButton(onClick = { dialog = SafDialog.NewFolder }) {
                            Icon(Icons.Default.Add, contentDescription = "Создать папку", tint = Color.White)
                        }
                    }
                },
                menuItems = if (state.treeUri != null) listOf(
                    "Создать папку" to { dialog = SafDialog.NewFolder },
                    "Создать файл" to { dialog = SafDialog.NewFile },
                    "На уровень вверх" to { vm.goUp() },
                    "Выбрать другую папку" to { picker.launch(null) },
                    "Забыть папку" to { vm.clearTree() }
                ) else emptyList()
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.treeUri == null -> Column(
                    Modifier.align(Alignment.Center).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Папка не выбрана", fontSize = 16.sp, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Storage Access Framework позволяет работать с файлами через системный выбор папки — без разрешения MANAGE_EXTERNAL_STORAGE.",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { picker.launch(null) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F1F1F), contentColor = Color.White)
                    ) { Text("Выбрать папку") }
                }
                state.loading && state.entries.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = AccentOrange)
                state.entries.isEmpty() -> EmptyState(title = "Папка пуста", subtitle = "Создайте папку или файл через меню ⋮")
                else -> Column(Modifier.fillMaxSize()) {
                    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = AccentOrange, trackColor = DividerColor)
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(state.entries, key = { it.uri }) { entry ->
                            SafRow(
                                entry = entry,
                                onClick = {
                                    when {
                                        entry.isDirectory -> vm.openDir(entry)
                                        FileKinds.isEditable(entry.name) -> dialog = SafDialog.Edit(entry)
                                        else -> openSafExternally(context, entry)
                                    }
                                },
                                onDelete = { dialog = SafDialog.Delete(entry) }
                            )
                            Divider(color = DividerColor, modifier = Modifier.padding(start = 62.dp))
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        is SafDialog.NewFolder -> TextInputDialog(
            title = "Новая папка (SAF)",
            label = "Имя папки",
            confirmLabel = "Создать",
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                vm.createFolder(it)
            }
        )
        is SafDialog.NewFile -> TextInputDialog(
            title = "Новый файл (SAF)",
            label = "Имя файла",
            hint = "Например: notes.txt",
            confirmLabel = "Создать",
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                vm.createFile(it)
            }
        )
        is SafDialog.Delete -> ConfirmDialog(
            title = "Удалить документ?",
            message = "«${d.entry.name}» будет удалён безвозвратно.",
            confirmLabel = "Удалить",
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                vm.delete(d.entry)
            }
        )
        is SafDialog.Edit -> SafEditDialog(entry = d.entry, vm = vm, onDismiss = { dialog = null })
        null -> Unit
    }
}

@Composable
private fun SafRow(entry: SafViewModel.SafEntry, onClick: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ItemIcon(kind = FileKinds.of(entry.name, entry.isDirectory), name = entry.name, isDirectory = entry.isDirectory, size = 32)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (entry.isDirectory) "Папка" else "${Repository.formatSize(entry.size)} • ${Repository.formatDate(entry.lastModified)}",
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = TextSecondary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Удалить", color = Color(0xFFD32F2F)) },
                    onClick = {
                        menu = false; onDelete()
                    }
                )
            }
        }
    }
}

private object Repository {
    fun formatSize(bytes: Long) = FileRepository.formatSize(bytes)
    fun formatDate(ms: Long) = FileRepository.formatDate(ms)
}

private fun openSafExternally(context: android.content.Context, entry: SafViewModel.SafEntry) {
    try {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(entry.uri), FileRepository.mimeOf(entry.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(Intent.createChooser(intent, "Открыть с помощью").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "Не удалось открыть файл: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun SafEditDialog(entry: SafViewModel.SafEntry, vm: SafViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember(entry.uri) { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(entry.uri) {
        val res = withContext(Dispatchers.Default) { runCatching { vm.readText(entry) } }
        res.onSuccess { text = it }.onFailure { error = it.message }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                when {
                    error != null -> Text("Не удалось открыть: $error", color = Color(0xFFC62828), fontSize = 13.sp)
                    text == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentOrange)
                    }
                    else -> Box(Modifier.fillMaxWidth().height(260.dp).verticalScroll(rememberScrollState())) {
                        BasicTextField(
                            value = text.orEmpty(),
                            onValueChange = { text = it },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp, color = TextPrimary),
                            cursorBrush = SolidColor(AccentOrange),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val res = vm.writeText(entry, text.orEmpty())
                    res.onSuccess {
                        Toast.makeText(context, "Сохранено", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }.onFailure { Toast.makeText(context, "Ошибка: ${it.message}", Toast.LENGTH_LONG).show() }
                },
                enabled = text != null && error == null
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
