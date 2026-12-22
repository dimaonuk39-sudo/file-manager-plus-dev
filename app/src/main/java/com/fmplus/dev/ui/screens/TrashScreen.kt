package com.fmplus.dev.ui.screens

import android.app.Application
import android.widget.Toast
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.App
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.FileKinds
import com.fmplus.dev.data.model.TrashItem
import com.fmplus.dev.ui.components.ConfirmDialog
import com.fmplus.dev.ui.components.EmptyState
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.components.ItemIcon
import com.fmplus.dev.ui.theme.DividerColor
import com.fmplus.dev.ui.theme.TextPrimary
import com.fmplus.dev.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TrashViewModel(app: Application) : AndroidViewModel(app) {

    data class UiState(
        val items: List<TrashItem> = emptyList(),
        val loading: Boolean = true,
        val message: String? = null
    )

    private val repo = App.instance.trash
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { repo.load() }
            _state.value = UiState(items = list, loading = false)
        }
    }

    fun restore(item: TrashItem) = act("Восстановлено: ${item.name}", "Не удалось восстановить") { repo.restore(item).map { } }

    fun deleteForever(item: TrashItem) = act("Удалено навсегда: ${item.name}", "Не удалось удалить") { repo.deleteForever(item) }

    fun emptyAll() = act("Корзина очищена", "Не удалось очистить корзину") { repo.empty().map { } }

    private fun act(success: String, failPrefix: String, block: () -> Result<Unit>) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { block() }
            res.onSuccess {
                Toast.makeText(getApplication(), success, Toast.LENGTH_SHORT).show()
                _state.value = UiState(loading = true)
                load()
            }.onFailure { e ->
                Toast.makeText(getApplication(), "$failPrefix: ${e.message}", Toast.LENGTH_LONG).show()
                load()
            }
        }
    }
}

@Composable
fun TrashScreen(
    vm: TrashViewModel = viewModel(),
    onMenu: () -> Unit,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsState()
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmItem by remember { mutableStateOf<TrashItem?>(null) }

    LaunchedEffect(Unit) { vm.load() }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = "Корзина",
                subtitle = "Элементов: ${state.items.size} • ${FileRepository.formatSize(state.items.sumOf { it.size })}",
                onMenu = onMenu,
                onBack = onBack,
                menuItems = if (state.items.isNotEmpty()) listOf("Очистить корзину" to { confirmEmpty = true }) else emptyList()
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color(0xFFFB8C00))
                state.items.isEmpty() -> EmptyState(
                    title = "Корзина пуста",
                    subtitle = "Удалённые файлы перемещаются сюда и могут быть восстановлены по исходному пути."
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.items, key = { it.id }) { item ->
                        TrashRow(item = item, onRestore = { vm.restore(item) }, onDelete = { confirmItem = item })
                        Divider(color = DividerColor, modifier = Modifier.padding(start = 62.dp))
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        ConfirmDialog(
            title = "Очистить корзину?",
            message = "Все файлы (${state.items.size} шт.) будут удалены без возможности восстановления.",
            confirmLabel = "Очистить",
            onDismiss = { confirmEmpty = false },
            onConfirm = { vm.emptyAll() }
        )
    }
    confirmItem?.let { item ->
        ConfirmDialog(
            title = "Удалить навсегда?",
            message = "«${item.name}» будет удалён без возможности восстановления.",
            confirmLabel = "Удалить навсегда",
            onDismiss = { confirmItem = null },
            onConfirm = { vm.deleteForever(item) }
        )
    }
}

@Composable
private fun TrashRow(item: TrashItem, onRestore: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ItemIcon(kind = FileKinds.of(item.name, item.isDirectory), size = 30)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Был: ${item.originalPath}",
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Удалён: ${FileRepository.formatDate(item.deletedAt)} • ${FileRepository.formatSize(item.size)}",
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRestore) {
            Icon(Icons.Default.RestoreFromTrash, contentDescription = "Восстановить", tint = Color(0xFF2E7D32))
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.DeleteForever, contentDescription = "Удалить навсегда", tint = Color(0xFFD32F2F))
        }
    }
}
