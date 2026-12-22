package com.fmplus.dev.ui.screens

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fmplus.dev.App
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.prefs.AppSettings
import com.fmplus.dev.data.root.RootManager
import com.fmplus.dev.data.shizuku.ShizukuManager
import com.fmplus.dev.ui.components.FmTopBar
import com.fmplus.dev.ui.components.SectionHeader
import com.fmplus.dev.ui.theme.AccentOrange
import com.fmplus.dev.ui.theme.CrownOrange
import com.fmplus.dev.ui.theme.DividerColor
import com.fmplus.dev.ui.theme.TextPrimary
import com.fmplus.dev.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = App.instance.settings

    val settings: StateFlow<AppSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast

    private var buildTaps = 0
    private var resetJob: Job? = null

    /** Пасхалка «Номер сборки»: 7 быстрых нажатий. */
    fun onBuildNumberTap() {
        if (settings.value.devUnlocked) {
            _toast.value = "Скрытые разделы уже разблокированы"
            return
        }
        buildTaps += 1
        resetJob?.cancel()
        if (buildTaps >= 7) {
            buildTaps = 0
            viewModelScope.launch {
                repo.setDevUnlocked(true)
                _toast.value = "Разблокировано! Доступны разделы «Для разработчиков» и «Root функции»"
            }
        } else {
            _toast.value = "До разблокировки скрытых разделов осталось нажатий: ${7 - buildTaps}"
            resetJob = viewModelScope.launch {
                delay(5000)
                buildTaps = 0
            }
        }
    }

    fun consumeToast() {
        _toast.value = null
    }

    fun setDevUnlocked(value: Boolean) {
        viewModelScope.launch {
            if (!value) {
                repo.setDevUnlocked(false)
                repo.setUseRoot(false)
                repo.setRootEnabled(false)
            } else repo.setDevUnlocked(true)
        }
    }

    fun setShowHidden(v: Boolean) = launchSet { repo.setShowHidden(v) }
    fun setShowSystem(v: Boolean) = launchSet { repo.setShowSystem(v) }
    fun setHttpLogging(v: Boolean) = launchSet { repo.setHttpLogging(v) }
    fun setShizukuLogging(v: Boolean) = launchSet { repo.setShizukuLogging(v) }
    fun setUseRoot(v: Boolean) = launchSet { repo.setUseRoot(v) }

    private fun launchSet(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    /** Включение root только после успешной проверки su. */
    fun toggleRoot(enabled: Boolean) {
        if (!enabled) {
            viewModelScope.launch {
                repo.setRootEnabled(false)
                repo.setUseRoot(false)
            }
            return
        }
        viewModelScope.launch {
            val available = withContext(Dispatchers.IO) { RootManager.isRootAvailable() }
            if (available) {
                repo.setRootEnabled(true)
                _toast.value = "Root доступен: su выдаёт uid=0"
            } else {
                repo.setRootEnabled(false)
                _toast.value = "Root недоступен: su не найден или доступ не выдан"
            }
        }
    }

    fun checkRoot() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { RootManager.exec("id") }
            _toast.value = if (res.error == null) "su: ${res.output.ifBlank { "код выхода ${res.exitCode}" }}" else "Ошибка: ${res.error}"
        }
    }
}

@Composable
fun SettingsScreen(
    vm: SettingsViewModel = viewModel(),
    onMenu: () -> Unit,
    onBack: () -> Unit,
    onOpenPath: (String) -> Unit,
    onOpenSaf: () -> Unit
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val toast by vm.toast.collectAsState()
    val shizuku by ShizukuManager.state.collectAsState()

    var hasAllFiles by remember { mutableStateOf(FileRepository.isExternalStorageManager(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFiles = FileRepository.isExternalStorageManager(context)
                ShizukuManager.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { ShizukuManager.refresh() }
    LaunchedEffect(toast) {
        toast?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { hasAllFiles = FileRepository.isExternalStorageManager(context) }

    val requestStorageAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                context.startActivity(intent)
            } catch (_: Throwable) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermissionLauncher.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            )
        }
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            FmTopBar(
                title = "Настройки",
                subtitle = "Файловый менеджер + • PuskSoft",
                onMenu = onMenu,
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            SectionHeader("Общие")

            ActionRow(
                title = if (hasAllFiles) "Доступ ко всем файлам: разрешён" else "Разрешить доступ ко всем файлам",
                subtitle = if (hasAllFiles) "MANAGE_EXTERNAL_STORAGE активен — проводник видит все папки"
                else "Нажмите, чтобы открыть системные настройки доступа к памяти",
                titleColor = if (hasAllFiles) Color(0xFF2E7D32) else TextPrimary,
                onClick = requestStorageAccess
            )
            Divider(color = DividerColor)
            ActionRow(
                title = "SAF-хранилище (Storage Access Framework)",
                subtitle = if (settings.safTreeUri != null) "Папка выбрана — открыть" else "Выбрать папку через системный диалог SAF",
                onClick = onOpenSaf
            )
            Divider(color = DividerColor)
            ActionRow(
                title = "О приложении",
                subtitle = "Файловый менеджер + (Dev Edition), версия 1.0.0. Разработчик: корпорация PuskSoft. Kotlin • Jetpack Compose • Material 3",
                onClick = {}
            )
            Divider(color = DividerColor)

            // Пасхалка «Номер сборки»
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { vm.onBuildNumberTap() }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text("Номер сборки", fontSize = 15.sp, color = TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (settings.devUnlocked) "1.0.0-dev (сборка 1) • скрытые разделы разблокированы"
                    else "1.0.0-dev (сборка 1)",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }

            if (settings.devUnlocked) {
                SectionHeader("Для разработчиков")
                SwitchRow(
                    title = "Показывать скрытые файлы",
                    subtitle = "Отображать файлы и папки, начинающиеся с точки",
                    checked = settings.showHidden,
                    onChange = vm::setShowHidden
                )
                SwitchRow(
                    title = "Показывать системные файлы",
                    subtitle = "Дополнительно показывать служебные папки (Android, lost+found, LOST.DIR и др.)",
                    checked = settings.showSystem,
                    onChange = vm::setShowSystem
                )
                SwitchRow(
                    title = "Расширенное логирование HTTP",
                    subtitle = "Писать в logcat каждый запрос и ответ (тег HttpRepository)",
                    checked = settings.httpLogging,
                    onChange = vm::setHttpLogging
                )
                SwitchRow(
                    title = "Расширенное логирование Shizuku",
                    subtitle = "Писать в logcat вызовы Shizuku (тег ShizukuManager)",
                    checked = settings.shizukuLogging,
                    onChange = vm::setShizukuLogging
                )
                Divider(color = DividerColor)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = "Shizuku: ${shizuku.statusText}" + if (shizuku.binderAlive) " • UID ${if (shizuku.uid >= 0) shizuku.uid else "—"} • API ${shizuku.version.ifBlank { "—" }}" else "",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (shizuku.hasPermission) Color(0xFF2E7D32) else TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Служба работает с UID 2000 (shell). Установите Shizuku и запустите его через ADB или root, затем выдайте разрешение.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { ShizukuManager.refresh() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F1F1F), contentColor = Color.White),
                            shape = RoundedCornerShape(8.dp)
                        ) { Text("Проверить статус", fontSize = 13.sp) }
                        Button(
                            onClick = {
                                ShizukuManager.requestPermission()
                                if (!ShizukuManager.state.value.binderAlive) {
                                    Toast.makeText(context, "Shizuku не запущен", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = shizuku.binderAlive && !shizuku.hasPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentOrange, contentColor = Color.White),
                            shape = RoundedCornerShape(8.dp)
                        ) { Text("Запросить разрешение", fontSize = 13.sp) }
                    }
                }
                Divider(color = DividerColor)

                SectionHeader("Root функции")
                SwitchRow(
                    title = "Root функции (su)",
                    subtitle = "Проверка наличия su и включение root-команд",
                    checked = settings.rootEnabled,
                    onChange = vm::toggleRoot
                )
                SwitchRow(
                    title = "Использовать root для файловых операций и терминала",
                    subtitle = "Команды вне встроенных выполняются через su; файловые операции получают fallback через su",
                    checked = settings.useRoot,
                    enabled = settings.rootEnabled,
                    onChange = vm::setUseRoot
                )
                ActionRow(
                    title = "Проверить root (su -c id)",
                    subtitle = "Покажет результат выполнения команды от root",
                    onClick = vm::checkRoot
                )
                Text(
                    text = "Быстрый переход в системные директории:",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("/system", "/data", "/data/local/tmp", "/proc", "/vendor", "/etc", "/").forEach { path ->
                        AssistChip(
                            onClick = { onOpenPath(path) },
                            label = { Text(path, fontSize = 12.sp, color = TextPrimary) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = Color(0xFFF0F0F0))
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { vm.setDevUnlocked(false) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) { Text("Скрыть разделы «Для разработчиков» и «Root функции»", color = Color(0xFFC62828), fontSize = 13.sp) }
            } else {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "Скрытые разделы («Для разработчиков» и «Root функции») появятся после 7 быстрых нажатий на «Номер сборки».",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, onClick: () -> Unit, titleColor: Color = TextPrimary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(title, fontSize = 15.sp, color = titleColor)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, fontSize = 12.sp, color = TextSecondary, lineHeight = 16.sp)
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = if (enabled) TextPrimary else TextSecondary)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = TextSecondary, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = CrownOrange,
                checkedBorderColor = CrownOrange
            )
        )
    }
}
