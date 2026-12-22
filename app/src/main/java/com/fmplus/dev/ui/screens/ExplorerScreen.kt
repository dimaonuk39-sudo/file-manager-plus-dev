package com.fmplus.dev.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.FileCategory
import com.fmplus.dev.data.model.FileItem
import com.fmplus.dev.data.model.FileKinds
import com.fmplus.dev.data.model.SortMode
import com.fmplus.dev.ui.components.ConfirmDialog
import com.fmplus.dev.ui.components.EmptyState
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.components.ItemIcon
import com.fmplus.dev.ui.components.TextInputDialog
import com.fmplus.dev.ui.theme.CrownOrange
import com.fmplus.dev.ui.theme.DividerColor
import com.fmplus.dev.ui.theme.Graphite
import com.fmplus.dev.ui.theme.TextPrimary
import com.fmplus.dev.ui.theme.TextSecondary
import java.io.File

private sealed interface ExplorerDialog {
    data object NewFolder : ExplorerDialog
    data object NewFile : ExplorerDialog
    data class Rename(val item: FileItem) : ExplorerDialog
    data class Delete(val item: FileItem) : ExplorerDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplorerScreen(
    vm: ExplorerViewModel = viewModel(),
    initialPath: String,
    initialCategory: FileCategory?,
    onMenu: () -> Unit,
    onBack: () -> Unit,
    onOpenEditor: (String) -> Unit
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) { vm.start(initialPath, initialCategory) }
    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    var dialog by remember { mutableStateOf<ExplorerDialog?>(null) }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            if (state.searchActive) {
                SearchTopBar(
                    query = state.query,
                    hint = "Поиск: ${state.currentDirName}",
                    onQueryChange = vm::onQueryChange,
                    onClose = vm::toggleSearch
                )
            } else {
                val menuItems = buildList<Pair<String, () -> Unit>> {
                    if (state.category == null) {
                        add("Создать папку" to { dialog = ExplorerDialog.NewFolder })
                        add("Создать файл" to { dialog = ExplorerDialog.NewFile })
                    }
                    val clip = state.clipboard
                    if (clip != null && state.category == null) {
                        add(
                            (if (clip.move) "Вставить (переместить): " else "Вставить (копировать): ") + clip.name to { vm.paste() }
                        )
                    }
                    add("Обновить" to { vm.reload() })
                }
                FmTopBar(
                    title = if (state.category != null) state.category!!.title else state.currentDirName,
                    subtitle = if (state.category != null) "Категория • ${state.items.size} элем." else state.path,
                    onBack = onBack,
                    actions = {
                        IconButton(onClick = vm::toggleSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Поиск", tint = Color.White)
                        }
                        SortButton(current = state.sortMode, onSelect = vm::setSortMode)
                    },
                    menuItems = menuItems
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.category == null && !state.searchActive) {
                Breadcrumbs(path = state.path, onNavigate = vm::open)
            }
            if (state.loading || state.searching) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = CrownOrange, trackColor = DividerColor)
            }
            val shown = if (state.searchActive) state.searchResults else state.items
            when {
                state.searchActive && state.query.isBlank() -> EmptyState(
                    title = "Поиск файлов",
                    subtitle = "Введите имя или часть имени файла. Поиск выполняется рекурсивно в «${state.currentDirName}»."
                )
                shown.isEmpty() && (state.loading || state.searching) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CrownOrange)
                }
                shown.isEmpty() -> EmptyState(
                    title = if (state.category != null) "Ничего не найдено" else if (state.searchActive) "Ничего не найдено" else "Папка пуста",
                    subtitle = when {
                        state.category != null -> "В этой категории пока нет файлов"
                        state.searchActive -> "Попробуйте изменить запрос"
                        else -> "Создайте папку или файл через меню ⋮"
                    }
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.path }) { item ->
                        FileRow(
                            item = item,
                            onClick = {
                                when {
                                    // Переход внутри того же экрана: без создания новой ViewModel и анимации перехода
                                    item.isDirectory -> vm.open(item.path)
                                    FileKinds.isEditable(item.name) -> onOpenEditor(item.path)
                                    else -> openFileExternally(context, item)
                                }
                            },
                            onRename = { dialog = ExplorerDialog.Rename(item) },
                            onCopy = { vm.copyToClipboard(item) },
                            onCut = { vm.cutToClipboard(item) },
                            onDelete = { dialog = ExplorerDialog.Delete(item) }
                        )
                        Divider(color = DividerColor, modifier = Modifier.padding(start = 62.dp))
                    }
                }
            }
            val clip = state.clipboard
            if (clip != null && !state.searchActive) {
                Surface(color = Color(0xFFFFF3E0), tonalElevation = 2.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = (if (clip.move) "Перемещение: " else "Буфер обмена: ") + clip.name,
                            fontSize = 13.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = vm::paste, enabled = state.category == null) { Text("Вставить") }
                        TextButton(onClick = vm::clearClipboard) { Text("Отмена") }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        is ExplorerDialog.NewFolder -> TextInputDialog(
            title = "Новая папка",
            label = "Имя папки",
            confirmLabel = "Создать",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                vm.createFolder(name)
            }
        )
        is ExplorerDialog.NewFile -> TextInputDialog(
            title = "Новый файл",
            label = "Имя файла",
            hint = "Например: notes.txt, index.html, config.json",
            confirmLabel = "Создать",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                vm.createFile(name)
            }
        )
        is ExplorerDialog.Rename -> TextInputDialog(
            title = "Переименовать",
            label = "Новое имя",
            initial = d.item.name,
            confirmLabel = "Сохранить",
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                if (name != d.item.name) vm.rename(d.item, name)
            }
        )
        is ExplorerDialog.Delete -> ConfirmDialog(
            title = "Удалить в корзину?",
            message = "«${d.item.name}» будет перемещён в корзину. Его можно будет восстановить.",
            confirmLabel = "В корзину",
            onDismiss = { dialog = null },
            onConfirm = { vm.deleteToTrash(d.item) }
        )
        null -> Unit
    }
}

@Composable
private fun SortButton(current: SortMode, onSelect: (SortMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.Sort, contentDescription = "Сортировка", tint = Color.White)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SortMode.values().forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (mode == current) {
                                Icon(Icons.Default.Check, null, tint = CrownOrange, modifier = Modifier.size(18.dp))
                            } else {
                                Spacer(Modifier.width(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(mode.label, fontWeight = if (mode == current) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(mode)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTopBar(query: String, hint: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    TopAppBar(
        title = {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                cursorBrush = SolidColor(CrownOrange),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(hint, color = Color(0xFF9E9E9E), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                }
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Закрыть поиск", tint = Color.White)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Graphite)
    )
}

@Composable
private fun Breadcrumbs(path: String, onNavigate: (String) -> Unit) {
    val segments = remember(path) {
        val list = ArrayList<Pair<String, String>>()
        list.add("/" to "/")
        var acc = ""
        path.split('/').filter { it.isNotEmpty() }.forEach {
            acc += "/$it"
            list.add(it to acc)
        }
        list
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFFAFAFA))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { index, (name, full) ->
            if (index > 0) {
                Text("/", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 2.dp))
            }
            val isCurrent = index == segments.lastIndex
            Text(
                text = name,
                fontSize = 13.sp,
                color = if (isCurrent) TextPrimary else Color(0xFF1565C0),
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = !isCurrent) { onNavigate(full) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
    Divider(color = DividerColor)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ItemIcon(kind = item.kind, name = item.name, isDirectory = item.isDirectory, size = 32)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (item.isDirectory) FileRepository.formatDate(item.lastModified)
                else "${FileRepository.formatSize(item.size)} • ${FileRepository.formatDate(item.lastModified)}",
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = TextSecondary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                ItemMenu(
                    onRename = onRename,
                    onCopy = onCopy,
                    onCut = onCut,
                    onDelete = onDelete,
                    onDismiss = { menuOpen = false }
                )
            }
        }
    }
}

@Composable
private fun ItemMenu(
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    DropdownMenuItem(
        text = { Text("Переименовать") },
        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
        onClick = {
            onDismiss(); onRename()
        }
    )
    DropdownMenuItem(
        text = { Text("Копировать") },
        leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
        onClick = {
            onDismiss(); onCopy()
        }
    )
    DropdownMenuItem(
        text = { Text("Переместить") },
        leadingIcon = { Icon(Icons.Default.DriveFileMove, null) },
        onClick = {
            onDismiss(); onCut()
        }
    )
    DropdownMenuItem(
        text = { Text("Удалить в корзину", color = Color(0xFFD32F2F)) },
        leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFD32F2F)) },
        onClick = {
            onDismiss(); onDelete()
        }
    )
}

/** Открытие файла во внешнем приложении через FileProvider. */
fun openFileExternally(context: Context, item: FileItem) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(item.path))
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, FileRepository.mimeOf(item.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(Intent.createChooser(intent, "Открыть с помощью").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "Не удалось открыть файл: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
