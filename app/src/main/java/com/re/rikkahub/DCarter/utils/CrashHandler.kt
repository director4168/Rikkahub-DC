/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.utils

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import com.re.rikkahub.DCarter.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "CrashHandler"
private const val PREFS_NAME = "crash_handler"
private const val KEY_CRASHED = "crashed"
private const val KEY_STACKTRACE = "stacktrace"
private const val KEY_LOG_PATH = "log_path"
private const val MAX_STACKTRACE_LENGTH = 8000

object CrashHandler {
    fun install(context: Context) {
        val appContext = context.applicationContext
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e(TAG, "Uncaught exception on thread ${thread.name}", throwable)
            markCrashed(appContext, thread, throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    fun hasCrashed(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CRASHED, false)
    }

    fun getStackTrace(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STACKTRACE, null)
    }

    /** 最近一次崩溃的完整日志文件（含设备信息、应用信息、时间），不存在时返回 null */
    fun getCrashLogFile(context: Context): File? {
        val path = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LOG_PATH, null) ?: return null
        return File(path).takeIf { it.exists() }
    }

    fun clearCrashed(context: Context) {
        // 保留日志文件，崩溃页的反馈按钮还要用它发邮件
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { remove(KEY_CRASHED).remove(KEY_STACKTRACE) }
    }

    private fun markCrashed(context: Context, thread: Thread, throwable: Throwable) {
        val fullStack = throwable.stackTraceToString()
        val logFile = writeCrashLogFile(context, thread, fullStack)
        val stackTrace = buildString {
            appendLine("Thread: ${thread.name}")
            appendLine(fullStack)
        }.take(MAX_STACKTRACE_LENGTH)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) {
                putBoolean(KEY_CRASHED, true)
                putString(KEY_STACKTRACE, stackTrace)
                if (logFile != null) putString(KEY_LOG_PATH, logFile.absolutePath)
            } // commit() 同步写入，确保崩溃前写完
    }

    // 完整崩溃日志：设备信息 + 应用信息 + 时间 + 堆栈，反馈时作为附件发送
    private fun writeCrashLogFile(context: Context, thread: Thread, stackTrace: String): File? = runCatching {
        val dir = File(context.filesDir, "crash_logs").apply { mkdirs() }
        val now = Date()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(now)
        val file = File(dir, "crash_$stamp.txt")
        file.writeText(
            buildString {
                appendLine("=== Device ===")
                appendLine("Brand: ${Build.BRAND}")
                appendLine("Model: ${Build.MODEL}")
                appendLine("Device: ${Build.DEVICE}")
                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                appendLine()
                appendLine("=== App ===")
                appendLine("Package: ${context.packageName}")
                appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine()
                appendLine("=== Crash ===")
                appendLine("Time: $time")
                appendLine("Thread: ${thread.name}")
                appendLine(stackTrace)
            }
        )
        file
    }.getOrNull()
}
