package com.fmplus.dev.ui.screens

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fmplus.dev.App
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.FileCategory
import com.fmplus.dev.data.model.FileItem
import com.fmplus.dev.data.model.SortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class ExplorerViewModel(app: Application) : AndroidViewModel(app) {

    data class Clipboard(val path: String, val name: String, val move: Boolean)

    data class UiState(
        val path: String = "",
        val category: FileCategory? = null,
        val items: List<FileItem> = emptyList(),
        val loading: Boolean = true,
        val searchActive: Boolean = false,
        val query: String = "",
        val searchResults: List<FileItem> = emptyList(),
        val searching: Boolean = false,
        val sortMode: SortMode = SortMode.NAME_ASC,
        val showHidden: Boolean = false,
        val showSystem: Boolean = false,
        val clipboard: Clipboard? = null,
        val message: String? = null
    ) {
        val currentDirName: String
            get() = File(path).name.ifEmpty { path.ifEmpty { "/" } }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val settingsRepo = App.instance.settings
    private val trashRepo = App.instance.trash
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var started = false

    init {
        viewModelScope.launch {
            settingsRepo.settings.collect { s ->
                val prev = _state.value
                _state.update {
                    it.copy(sortMode = s.sortMode, showHidden = s.showHidden, showSystem = s.showSystem)
                }
                val flagsChanged = prev.showHidden != s.showHidden || prev.showSystem != s.showSystem
                // Смена сортировки не требует повторного чтения каталога — сортируем уже загруженный список.
                if (started && flagsChanged) {
                    if (prev.searchActive && prev.query.isNotBlank()) runSearch(prev.query)
                    else launchLoad()
                }
            }
        }
    }

    /** Первичная загрузка (вызывается из LaunchedEffect один раз на экран). */
    fun start(path: String, category: FileCategory?) {
        if (started) return
        started = true
        _state.update { it.copy(path = path, category = category) }
        launchLoad()
    }

    fun reload() {
        if (_state.value.searchActive && _state.value.query.isNotBlank()) runSearch(_state.value.query) else launchLoad()
    }

    /** Переход в другой каталог (хлебные крошки). */
    fun open(path: String) {
        searchJob?.cancel()
        _state.update {
            it.copy(
                path = path,
                category = null,
                searchActive = false,
                query = "",
                searchResults = emptyList(),
                searching = false
            )
        }
        launchLoad()
    }

    private fun launchLoad() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val s = _state.value
            _state.update { it.copy(loading = true) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (s.category != null) {
                        val scanned = FileRepository.scanCategory(getApplication(), s.category, s.showHidden, s.showSystem)
                        if (s.category == FileCategory.RECENT) scanned.sortedByDescending { it.lastModified }
                        else FileRepository.sort(scanned, s.sortMode)
                    } else {
                        val dir = File(s.path)
                        if (!dir.exists()) throw IOException("Каталог не существует: ${s.path}")
                        if (!dir.isDirectory) throw IOException("Это не каталог")
                        if (!dir.canRead()) throw IOException("Нет доступа к каталогу")
                        FileRepository.sort(FileRepository.list(dir, s.showHidden, s.showSystem), s.sortMode)
                    }
                }
            }
            result.onSuccess { list ->
                _state.update { it.copy(items = list, loading = false) }
            }.onFailure { e ->
                _state.update { it.copy(items = emptyList(), loading = false, message = e.message ?: "Ошибка чтения каталога") }
            }
        }
    }

    // ------------------------------------------------------------- поиск

    fun toggleSearch() {
        val active = _state.value.searchActive
        searchJob?.cancel()
        _state.update {
            it.copy(
                searchActive = !active,
                query = "",
                searchResults = emptyList(),
                searching = false
            )
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.update { it.copy(searchResults = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(250)
            runSearch(query)
        }
    }

    private fun runSearch(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(searching = true) }
            val s = _state.value
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val root = File(s.path.ifBlank { "/" })
                    val found = FileRepository.search(root, query, s.showHidden, s.showSystem)
                    FileRepository.sort(found, s.sortMode)
                }
            }
            result.onSuccess { list ->
                _state.update { st ->
                    if (st.query == query) st.copy(searchResults = list, searching = false) else st
                }
            }.onFailure { e ->
                _state.update { it.copy(searchResults = emptyList(), searching = false, message = e.message ?: "Ошибка поиска") }
            }
        }
    }

    // ------------------------------------------------------------ сортировка

    fun setSortMode(mode: SortMode) {
        val s = _state.value
        if (s.sortMode == mode) return
        // Мгновенная сортировка уже загруженного списка без повторного чтения диска.
        _state.update { st ->
            val sorted = if (st.category == FileCategory.RECENT) st.items.sortedByDescending { it.lastModified }
            else FileRepository.sort(st.items, mode)
            val sortedSearch = if (st.searchResults.isEmpty()) st.searchResults else if (st.category == FileCategory.RECENT) st.searchResults.sortedByDescending { it.lastModified } else FileRepository.sort(st.searchResults, mode)
            st.copy(sortMode = mode, items = sorted, searchResults = sortedSearch)
        }
        viewModelScope.launch { settingsRepo.setSortMode(mode) }
    }

    // ------------------------------------------------------------- операции

    fun createFolder(name: String) = perform("Папка создана") { dir -> FileRepository.createDir(dir, name).map { } }

    fun createFile(name: String) = perform("Файл создан") { dir -> FileRepository.createFile(dir, name).map { } }

    fun rename(item: FileItem, newName: String) = perform("Переименовано") { _ ->
        FileRepository.rename(File(item.path), newName).map { }
    }

    fun deleteToTrash(item: FileItem) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { trashRepo.moveToTrash(File(item.path)) }
            result.onSuccess {
                toast("«${item.name}» перемещён в корзину")
                reload()
            }.onFailure { e ->
                toast("Не удалось удалить: ${e.message}")
            }
        }
    }

    fun copyToClipboard(item: FileItem) {
        _state.update { it.copy(clipboard = Clipboard(item.path, item.name, move = false)) }
        toast("Скопировано в буфер: ${item.name}")
    }

    fun cutToClipboard(item: FileItem) {
        _state.update { it.copy(clipboard = Clipboard(item.path, item.name, move = true)) }
        toast("Перемещение: ${item.name}")
    }

    fun clearClipboard() {
        _state.update { it.copy(clipboard = null) }
    }

    fun paste() {
        val clip = _state.value.clipboard ?: return
        val dstPath = _state.value.path
        if (_state.value.category != null) {
            toast("Вставка недоступна в категориях")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val src = File(clip.path)
                if (!src.exists()) {
                    Result.failure<File>(IOException("Исходный элемент больше не существует"))
                } else {
                    val dst = File(dstPath)
                    if (clip.move) FileRepository.move(src, dst) else FileRepository.copy(src, dst)
                }
            }
            result.onSuccess { target ->
                toast((if (clip.move) "Перемещено: " else "Скопировано: ") + target.name)
                if (clip.move) _state.update { it.copy(clipboard = null) }
                reload()
            }.onFailure { e ->
                toast("Ошибка вставки: ${e.message}")
            }
        }
    }

    private fun perform(successMessage: String, block: (File) -> Result<Unit>) {
        val dir = File(_state.value.path)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { block(dir) }
            result.onSuccess {
                toast(successMessage)
                reload()
            }.onFailure { e -> toast(e.message ?: "Операция не выполнена") }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun toast(text: String) {
        Toast.makeText(getApplication(), text, Toast.LENGTH_SHORT).show()
    }
}
