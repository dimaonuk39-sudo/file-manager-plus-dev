package com.fmplus.dev.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.data.model.HttpResult
import com.fmplus.dev.data.net.HttpRepository
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.theme.AccentOrange
import com.fmplus.dev.ui.theme.DividerColor
import com.fmplus.dev.ui.theme.TextPrimary
import com.fmplus.dev.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HttpViewModel : ViewModel() {

    data class UiState(
        val method: String = "GET",
        val url: String = "https://httpbin.org/get",
        val headersText: String = "",
        val body: String = "",
        val sending: Boolean = false,
        val result: HttpResult? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun setMethod(value: String) = _state.update { it.copy(method = value) }
    fun setUrl(value: String) = _state.update { it.copy(url = value) }
    fun setHeaders(value: String) = _state.update { it.copy(headersText = value) }
    fun setBody(value: String) = _state.update { it.copy(body = value) }

    fun send(logging: Boolean) {
        val s = _state.value
        if (s.sending) return
        if (s.url.isBlank()) {
            _state.update { it.copy(error = "Укажите URL запроса") }
            return
        }
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            val headers = parseHeaders(s.headersText)
            val body = s.body.takeIf { s.method != "GET" && s.method != "HEAD" && it.isNotEmpty() }
            val res = withContext(Dispatchers.IO) {
                HttpRepository.execute(s.method, s.url.trim(), headers, body, logging)
            }
            res.onSuccess { r ->
                _state.update { it.copy(sending = false, result = r) }
            }.onFailure { e ->
                _state.update { it.copy(sending = false, result = null, error = e.message ?: "Ошибка запроса") }
            }
        }
    }

    fun clearResponse() = _state.update { it.copy(result = null, error = null) }

    companion object {
        /** Заголовки из текста «Key: Value» (по одному в строке). */
        fun parseHeaders(text: String): List<Pair<String, String>> =
            text.lines().mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
            }
    }
}

private val HTTP_METHODS = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HttpClientScreen(
    vm: HttpViewModel = viewModel(),
    onMenu: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    var showResponseHeaders by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = "HTTP / HTTPS клиент",
                subtitle = "OkHttp • ${state.method}",
                onMenu = onMenu,
                onBack = onBack,
                menuItems = listOf("Очистить ответ" to { vm.clearResponse() })
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Метод
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(HTTP_METHODS) { m ->
                    FilterChip(
                        selected = state.method == m,
                        onClick = { vm.setMethod(m) },
                        label = {
                            Text(
                                m,
                                fontWeight = if (state.method == m) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentOrange,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            OutlinedTextField(
                value = state.url,
                onValueChange = vm::setUrl,
                label = { Text("URL запроса") },
                placeholder = { Text("https://example.com/api") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = state.headersText,
                onValueChange = vm::setHeaders,
                label = { Text("Заголовки (Key: Value, по одному в строке)") },
                placeholder = { Text("Authorization: Bearer ...\nAccept: application/json") },
                minLines = 2,
                maxLines = 6,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                modifier = Modifier.fillMaxWidth()
            )

            val bodyEnabled = state.method != "GET" && state.method != "HEAD"
            OutlinedTextField(
                value = state.body,
                onValueChange = vm::setBody,
                enabled = bodyEnabled,
                label = { Text(if (bodyEnabled) "Тело запроса" else "Тело запроса (не используется для ${state.method})") },
                placeholder = { Text("{\"key\": \"value\"}") },
                minLines = 3,
                maxLines = 8,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { vm.send(logging = com.fmplus.dev.App.httpLogging) },
                enabled = !state.sending,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F1F1F), contentColor = Color.White),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                if (state.sending) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Выполняется…")
                } else {
                    Text("Отправить запрос", fontWeight = FontWeight.SemiBold)
                }
            }

            state.error?.let { error ->
                Surface(color = Color(0xFFFFEBEE), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(error, color = Color(0xFFC62828), fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                }
            }

            state.result?.let { res ->
                val ok = res.code in 200..299
                val ext = if (res.headers.any { it.first.equals("Content-Type", true) && it.second.contains("json", true) }) "json" else "txt"
                val fileName = "fmplus_${state.method.lowercase()}_${System.currentTimeMillis()}.$ext"

                Surface(color = Color(0xFFF7F7F7), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "HTTP ${res.code} ${res.message}".trim(),
                                color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828),
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${res.timeMs} мс", color = TextSecondary, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Размер ответа: ${HttpRepository.formatBytes(res.bodySize)}",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                val bytes = res.body.toByteArray(Charsets.UTF_8)
                                val r = HttpRepository.saveToDownloads(fileName, bytes)
                                r.onSuccess { Toast.makeText(context, "Сохранено: $it", Toast.LENGTH_LONG).show() }
                                    .onFailure { Toast.makeText(context, "Ошибка сохранения: ${it.message}", Toast.LENGTH_LONG).show() }
                            }) {
                                Icon(Icons.Default.Save, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("В Download")
                            }
                        }

                        TextButton(onClick = { showResponseHeaders = !showResponseHeaders }) {
                            Text(if (showResponseHeaders) "Скрыть заголовки ответа (${res.headers.size})" else "Показать заголовки ответа (${res.headers.size})")
                        }
                        if (showResponseHeaders) {
                            SelectionContainer {
                                Text(
                                    text = res.headers.joinToString("\n") { "${it.first}: ${it.second}" }.ifEmpty { "(нет заголовков)" },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = TextPrimary,
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        Text("Тело ответа", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        if (res.body.isBlank()) {
                            Text("(пусто)", color = TextSecondary, fontSize = 13.sp)
                        } else {
                            SelectionContainer {
                                Text(
                                    text = res.body,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = TextPrimary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.White, RoundedCornerShape(6.dp))
                                        .horizontalScroll(rememberScrollState())
                                        .padding(8.dp)
                                )
                            }
                            if (res.bodySize > HttpRepository.MAX_DISPLAY_BYTES) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Показаны первые ${HttpRepository.formatBytes(HttpRepository.MAX_DISPLAY_BYTES.toLong())} из ${HttpRepository.formatBytes(res.bodySize)}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
