package com.fmplus.dev.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.ui.components.ConfirmDialog
import com.fmplus.dev.ui.components.EmptyState
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.theme.AccentOrange
import com.fmplus.dev.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Встроенный текстовый/кодовый редактор с моноширинным шрифтом. */
@Composable
fun EditorScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(path) { File(path) }

    var text by remember { mutableStateOf("") }
    var original by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

    val dirty = !loading && loadError == null && text != original

    LaunchedEffect(path) {
        val res = withContext(Dispatchers.IO) { runCatching { FileRepository.readText(file) } }
        res.onSuccess {
            text = it
            original = it
            loading = false
        }.onFailure {
            loadError = it.message ?: "Ошибка чтения"
            loading = false
        }
    }

    val language = remember(path) { languageOf(file.name) }
    val lineCount = remember(text) { if (text.isEmpty()) 1 else text.count { it == '\n' } + 1 }
    // Размер в UTF-8 считаем один раз на изменение текста, а не при каждой перерисовке
    val textSize = remember(text) { FileRepository.formatSize(text.toByteArray(Charsets.UTF_8).size.toLong()) }

    val save: () -> Unit = {
        if (!saving && dirty) {
            saving = true
            scope.launch {
                val res = withContext(Dispatchers.IO) { FileRepository.writeText(file, text) }
                saving = false
                res.onSuccess {
                    original = text
                    Toast.makeText(context, "Файл сохранён", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Ошибка сохранения: ${it.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val tryExit: () -> Unit = {
        if (dirty) showExitDialog = true else onBack()
    }

    BackHandler(enabled = dirty) { showExitDialog = true }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = file.name,
                subtitle = "$language • строк: $lineCount • $textSize${if (dirty) " • изменён" else ""}",
                onBack = tryExit,
                actions = {
                    IconButton(onClick = save, enabled = dirty && !saving) {
                        Icon(
                            Icons.Default.Save,
                            contentDescription = "Сохранить",
                            tint = if (dirty) Color.White else Color(0xFF616161)
                        )
                    }
                },
                menuItems = listOf(
                    "Сохранить" to save,
                    "Обновить с диска" to {
                        if (dirty) {
                            Toast.makeText(context, "Есть несохранённые изменения", Toast.LENGTH_SHORT).show()
                        } else {
                            loading = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { FileRepository.readText(file) } }
                                res.onSuccess {
                                    text = it; original = it
                                }.onFailure {
                                    Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show()
                                }
                                loading = false
                            }
                        }
                    }
                )
            )
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFFFAFAFA))
        ) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = AccentOrange)
                loadError != null -> EmptyState(title = "Не удалось открыть файл", subtitle = loadError.orEmpty())
                else -> BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = TextPrimary
                    ),
                    cursorBrush = SolidColor(AccentOrange),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
        }
    }

    if (showExitDialog) {
        ConfirmDialog(
            title = "Выйти без сохранения?",
            message = "В файле «${file.name}» есть несохранённые изменения.",
            confirmLabel = "Выйти",
            onDismiss = { showExitDialog = false },
            onConfirm = onBack
        )
    }
}

private fun languageOf(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "json" -> "JSON"
    "html", "htm" -> "HTML"
    "sh", "bash", "zsh" -> "Shell (SH)"
    "js", "mjs", "cjs" -> "JavaScript"
    "ts" -> "TypeScript"
    "xml" -> "XML"
    "kt", "kts" -> "Kotlin"
    "java" -> "Java"
    "py" -> "Python"
    "css" -> "CSS"
    "yml", "yaml" -> "YAML"
    "md" -> "Markdown"
    "txt", "text", "log" -> "Текст"
    "conf", "cfg", "ini", "properties", "toml" -> "Конфигурация"
    "" -> "Текст"
    else -> name.substringAfterLast('.').uppercase(Locale.ROOT)
}
