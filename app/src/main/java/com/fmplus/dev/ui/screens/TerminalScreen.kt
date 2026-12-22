package com.fmplus.dev.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.App
import com.fmplus.dev.data.model.Storages
import com.fmplus.dev.data.prefs.AppSettings
import com.fmplus.dev.data.terminal.TermOptions
import com.fmplus.dev.data.terminal.TerminalEngine
import com.fmplus.dev.ui.components.FmTopBar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TerminalViewModel(app: Application) : AndroidViewModel(app) {

    enum class LineKind { INPUT, OUTPUT, ERROR }

    data class TermLine(val id: Long, val text: String, val kind: LineKind)

    data class UiState(
        val lines: List<TermLine> = emptyList(),
        val cwd: String = Storages.primaryRoot,
        val busy: Boolean = false,
        val history: List<String> = emptyList()
    )

    private val engine = TerminalEngine(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var nextId = 1L
    private var histIndex = -1

    init {
        append("File Manager+ Dev Edition — встроенный терминал\nВведите help для списка доступных команд.", LineKind.OUTPUT)
    }

    private fun append(text: String, kind: LineKind) {
        _state.update { it.copy(lines = it.lines + TermLine(nextId++, text, kind)) }
    }

    fun clearOutput() {
        _state.update { it.copy(lines = emptyList()) }
    }

    fun submit(raw: String, opts: TermOptions) {
        val cmd = raw.trim()
        if (cmd.isEmpty() || _state.value.busy) return
        append("$ $cmd", LineKind.INPUT)
        histIndex = -1
        _state.update { it.copy(busy = true, history = (it.history + cmd).takeLast(100)) }
        viewModelScope.launch {
            val out = engine.execute(cmd, opts)
            if (out.clear) {
                _state.update { it.copy(lines = emptyList(), busy = false, cwd = engine.cwd) }
                return@launch
            }
            if (out.text.isNotBlank()) {
                val isError = out.text.startsWith("Ошибка") || out.text.startsWith("curl:") ||
                    out.text.startsWith("http:") || out.text.startsWith("mkdir:") || out.text.startsWith("rm:") ||
                    out.text.startsWith("cd:") || out.text.startsWith("ls:") || out.text.startsWith("cat:") ||
                    out.text.startsWith("shizuku:")
                append(out.text, if (isError) LineKind.ERROR else LineKind.OUTPUT)
            }
            _state.update { it.copy(busy = false, cwd = engine.cwd) }
        }
    }

    /** Предыдущая команда из истории (стрелка вверх). */
    fun prevCommand(): String? {
        val history = _state.value.history
        if (history.isEmpty()) return null
        histIndex = when {
            histIndex == -1 -> history.lastIndex
            histIndex > 0 -> histIndex - 1
            else -> 0
        }
        return history[histIndex]
    }

    /** Следующая команда из истории (стрелка вниз). */
    fun nextCommand(): String {
        val history = _state.value.history
        if (history.isEmpty() || histIndex == -1) return ""
        return if (histIndex < history.lastIndex) {
            histIndex++
            history[histIndex]
        } else {
            histIndex = -1
            ""
        }
    }
}

private val QUICK_COMMANDS = listOf(
    "ls -l", "pwd", "cd /sdcard", "cd /", "help", "whoami",
    "getprop ro.product.model", "pm list packages", "shizuku status",
    "curl https://example.com", "clear"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    vm: TerminalViewModel = viewModel(),
    onMenu: () -> Unit,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsState()
    val settings by App.instance.settings.settings.collectAsState(initial = AppSettings())
    val opts = remember(settings) {
        TermOptions(
            rootEnabled = settings.rootEnabled,
            useRoot = settings.useRoot,
            httpLogging = settings.httpLogging,
            shizukuLogging = settings.shizukuLogging
        )
    }
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.lines.size) {
        if (state.lines.isNotEmpty()) listState.animateScrollToItem(state.lines.lastIndex)
    }

    val send: () -> Unit = {
        if (input.isNotBlank() && !state.busy) {
            vm.submit(input, opts)
            input = ""
        }
    }

    Scaffold(
        containerColor = Color(0xFF121212),
        topBar = {
            FmTopBar(
                title = "Терминал",
                subtitle = if (state.busy) "${state.cwd} • выполняется…" else "sh • ${state.cwd}",
                onMenu = onMenu,
                onBack = onBack,
                actions = {
                    IconButton(onClick = vm::clearOutput) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Очистить вывод", tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF121212))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                items(state.lines, key = { it.id }) { line ->
                    Text(
                        text = line.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = when (line.kind) {
                            TerminalViewModel.LineKind.INPUT -> Color(0xFFFFD54F)
                            TerminalViewModel.LineKind.OUTPUT -> Color(0xFFE0E0E0)
                            TerminalViewModel.LineKind.ERROR -> Color(0xFFEF5350)
                        },
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
            // Быстрые команды
            LazyRow(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF1A1A1A)).padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                items(QUICK_COMMANDS) { cmd ->
                    AssistChip(
                        onClick = {
                            if (!state.busy) vm.submit(cmd, opts)
                        },
                        label = {
                            Text(
                                cmd,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = Color(0xFFE0E0E0)
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(containerColor = Color(0xFF2A2A2A)),
                        border = null,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }
            // Строка ввода
            Surface(color = Color(0xFF1E1E1E)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$", color = Color(0xFF66BB6A), fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                        cursorBrush = SolidColor(Color(0xFF66BB6A)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (input.isEmpty()) {
                                Text("команда…", color = Color(0xFF757575), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                            }
                            inner()
                        }
                    )
                    IconButton(onClick = { vm.prevCommand()?.let { input = it } }, enabled = state.history.isNotEmpty()) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Предыдущая команда", tint = Color(0xFFBDBDBD))
                    }
                    IconButton(onClick = { input = vm.nextCommand() }, enabled = state.history.isNotEmpty()) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Следующая команда", tint = Color(0xFFBDBDBD))
                    }
                    IconButton(onClick = send, enabled = input.isNotBlank() && !state.busy) {
                        Icon(
                            Icons.Default.Send,
                            contentDescription = "Выполнить",
                            tint = if (input.isNotBlank() && !state.busy) Color(0xFF66BB6A) else Color(0xFF616161)
                        )
                    }
                }
            }
        }
    }
}
