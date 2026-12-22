package com.fmplus.dev.data.shizuku

import android.content.pm.PackageManager
import android.util.Log
import com.fmplus.dev.data.model.ExecResult
import com.fmplus.dev.data.root.RootManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

/** Состояние службы Shizuku. */
data class ShizukuState(
    val binderAlive: Boolean = false,
    val hasPermission: Boolean = false,
    val uid: Int = -1,
    val version: String = "",
    val preV11: Boolean = false
) {
    val statusText: String
        get() = when {
            !binderAlive -> "не запущен"
            preV11 -> "устаревшая версия"
            !hasPermission -> "нет разрешения"
            else -> "подключён"
        }
}

/**
 * Обёртка над Shizuku SDK: проверка статуса, запрос разрешения,
 * выполнение команд с UID 2000 (shell).
 */
object ShizukuManager {
    private const val TAG = "ShizukuManager"
    const val REQUEST_CODE = 4242

    private val _state = MutableStateFlow(ShizukuState())
    val state: StateFlow<ShizukuState> = _state

    @Volatile
    var loggingEnabled: Boolean = false

    private var initialized = false

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        log("onRequestPermissionResult: code=$requestCode, granted=${grantResult == PackageManager.PERMISSION_GRANTED}")
        refresh()
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        log("binder received")
        refresh()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        log("binder dead")
        refresh()
    }

    private fun log(msg: String) {
        if (loggingEnabled) Log.d(TAG, msg) else Log.v(TAG, msg)
    }

    /** Вызывается один раз из Application.onCreate(). */
    fun init() {
        if (initialized) return
        initialized = true
        runCatching {
            Shizuku.addRequestPermissionResultListener(permissionListener)
            Shizuku.addBinderReceivedListener(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
        }
        refresh()
    }

    /** Перечитывает состояние службы Shizuku. */
    fun refresh() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _state.value = ShizukuState(binderAlive = false)
            return
        }
        val preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        val version = runCatching { Shizuku.getVersion().toString() }.getOrDefault("")
        _state.value = ShizukuState(alive, granted, uid, version, preV11)
    }

    /** Запрашивает разрешение Shizuku (показывает системный диалог). */
    fun requestPermission() {
        refresh()
        if (!_state.value.binderAlive) return
        if (_state.value.preV11) {
            log("Shizuku pre-v11: разрешение не требуется")
            return
        }
        if (_state.value.hasPermission) return
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
            .onFailure { log("requestPermission failed: ${it.message}") }
    }

    /** Выполняет команду через Shizuku (UID 2000). */
    fun exec(command: String, timeoutSec: Long = 20): ExecResult {
        refresh()
        val st = _state.value
        if (!st.binderAlive) return ExecResult("", -1, "Shizuku не запущен")
        if (!st.preV11 && !st.hasPermission) return ExecResult("", -1, "Нет разрешения Shizuku")
        return try {
            log("exec: $command")
            val process = newShizukuProcess(command)
            RootManager.runProcess(process, timeoutSec)
        } catch (t: Throwable) {
            ExecResult("", -1, t.message ?: "Ошибка выполнения через Shizuku")
        }
    }

    /**
     * Создаёт процесс от имени shell (UID 2000) через Shizuku.
     * В API 13.1.5 метод Shizuku.newProcess скрыт из публичного контракта, поэтому
     * вызываем его через reflection, а при неудаче — напрямую через IShizukuService.newProcess.
     */
    private fun newShizukuProcess(command: String): Process {
        val cmd = arrayOf("sh", "-c", "$command 2>&1")
        try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val result = method.invoke(null, cmd, null, null)
            if (result is Process) return result
        } catch (t: Throwable) {
            log("Shizuku.newProcess via reflection failed: ${t.message}")
        }
        // Запасной путь: IShizukuService.newProcess → ShizukuRemoteProcess
        val service = moe.shizuku.server.IShizukuService.Stub.asInterface(Shizuku.getBinder())
        val remote = service.newProcess(cmd, null, null)
        val ctor = rikka.shizuku.ShizukuRemoteProcess::class.java.getDeclaredConstructor(
            moe.shizuku.server.IRemoteProcess::class.java
        )
        ctor.isAccessible = true
        return ctor.newInstance(remote) as Process
    }
}
