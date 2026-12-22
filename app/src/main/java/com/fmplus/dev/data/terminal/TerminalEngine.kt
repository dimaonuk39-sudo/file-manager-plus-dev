package com.fmplus.dev.data.terminal

import android.content.Context
import android.util.Log
import com.fmplus.dev.data.file.FileRepository
import com.fmplus.dev.data.model.Storages
import com.fmplus.dev.data.net.HttpRepository
import com.fmplus.dev.data.root.RootManager
import com.fmplus.dev.data.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class TermOptions(
    val rootEnabled: Boolean = false,
    val useRoot: Boolean = false,
    val httpLogging: Boolean = false,
    val shizukuLogging: Boolean = false
)

data class TermOutput(val text: String, val clear: Boolean = false)

/**
 * Встроенный терминал: собственные реализации файловых команд (без root),
 * HTTP-клиент на OkHttp, интеграция с Shizuku и su для системных команд.
 */
class TerminalEngine(@Suppress("UNUSED_PARAMETER") context: Context) {

    @Volatile
    var cwd: String = Storages.primaryRoot

    suspend fun execute(rawLine: String, opts: TermOptions): TermOutput = withContext(Dispatchers.IO) {
        val line = rawLine.trim()
        if (line.isEmpty()) return@withContext TermOutput("")
        val tokens = tokenize(line)
        if (tokens.isEmpty()) return@withContext TermOutput("")
        val cmd = tokens[0].lowercase(Locale.ROOT)
        val args = tokens.drop(1)
        try {
            when (cmd) {
                "help" -> TermOutput(HELP_TEXT)
                "clear", "cls" -> TermOutput("", clear = true)
                "pwd" -> TermOutput(ensureCwd())
                "cd" -> TermOutput(cd(args))
                "ls", "ll", "dir" -> TermOutput(ls(args, long = cmd == "ll"))
                "cat" -> TermOutput(cat(args))
                "mkdir" -> TermOutput(mkdir(args, opts))
                "touch" -> TermOutput(touch(args))
                "rm", "rmdir" -> TermOutput(rm(args, opts))
                "echo" -> TermOutput(args.joinToString(" "))
                "whoami", "id" -> TermOutput(whoami(cmd))
                "curl" -> TermOutput(curl(args, opts))
                "http" -> TermOutput(http(args, opts))
                "shizuku" -> TermOutput(shizuku(args, opts))
                "pm" -> TermOutput(pm(args, opts))
                "getprop" -> TermOutput(getprop(args, opts))
                "su", "root" -> TermOutput(root(args, opts))
                else -> TermOutput(runShell(line, opts))
            }
        } catch (e: Exception) {
            TermOutput("Ошибка: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    // ------------------------------------------------------------ файловые

    private fun ensureCwd(): String {
        val f = File(cwd)
        if (!f.exists() || !f.isDirectory) cwd = Storages.primaryRoot
        return cwd
    }

    private fun resolve(path: String): File {
        val expanded = when {
            path == "~" -> Storages.primaryRoot
            path.startsWith("~/") -> Storages.primaryRoot + path.removePrefix("~")
            path.startsWith("/") -> path
            else -> File(ensureCwd(), path).path
        }
        return File(expanded).let { if (it.isAbsolute) it else File(cwd, path) }.normalize()
    }

    private fun cd(args: List<String>): String {
        val target = if (args.isEmpty()) Storages.primaryRoot else args[0]
        val dir = resolve(target)
        if (!dir.exists()) return "cd: $target: каталог не найден"
        if (!dir.isDirectory) return "cd: $target: не является каталогом"
        if (!dir.canRead()) return "cd: $target: нет доступа"
        cwd = dir.absolutePath
        return cwd
    }

    private fun ls(args: List<String>, long: Boolean): String {
        var showAll = false
        var longFmt = long
        var target: String? = null
        for (a in args) {
            if (a.startsWith("-")) {
                if (a.contains('a')) showAll = true
                if (a.contains('l')) longFmt = true
            } else target = a
        }
        val dir = if (target == null) File(ensureCwd()) else resolve(target)
        if (!dir.exists()) return "ls: ${target ?: dir.path}: нет такого файла или каталога"
        if (!dir.isDirectory) return formatEntry(dir, longFmt)
        val children = (dir.listFiles() ?: return "ls: ${dir.path}: нет доступа")
            .filter { showAll || !it.name.startsWith(".") }
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
        if (children.isEmpty()) return ""
        if (!longFmt) return children.joinToString("  ") { it.name + if (it.isDirectory) "/" else "" }
        return children.joinToString("\n") { formatEntry(it, true) }
    }

    private fun formatEntry(f: File, longFmt: Boolean): String {
        if (!longFmt) return f.name
        val type = if (f.isDirectory) "d" else "-"
        val r = if (f.canRead()) "r" else "-"
        val w = if (f.canWrite()) "w" else "-"
        val x = if (f.canExecute()) "x" else "-"
        val perm = "$type$r$w$x$r$w$x$r$w$x"
        val size = if (f.isDirectory) "-" else FileRepository.formatSize(f.length())
        val date = FileRepository.formatDate(f.lastModified())
        return "$perm  ${size.padStart(9)}  $date  ${f.name}${if (f.isDirectory) "/" else ""}"
    }

    private fun cat(args: List<String>): String {
        if (args.isEmpty()) return "cat: не указан файл"
        val f = resolve(args[0])
        if (!f.exists() || f.isDirectory) return "cat: ${args[0]}: нет такого файла"
        if (!f.canRead()) return "cat: ${args[0]}: нет доступа"
        if (f.length() > 200_000) return "cat: файл слишком большой (${FileRepository.formatSize(f.length())})"
        return try {
            f.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            "cat: ${e.message}"
        }
    }

    private fun mkdir(args: List<String>, opts: TermOptions): String {
        val paths = args.filter { !it.startsWith("-") }
        if (paths.isEmpty()) return "mkdir: не указано имя каталога"
        val errors = ArrayList<String>()
        for (p in paths) {
            val dir = resolve(p)
            if (dir.exists()) {
                if (!args.contains("-p")) errors.add("mkdir: $p: уже существует")
                continue
            }
            if (!dir.mkdirs()) {
                if (opts.rootEnabled && opts.useRoot) {
                    val res = RootManager.exec("mkdir -p '${FileRepository.escape(dir.absolutePath)}'")
                    if (!res.ok || !dir.exists()) errors.add("mkdir: $p: ${res.error ?: "нет прав"}")
                } else {
                    errors.add("mkdir: $p: нет прав (включите Root функции)")
                }
            }
        }
        return errors.joinToString("\n")
    }

    private fun touch(args: List<String>): String {
        if (args.isEmpty()) return "touch: не указан файл"
        val f = resolve(args[0])
        return try {
            if (f.exists()) {
                f.setLastModified(System.currentTimeMillis())
                ""
            } else if (f.createNewFile()) "" else "touch: ${args[0]}: не удалось создать файл"
        } catch (e: Exception) {
            "touch: ${e.message}"
        }
    }

    private fun rm(args: List<String>, opts: TermOptions): String {
        var recursive = false
        var force = false
        val paths = ArrayList<String>()
        for (a in args) {
            if (a.startsWith("-")) {
                if (a.contains('r') || a.contains('R')) recursive = true
                if (a.contains('f')) force = true
            } else paths.add(a)
        }
        if (paths.isEmpty()) return "rm: не указан файл"
        val errors = ArrayList<String>()
        for (p in paths) {
            val f = resolve(p)
            if (!f.exists()) {
                if (!force) errors.add("rm: $p: нет такого файла")
                continue
            }
            if (f.isDirectory && !recursive) {
                errors.add("rm: $p: это каталог (используйте -r)")
                continue
            }
            if (!FileRepository.deleteRecursive(f)) {
                errors.add("rm: $p: нет прав на удаление")
            }
        }
        return errors.joinToString("\n")
    }

    private fun whoami(cmd: String): String {
        val st = ShizukuManager.state.value
        return if (cmd == "id") {
            if (st.binderAlive && st.hasPermission) "uid=${st.uid} (shell, Shizuku)" else "uid=${android.os.Process.myUid()} (приложение)"
        } else {
            if (st.binderAlive && st.hasPermission) "shell (uid ${st.uid}, Shizuku)" else "app (uid ${android.os.Process.myUid()})"
        }
    }

    // --------------------------------------------------------------- HTTP

    private fun curl(args: List<String>, opts: TermOptions): String {
        var method: String? = null
        var data: String? = null
        val headers = ArrayList<Pair<String, String>>()
        var url: String? = null
        var i = 0
        while (i < args.size) {
            when (args[i]) {
                "-X", "--request" -> {
                    method = args.getOrNull(i + 1)
                    i += 2
                }
                "-H", "--header" -> {
                    val h = args.getOrNull(i + 1) ?: ""
                    val idx = h.indexOf(':')
                    if (idx > 0) headers.add(h.substring(0, idx).trim() to h.substring(idx + 1).trim())
                    i += 2
                }
                "-d", "--data", "--data-raw" -> {
                    data = args.getOrNull(i + 1)
                    if (method == null) method = "POST"
                    i += 2
                }
                else -> {
                    if (args[i].startsWith("-")) {
                        i++
                    } else {
                        url = args[i]
                        i++
                    }
                }
            }
        }
        if (url.isNullOrBlank()) return "curl: не указан URL\nИспользование: curl [-X METHOD] [-H \"Key: Value\"] [-d \"body\"] URL"
        val m = method ?: if (data != null) "POST" else "GET"
        return formatHttpResult(m, url, headers, data, opts)
    }

    private fun http(args: List<String>, opts: TermOptions): String {
        if (args.isEmpty()) return "http: использование — http [GET|POST|PUT|DELETE|PATCH] URL [тело]"
        val known = setOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD")
        val first = args[0].uppercase(Locale.ROOT)
        return if (first in known) {
            val url = args.getOrNull(1) ?: return "http: не указан URL"
            val body = args.drop(2).joinToString(" ").ifBlank { null }
            formatHttpResult(first, url, emptyList(), body, opts)
        } else {
            val body = args.drop(1).joinToString(" ").ifBlank { null }
            formatHttpResult(if (body != null) "POST" else "GET", args[0], emptyList(), body, opts)
        }
    }

    private fun formatHttpResult(
        method: String,
        url: String,
        headers: List<Pair<String, String>>,
        body: String?,
        opts: TermOptions
    ): String {
        val res = HttpRepository.execute(method, url, headers, body, opts.httpLogging).getOrElse {
            return "Ошибка запроса: ${it.message}"
        }
        val sb = StringBuilder()
        sb.appendLine("HTTP ${res.code} ${res.message}")
        sb.appendLine("Время ответа: ${res.timeMs} мс, размер: ${FileRepository.formatSize(res.bodySize)}")
        sb.appendLine("--- Заголовки ответа ---")
        res.headers.forEach { (k, v) -> sb.appendLine("$k: $v") }
        sb.appendLine("--- Тело ответа ---")
        val limit = 4000
        sb.append(if (res.body.length > limit) res.body.take(limit) + "\n… (обрезано, всего ${res.body.length} симв.)" else res.body)
        return sb.toString().trimEnd()
    }

    // ------------------------------------------------------ Shizuku / Android

    private fun shizuku(args: List<String>, opts: TermOptions): String {
        val sub = args.firstOrNull()?.lowercase(Locale.ROOT) ?: "status"
        if (opts.shizukuLogging) Log.d("Terminal", "shizuku $sub")
        return when (sub) {
            "status" -> {
                ShizukuManager.refresh()
                val st = ShizukuManager.state.value
                buildString {
                    appendLine("Shizuku: ${st.statusText}")
                    appendLine("Служба (binder): ${if (st.binderAlive) "запущена" else "не запущена"}")
                    appendLine("Разрешение: ${if (st.hasPermission) "выдано" else "не выдано"}")
                    appendLine("UID процесса-сервера: ${if (st.uid >= 0) st.uid.toString() else "—"}")
                    append("Версия API: ${st.version.ifBlank { "—" }}")
                }
            }
            "perm", "permission", "request" -> {
                ShizukuManager.requestPermission()
                ShizukuManager.refresh()
                val st = ShizukuManager.state.value
                if (!st.binderAlive) "Shizuku не запущен. Установите и запустите Shizuku (или активируйте через ADB)."
                else if (st.hasPermission) "Разрешение уже выдано (UID ${st.uid})"
                else "Запрос разрешения отправлен. Подтвердите его в появившемся диалоге."
            }
            "exec", "run" -> {
                val cmd = args.drop(1).joinToString(" ")
                if (cmd.isBlank()) return "shizuku: использование — shizuku exec <команда>"
                val r = ShizukuManager.exec(cmd)
                r.error?.let { "Ошибка: $it" } ?: r.output
            }
            else -> "shizuku: неизвестная подкоманда «$sub»\nДоступно: status, perm, exec <команда>"
        }
    }

    private fun pm(args: List<String>, opts: TermOptions): String {
        val line = "pm ${args.joinToString(" ")}"
        val st = ShizukuManager.state.value
        if (st.binderAlive && st.hasPermission) {
            val r = ShizukuManager.exec(line, 30)
            if (r.error == null && r.output.isNotBlank()) return r.output
        }
        if (opts.rootEnabled && opts.useRoot) {
            val r = RootManager.exec(line, 30)
            if (r.error == null && r.output.isNotBlank()) return r.output
        }
        return runShell(line, opts, timeoutSec = 30)
    }

    private fun getprop(args: List<String>, opts: TermOptions): String {
        val line = "getprop ${args.joinToString(" ")}".trim()
        val st = ShizukuManager.state.value
        if (st.binderAlive && st.hasPermission) {
            val r = ShizukuManager.exec(line)
            if (r.error == null && r.output.isNotBlank()) return r.output
        }
        if (opts.rootEnabled && opts.useRoot) {
            val r = RootManager.exec(line)
            if (r.error == null && r.output.isNotBlank()) return r.output
        }
        return runShell(line, opts)
    }

    // ----------------------------------------------------------- root / sh

    private fun root(args: List<String>, opts: TermOptions): String {
        if (!opts.rootEnabled) return "Root функции отключены. Включите их в Настройки → Root функции."
        val cmd: String
        var timeout = 20L
        if (args.size >= 2 && args[0] == "-c") {
            cmd = args[1]
            args.getOrNull(2)?.toLongOrNull()?.let { timeout = it }
        } else {
            cmd = args.joinToString(" ")
        }
        if (cmd.isBlank()) return "Использование: su -c \"команда\" [таймаут_сек]"
        val res = RootManager.exec(cmd, timeout)
        return if (res.error != null) "Ошибка: ${res.error}\n${res.output}".trim() else res.output.ifBlank { "(команда выполнена, код ${res.exitCode})" }
    }

    private fun runShell(line: String, opts: TermOptions, timeoutSec: Long = 20): String {
        if (opts.rootEnabled && opts.useRoot) {
            val r = RootManager.exec(line, timeoutSec)
            return if (r.error != null) "Ошибка: ${r.error}\n${r.output}".trim() else r.output
        }
        return try {
            val p = ProcessBuilder("sh", "-c", "$line 2>&1").directory(File(ensureCwd())).start()
            val r = RootManager.runProcess(p, timeoutSec)
            if (r.error != null) "Ошибка: ${r.error}\n${r.output}".trim()
            else r.output.ifBlank { "(команда выполнена, код ${r.exitCode})" }
        } catch (e: Exception) {
            "Ошибка запуска: ${e.message}"
        }
    }

    // ------------------------------------------------------------- парсер

    /** Разбивает строку на аргументы с поддержкой кавычек и экранирования. */
    private fun tokenize(line: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var hasToken = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quote != null -> {
                    if (c == quote) quote = null
                    else if (c == '\\' && quote == '"' && i + 1 < line.length) {
                        i++
                        cur.append(line[i])
                    } else cur.append(c)
                }
                c == '\'' || c == '"' -> {
                    quote = c
                    hasToken = true
                }
                c == '\\' && i + 1 < line.length -> {
                    i++
                    cur.append(line[i])
                    hasToken = true
                }
                c.isWhitespace() -> {
                    if (hasToken) {
                        out.add(cur.toString())
                        cur.clear()
                        hasToken = false
                    }
                }
                else -> {
                    cur.append(c)
                    hasToken = true
                }
            }
            i++
        }
        if (hasToken) out.add(cur.toString())
        return out
    }

    companion object {
        val HELP_TEXT = """
            Доступные команды:
              help                      — эта справка
              clear                     — очистить экран
              pwd                       — текущий каталог
              cd [путь]                 — сменить каталог (~ = /sdcard, .. = вверх)
              ls [-l] [-a] [путь]       — содержимое каталога
              cat <файл>                — вывести содержимое файла
              mkdir [-p] <папка>        — создать каталог
              touch <файл>              — создать пустой файл / обновить дату
              rm [-r] [-f] <путь>       — удалить файл или каталог
              echo <текст>              — вывести текст
              whoami | id               — текущий пользователь
              curl [-X M] [-H "K: V"] [-d "тело"] URL — HTTP-запрос
              http [GET|POST|PUT|DELETE|PATCH] URL [тело] — HTTP-запрос
              shizuku status            — состояние Shizuku
              shizuku perm              — запросить разрешение Shizuku
              shizuku exec <команда>    — выполнить команду через Shizuku (UID 2000)
              pm list packages          — список пакетов (через Shizuku/root/sh)
              getprop [ключ]            — свойства системы
              su -c "команда"           — выполнить через root (нужны Root функции)
              <любая команда>           — выполняется через sh (или su, если включён root)
        """.trimIndent()
    }
}
