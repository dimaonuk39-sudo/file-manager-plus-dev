package com.fmplus.dev.ui.screens

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.App
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.FileKinds
import com.fmplus.dev.data.model.RemoteEntry
import com.fmplus.dev.data.model.RemoteProfile
import com.fmplus.dev.data.model.RemoteType
import com.fmplus.dev.data.model.Storages
import com.fmplus.dev.data.net.RemoteClient
import com.fmplus.dev.data.net.RemoteClients
import com.fmplus.dev.data.prefs.SettingsRepository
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

// ============================================================================
// ViewModel списка профилей
// ============================================================================

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = App.instance.settings

    val profiles: StateFlow<List<RemoteProfile>> = repo.settings
        .map { it.remoteProfiles }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(profile: RemoteProfile) {
        viewModelScope.launch { repo.upsertProfile(profile) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repo.deleteProfile(id) }
    }
}

private fun typeIconRes(type: RemoteType): Int = when (type) {
    RemoteType.HTTP -> com.fmplus.dev.R.drawable.icon_folder_webdav
    RemoteType.WEBDAV -> com.fmplus.dev.R.drawable.icon_folder_webdav
    RemoteType.FTP, RemoteType.FTPS -> com.fmplus.dev.R.drawable.icon_folder_ftp
    RemoteType.SFTP -> com.fmplus.dev.R.drawable.icon_folder_sftp
    RemoteType.SMB -> com.fmplus.dev.R.drawable.icon_folder_lan
}

private fun typeColor(type: RemoteType): Color = when (type) {
    RemoteType.HTTP -> Color(0xFF1E88E5)
    RemoteType.WEBDAV -> Color(0xFF42A5F5)
    RemoteType.FTP, RemoteType.FTPS -> Color(0xFFFB8C00)
    RemoteType.SFTP -> Color(0xFF26A69A)
    RemoteType.SMB -> Color(0xFF8D6E63)
}

@Composable
fun RemoteScreen(
    vm: RemoteViewModel = viewModel(),
    onMenu: () -> Unit,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit
) {
    val profiles by vm.profiles.collectAsState()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<RemoteProfile?>(null) }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = "Доступ из сети",
                subtitle = "Удалённые подключения",
                onMenu = onMenu,
                onBack = onBack,
                actions = {
                    IconButton(onClick = { editing = newProfile(RemoteType.HTTP) }) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить подключение", tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                text = "Поддерживаются: HTTP/HTTPS (обычные веб-серверы, индексы каталогов, API), WebDAV, FTP, FTPS, SFTP, SMB/Samba. Для всех протоколов доступен анонимный вход (Anonymous / Guest).",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth().background(Color(0xFFFAFAFA)).padding(horizontal = 16.dp, vertical = 10.dp)
            )
            if (profiles.isEmpty()) {
                EmptyState(
                    title = "Нет подключений",
                    subtitle = "Нажмите «+» вверху, чтобы добавить FTP, SFTP, SMB, WebDAV или HTTP-сервер."
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(profiles, key = { it.id }) { profile ->
                        ProfileRow(
                            profile = profile,
                            onClick = { onOpenProfile(profile.id) },
                            onEdit = { editing = profile },
                            onDelete = { vm.delete(profile.id) }
                        )
                        Divider(color = DividerColor, modifier = Modifier.padding(start = 66.dp))
                    }
                }
            }
        }
    }

    editing?.let { profile ->
        ProfileEditorDialog(
            initial = profile,
            onDismiss = { editing = null },
            onSave = { p ->
                editing = null
                vm.save(p)
                Toast.makeText(context, "Профиль «${p.name}» сохранён", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

private fun newProfile(type: RemoteType): RemoteProfile = RemoteProfile(
    id = SettingsRepository.newProfileId(),
    name = "",
    type = type,
    host = "",
    port = type.defaultPort,
    path = "/",
    username = "",
    password = "",
    anonymous = false
)

@Composable
private fun ProfileRow(profile: RemoteProfile, onClick: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(typeColor(profile.type).copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(typeIconRes(profile.type)),
                contentDescription = null,
                modifier = Modifier.size(34.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(profile.name.ifBlank { profile.host }, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${profile.type.label} • ${profile.host}:${profile.port}${profile.path}",
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (profile.anonymous) "Анонимный вход" else "Пользователь: ${profile.username.ifBlank { "—" }}",
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = TextSecondary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Редактировать") },
                    leadingIcon = { Icon(Icons.Default.Edit, null) },
                    onClick = {
                        menu = false; onEdit()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Удалить", color = Color(0xFFD32F2F)) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFD32F2F)) },
                    onClick = {
                        menu = false; onDelete()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileEditorDialog(initial: RemoteProfile, onDismiss: () -> Unit, onSave: (RemoteProfile) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.type) }
    var host by remember { mutableStateOf(initial.host) }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var path by remember { mutableStateOf(initial.path) }
    var username by remember { mutableStateOf(initial.username) }
    var password by remember { mutableStateOf(initial.password) }
    var anonymous by remember { mutableStateOf(initial.anonymous) }
    var error by remember { mutableStateOf<String?>(null) }

    val isNew = initial.host.isBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Новое подключение" else "Редактирование подключения") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Протокол", fontSize = 12.sp, color = TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RemoteType.values().forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = {
                                val oldDefault = type.defaultPort
                                type = t
                                if (port.isBlank() || port.toIntOrNull() == oldDefault) port = t.defaultPort.toString()
                            },
                            label = { Text(t.label.substringBefore(" ("), fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название профиля") },
                    placeholder = { Text("Мой сервер") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Хост / IP") },
                    placeholder = { Text("192.168.1.10 или example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { v -> port = v.filter { it.isDigit() }.take(5) },
                        label = { Text("Порт") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        label = { Text("Начальный путь") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { anonymous = !anonymous }.padding(vertical = 2.dp)
                ) {
                    Checkbox(checked = anonymous, onCheckedChange = { anonymous = it })
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text("Анонимный вход", fontSize = 14.sp, color = TextPrimary)
                        Text("Anonymous / Guest — без логина и пароля", fontSize = 11.sp, color = TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Логин") },
                    placeholder = { Text(if (type == RemoteType.HTTP || type == RemoteType.WEBDAV) "guest" else "anonymous") },
                    singleLine = true,
                    enabled = !anonymous,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    enabled = !anonymous,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = Color(0xFFC62828), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val h = host.trim()
                val p = port.toIntOrNull()
                if (h.isBlank()) {
                    error = "Укажите хост или IP-адрес"
                } else if (p == null || p !in 1..65535) {
                    error = "Некорректный порт (1–65535)"
                } else {
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { "${type.label.substringBefore(" (")} $h" },
                            type = type,
                            host = h,
                            port = p,
                            path = path.trim().ifBlank { "/" }.let { if (it.startsWith("/")) it else "/$it" },
                            username = if (anonymous) "" else username.trim(),
                            password = if (anonymous) "" else password,
                            anonymous = anonymous
                        )
                    )
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

// ============================================================================
// ViewModel удалённого браузера
// ============================================================================

class RemoteBrowseViewModel(app: Application) : AndroidViewModel(app) {

    data class UiState(
        val profile: RemoteProfile? = null,
        val path: String = "/",
        val entries: List<RemoteEntry> = emptyList(),
        val connecting: Boolean = false,
        val connected: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
        val message: String? = null
    )

    private val _state = kotlinx.coroutines.flow.MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private var client: RemoteClient? = null
    private var currentProfileId: String? = null

    fun connect(profileId: String) {
        if (currentProfileId == profileId && client != null) return
        currentProfileId = profileId
        viewModelScope.launch {
            val profile = App.instance.settings.settings.first().remoteProfiles.firstOrNull { it.id == profileId }
            if (profile == null) {
                _state.value = UiState(error = "Профиль подключения не найден")
                return@launch
            }
            _state.value = UiState(profile = profile, path = profile.path.ifBlank { "/" }, connecting = true)
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    closeClient()
                    RemoteClients.open(profile)
                }
            }
            res.onSuccess { c ->
                client = c
                _state.value = _state.value.copy(connecting = false, connected = true)
                loadPath(_state.value.path)
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    connecting = false,
                    connected = false,
                    error = "Не удалось подключиться: ${e.message ?: "неизвестная ошибка"}"
                )
            }
        }
    }

    fun open(path: String) = loadPath(path)

    fun goUp() {
        val cur = _state.value.path
        if (cur.isNotEmpty() && cur != "/") loadPath(RemoteClients.parentPath(cur))
    }

    fun refresh() = loadPath(_state.value.path)

    private fun loadPath(path: String) {
        val c = client ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true)
            val res = withContext(Dispatchers.IO) { runCatching { c.list(path) } }
            res.onSuccess { list ->
                _state.value = _state.value.copy(path = path, entries = list, loading = false, error = null)
            }.onFailure { e ->
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Ошибка чтения каталога")
            }
        }
    }

    fun downloadToLocal(entry: RemoteEntry) {
        val c = client ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(Storages.primaryRoot, "Download")
                    if (!dir.exists() && !dir.mkdirs()) throw IOException("Нет доступа к папке Download")
                    val target = FileRepository.uniqueTarget(dir, entry.name)
                    target.outputStream().use { out -> c.download(entry.path, out) }
                    target.absolutePath
                }
            }
            res.onSuccess { p -> _state.value = _state.value.copy(message = "Скачано: $p") }
                .onFailure { e -> _state.value = _state.value.copy(message = "Ошибка скачивания: ${e.message}") }
        }
    }

    fun upload(uri: Uri, displayName: String?) {
        val c = client ?: return
        val resolver = getApplication<Application>().contentResolver
        val dir = _state.value.path
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val name = displayName?.takeIf { it.isNotBlank() } ?: "upload_${System.currentTimeMillis()}"
                    val input = resolver.openInputStream(uri) ?: throw IOException("Не удалось открыть выбранный файл")
                    input.use { c.upload(RemoteClients.childPath(dir, name), it) }
                    name
                }
            }
            res.onSuccess { name ->
                _state.value = _state.value.copy(message = "Загружено: $name")
                loadPath(dir)
            }.onFailure { e -> _state.value = _state.value.copy(message = "Ошибка загрузки: ${e.message}") }
        }
    }

    fun mkdir(name: String) = op("Папка создана: $name") { c ->
        c.mkdir(RemoteClients.childPath(_state.value.path, name))
    }

    fun rename(entry: RemoteEntry, newName: String) = op("Переименовано: $newName") { c ->
        c.rename(entry.path, RemoteClients.childPath(RemoteClients.parentPath(entry.path), newName))
    }

    fun delete(entry: RemoteEntry) = op("Удалено: ${entry.name}") { c ->
        c.delete(entry.path, entry.isDirectory)
    }

    private fun op(success: String, block: (RemoteClient) -> Unit) {
        val c = client ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { block(c) } }
            res.onSuccess {
                _state.value = _state.value.copy(message = success)
                loadPath(_state.value.path)
            }.onFailure { e ->
                _state.value = _state.value.copy(message = "Ошибка: ${e.message}")
            }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun disconnect() {
        closeClient()
        _state.value = UiState()
    }

    private fun closeClient() {
        runCatching { client?.close() }
        client = null
    }

    override fun onCleared() {
        closeClient()
        super.onCleared()
    }
}

private sealed interface RemoteDialog {
    data object NewFolder : RemoteDialog
    data class Rename(val entry: RemoteEntry) : RemoteDialog
    data class Delete(val entry: RemoteEntry) : RemoteDialog
}

@Composable
fun RemoteBrowseScreen(
    vm: RemoteBrowseViewModel = viewModel(),
    profileId: String,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<RemoteDialog?>(null) }

    LaunchedEffect(profileId) { vm.connect(profileId) }
    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.upload(uri, displayName(context, uri))
    }
    val leave: () -> Unit = {
        vm.disconnect()
        onBack()
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = state.profile?.name ?: "Подключение",
                subtitle = if (state.connected) "${state.profile?.type?.label?.substringBefore(" (") ?: ""} • ${state.path}"
                else state.profile?.type?.label ?: "",
                onBack = leave,
                actions = {
                    if (state.connected) {
                        IconButton(onClick = vm::refresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить", tint = Color.White)
                        }
                    }
                },
                menuItems = if (state.connected) listOf(
                    "Создать папку" to { dialog = RemoteDialog.NewFolder },
                    "Загрузить файл" to { uploadLauncher.launch(arrayOf("*/*")) },
                    "На уровень вверх" to { vm.goUp() },
                    "Обновить" to { vm.refresh() },
                    "Отключиться" to leave
                ) else emptyList()
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.connecting -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AccentOrange)
                    Spacer(Modifier.height(12.dp))
                    Text("Подключение к ${state.profile?.host ?: ""}…", color = TextSecondary, fontSize = 14.sp)
                }
                !state.connected -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(title = "Нет подключения", subtitle = state.error ?: "Подключение не установлено", modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { vm.connect(profileId) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F1F1F), contentColor = Color.White)
                    ) { Text("Повторить подключение") }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    if (state.loading) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = AccentOrange, trackColor = DividerColor)
                    }
                    state.error?.let { err ->
                        Surface(color = Color(0xFFFFEBEE), modifier = Modifier.fillMaxWidth()) {
                            Text(err, color = Color(0xFFC62828), fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                        }
                    }
                    if (state.entries.isEmpty() && !state.loading) {
                        EmptyState(title = "Папка пуста", subtitle = state.path)
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(state.entries, key = { it.path }) { entry ->
                                RemoteEntryRow(
                                    entry = entry,
                                    onClick = {
                                        if (entry.isDirectory) vm.open(entry.path) else vm.downloadToLocal(entry)
                                    },
                                    onDownload = { vm.downloadToLocal(entry) },
                                    onRename = { dialog = RemoteDialog.Rename(entry) },
                                    onDelete = { dialog = RemoteDialog.Delete(entry) }
                                )
                                Divider(color = DividerColor, modifier = Modifier.padding(start = 62.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        is RemoteDialog.NewFolder -> TextInputDialog(
            title = "Новая папка на сервере",
            label = "Имя папки",
            confirmLabel = "Создать",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                vm.mkdir(name)
            }
        )
        is RemoteDialog.Rename -> TextInputDialog(
            title = "Переименовать на сервере",
            label = "Новое имя",
            initial = d.entry.name,
            confirmLabel = "Переименовать",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                if (name != d.entry.name) vm.rename(d.entry, name)
            }
        )
        is RemoteDialog.Delete -> ConfirmDialog(
            title = "Удалить на сервере?",
            message = if (d.entry.isDirectory) "Папка «${d.entry.name}» и её содержимое будут удалены без возможности восстановления."
            else "Файл «${d.entry.name}» будет удалён без возможности восстановления.",
            confirmLabel = "Удалить",
            onDismiss = { dialog = null },
            onConfirm = { vm.delete(d.entry) }
        )
        null -> Unit
    }
}

private fun displayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment
    } catch (_: Throwable) {
        uri.lastPathSegment
    }
}

@Composable
private fun RemoteEntryRow(
    entry: RemoteEntry,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ItemIcon(kind = FileKinds.of(entry.name, entry.isDirectory), name = entry.name, isDirectory = entry.isDirectory, size = 32)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    if (entry.isDirectory) append("Папка")
                    else {
                        append(FileRepository.formatSize(entry.size))
                        append(" • нажмите, чтобы скачать в Download")
                    }
                },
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
                if (!entry.isDirectory) {
                    DropdownMenuItem(
                        text = { Text("Скачать в Download") },
                        onClick = {
                            menu = false; onDownload()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Переименовать") },
                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                    onClick = {
                        menu = false; onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Удалить", color = Color(0xFFD32F2F)) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFD32F2F)) },
                    onClick = {
                        menu = false; onDelete()
                    }
                )
            }
        }
    }
}
