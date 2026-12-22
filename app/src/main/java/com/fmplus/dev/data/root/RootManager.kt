package com.fmplus.dev.data.root

import com.fmplus.dev.data.model.ExecResult
import java.util.concurrent.TimeUnit

/** Выполнение команд от имени root через su. */
object RootManager {

    /** Проверяет, доступен ли su и выдаёт ли он uid=0. */
    fun isRootAvailable(): Boolean {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val res = runProcess(p, 8)
            res.error == null && res.output.contains("uid=0")
        } catch (_: Throwable) {
            false
        }
    }

    /** Выполняет shell-команду через su. */
    fun exec(command: String, timeoutSec: Long = 20): ExecResult {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "$command 2>&1"))
            runProcess(p, timeoutSec)
        } catch (t: Throwable) {
            ExecResult("", -1, t.message ?: "su недоступен")
        }
    }

    /**
     * Читает stdout процесса в отдельном потоке и ждёт завершения не дольше timeoutSec.
     * stderr должен быть перенаправлен в stdout (2>&1) вызывающей стороной.
     */
    fun runProcess(process: Process, timeoutSec: Long): ExecResult {
        val sb = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().use { r -> sb.append(r.readText()) }
            } catch (_: Throwable) {
            }
        }
        reader.isDaemon = true
        reader.start()
        val finished = try {
            process.waitFor(timeoutSec, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!finished) {
            process.destroy()
            reader.join(500)
            return ExecResult(sb.toString().trimEnd(), -1, "Таймаут выполнения (${timeoutSec} с)")
        }
        reader.join(1500)
        return ExecResult(sb.toString().trimEnd(), process.exitValue())
    }
}
