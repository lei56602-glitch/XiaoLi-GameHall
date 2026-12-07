package com.leixiaoli.gamehall

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.app.ApplicationExitInfo
import java.io.File
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Temporary on-device diagnostics. Logs are private to this app, survive process
 * death/restart, and can be exported from Settings. No network upload is used.
 */
object DiagnosticLogger {
    private const val MAX_BYTES = 2L * 1024L * 1024L
    @Volatile private var logFile: File? = null
    @Volatile private var stageFile: File? = null

    @Synchronized
    fun initialize(context: Context) {
        val dir = File(context.filesDir, "diagnostics").apply { mkdirs() }
        logFile = File(dir, "xiaoli-diagnostics.log")
        stageFile = File(dir, "last-native-stage.txt")
        capturePreviousExitReasons(context)
        record("APP", "诊断系统启动；设备=${Build.MANUFACTURER} ${Build.MODEL}；Android=${Build.VERSION.RELEASE} API=${Build.VERSION.SDK_INT}")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record("FATAL", "未捕获异常；线程=${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }


    /**
     * Android keeps OS-authored exit records (including native tombstone traces)
     * after a process dies. Read them on the next launch so SIGSEGV/SIGABRT/ANR
     * are diagnosable without asking the user to run adb.
     */
    private fun capturePreviousExitReasons(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return
            val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
            exits.forEach { info ->
                val reason = when (info.reason) {
                    ApplicationExitInfo.REASON_CRASH -> "JAVA_CRASH"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
                    ApplicationExitInfo.REASON_ANR -> "ANR"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
                    ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "RESOURCE_LIMIT"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
                    ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                    else -> "OTHER_${info.reason}"
                }
                record(
                    "PREVIOUS_PROCESS_EXIT",
                    "reason=$reason status=${info.status} importance=${info.importance} process=${info.processName} time=${info.timestamp} description=${info.description.orEmpty()}"
                )
                if (info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    info.reason == ApplicationExitInfo.REASON_CRASH ||
                    info.reason == ApplicationExitInfo.REASON_ANR) {
                    val trace = info.traceInputStream
                    if (trace != null) {
                        trace.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            var total = 0
                            while (total < 1024 * 1024) {
                                val count = input.read(buffer, 0, minOf(buffer.size, 1024 * 1024 - total))
                                if (count <= 0) break
                                output.write(buffer, 0, count)
                                total += count
                            }
                            val bytes = output.toByteArray()
                            val file = File(logFile?.parentFile, "previous-exit-${info.timestamp}.trace")
                            file.writeBytes(bytes)
                            record("PREVIOUS_PROCESS_EXIT", "系统崩溃跟踪已保存：${file.name}；bytes=${bytes.size}")
                        }
                    }
                }
            }
        }.onFailure { record("DIAGNOSTIC_ERROR", "读取 Android 历史进程退出记录失败", it) }
    }

    @Synchronized
    fun record(category: String, message: String, error: Throwable? = null) {
        val file = logFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > MAX_BYTES) {
                val old = File(file.parentFile, "xiaoli-diagnostics.previous.log")
                old.delete()
                file.renameTo(old)
            }
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            file.appendText("[$time][$category] $message\n", Charsets.UTF_8)
            if (error != null) {
                file.appendText(android.util.Log.getStackTraceString(error) + "\n", Charsets.UTF_8)
            }
        }
    }

    @Synchronized
    fun markNativeStage(stage: String) {
        runCatching {
            val file = stageFile ?: return
            file.parentFile?.mkdirs()
            file.writeText(stage, Charsets.UTF_8)
        }
        record("NATIVE_STAGE", stage)
    }

    fun nativeStagePath(): String = stageFile?.absolutePath.orEmpty()

    private fun readUtf8Capped(file: File, maxBytes: Int): String {
        if (!file.isFile || maxBytes <= 0) return ""
        val output = ByteArrayOutputStream()
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var remaining = maxBytes
            while (remaining > 0) {
                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (count <= 0) break
                output.write(buffer, 0, count)
                remaining -= count
            }
        }
        val raw = output.toByteArray()
        // 原生层（MAME 核心、tombstone）写出来的不是纯 UTF-8，硬按 UTF-8 解码会把整篇变成问号，
        // 真正有用的那几行（signal 11、backtrace、库路径）也一起丢了。
        // 先严格按 UTF-8 解，解不动就按字节降级，至少保住可读的 ASCII 行。
        val content = try {
            java.nio.charset.Charset.forName("UTF-8").newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(raw)).toString()
        } catch (e: Exception) {
            String(raw, Charsets.ISO_8859_1)
        }
        return if (file.length() > maxBytes) content + "\n[日志内容过长，已截取；原文件仍保留]" else content
    }

    @Synchronized
    fun readAll(): String = runCatching {
        val file = logFile ?: return "诊断日志尚未初始化"
        val previous = File(file.parentFile, "xiaoli-diagnostics.previous.log")
        buildString {
            if (previous.isFile) append(readUtf8Capped(previous, 512 * 1024)).append('\n')
            if (file.isFile) append(readUtf8Capped(file, 1024 * 1024))
            val stage = stageFile
            if (stage?.isFile == true) append("\n[LAST_NATIVE_STAGE] ").append(readUtf8Capped(stage, 16 * 1024)).append('\n')
            val nativeLog = stage?.let { File(it.parentFile, "last-native-stage.log") }
            if (nativeLog?.isFile == true) append("\n[NATIVE_CORE_LOG]\n").append(readUtf8Capped(nativeLog, 512 * 1024))
            stage?.parentFile?.listFiles()?.filter { it.name.startsWith("previous-exit-") && it.name.endsWith(".trace") }?.forEach { trace ->
                append("\n[ANDROID_NATIVE_TOMBSTONE: ").append(trace.name).append("]\n")
                append(runCatching { readUtf8Capped(trace, 512 * 1024) }.getOrDefault("无法读取跟踪文件"))
            }
        }.ifBlank { "暂无诊断记录" }
    }.getOrElse { error ->
        "读取诊断日志失败：${error.javaClass.simpleName}: ${error.message ?: "未知错误"}"
    }

    @Synchronized
    fun clear() {
        logFile?.delete()
        logFile?.parentFile?.let { File(it, "xiaoli-diagnostics.previous.log").delete() }
        stageFile?.delete()
        stageFile?.parentFile?.let { dir ->
            File(dir, "last-native-stage.log").delete()
            dir.listFiles()?.filter { it.name.startsWith("previous-exit-") && it.name.endsWith(".trace") }?.forEach { it.delete() }
        }
        record("APP", "诊断日志已清空")
    }
}
