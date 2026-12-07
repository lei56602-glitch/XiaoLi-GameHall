package com.leixiaoli.gamehall

import android.content.Context
import android.os.Build
import java.io.File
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
        record("APP", "诊断系统启动；设备=${Build.MANUFACTURER} ${Build.MODEL}；Android=${Build.VERSION.RELEASE} API=${Build.VERSION.SDK_INT}")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record("FATAL", "未捕获异常；线程=${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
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
            file.appendText("[$time][$category] $message\n")
            if (error != null) {
                file.appendText(android.util.Log.getStackTraceString(error) + "\n")
            }
        }
    }

    @Synchronized
    fun markNativeStage(stage: String) {
        runCatching {
            val file = stageFile ?: return
            file.parentFile?.mkdirs()
            file.writeText(stage)
        }
        record("NATIVE_STAGE", stage)
    }

    fun nativeStagePath(): String = stageFile?.absolutePath.orEmpty()

    @Synchronized
    fun readAll(): String {
        val file = logFile ?: return "诊断日志尚未初始化"
        val previous = File(file.parentFile, "xiaoli-diagnostics.previous.log")
        return buildString {
            if (previous.isFile) append(previous.readText()).append('\n')
            if (file.isFile) append(file.readText())
            val stage = stageFile
            if (stage?.isFile == true) append("\n[LAST_NATIVE_STAGE] ").append(stage.readText()).append('\n')
            val nativeLog = stage?.let { File(it.parentFile, "last-native-stage.log") }
            if (nativeLog?.isFile == true) append("\n[NATIVE_CORE_LOG]\n").append(nativeLog.readText())
        }.ifBlank { "暂无诊断记录" }
    }

    @Synchronized
    fun clear() {
        logFile?.delete()
        logFile?.parentFile?.let { File(it, "xiaoli-diagnostics.previous.log").delete() }
        stageFile?.delete()
        stageFile?.parentFile?.let { File(it, "last-native-stage.log").delete() }
        record("APP", "诊断日志已清空")
    }
}
