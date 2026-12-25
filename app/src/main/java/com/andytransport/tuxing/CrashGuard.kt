package com.andytransport.tuxing

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量崩溃安全网（不引入任何第三方崩溃 SDK）：
 * 1. 通过 `Thread.setDefaultUncaughtExceptionHandler` 捕获 Java 层未捕获异常，把完整堆栈写入 SharedPreferences；
 * 2. Android 11+（API 30）额外读取系统记录的上次进程退出原因（[ApplicationExitInfo]），
 *    可以拿到 RenderThread 原生崩溃（SIGSEGV）这类 Java 层捕获不到的日志；
 * 3. 下次启动时把日志显示为「上次崩溃日志（可复制）」；同时进入安全模式，关闭 Backdrop 实时采样、退回磨砂材质，优先保证能启动。
 * 正常启动（没有崩溃记录）时完全不提示、不改变界面。
 */
object CrashGuard {
    private const val PREFS = "tuxing_crash"
    private const val KEY_JAVA_TRACE = "pending_java_trace"
    private const val KEY_SHOWN_EXIT_TS = "shown_exit_ts"
    private const val MAX_TRACE_CHARS = 48_000
    private const val MAX_TRACE_BYTES = 128 * 1024

    /// 本次进程启动时收集到的待展示崩溃日志；为空表示上次运行正常。
    @Volatile
    var pendingReport: String? = null
        private set

    /// 安全模式：上次运行崩溃过时开启，关闭 Backdrop 实时采样（见 [canSampleBackdrop]）。
    @Volatile
    var safeMode: Boolean = false
        private set

    /// 在 Application.onCreate 中调用一次。
    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = formatThrowable(thread, error)
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_JAVA_TRACE, trace)
                    .commit()
            } catch (_: Throwable) {
                // 崩溃处理本身绝不能再抛异常
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    /// 在 Application.onCreate 中、setContent 之前调用：读取待展示日志并决定是否进入安全模式。
    fun collectAtStartup(app: Application) {
        try {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val exitReport = collectSystemExitReport(app, prefs)
            val javaTrace = prefs.getString(KEY_JAVA_TRACE, null)?.takeIf { it.isNotBlank() }
            val report = when {
                javaTrace != null -> javaTrace
                exitReport != null -> exitReport
                else -> null
            }
            pendingReport = report
            safeMode = report != null
            prefs.edit().putLong("last_boot_ts", now).apply()
        } catch (_: Throwable) {
            pendingReport = null
            safeMode = false
        }
    }

    /// 用户关闭崩溃日志后调用：清除待展示记录；本次进程内保持安全模式（下次启动自动恢复正常特效）。
    fun consumePending(context: Context) {
        pendingReport = null
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_JAVA_TRACE)
                .commit()
        } catch (_: Throwable) {
        }
    }

    private fun collectSystemExitReport(app: Context, prefs: SharedPreferences): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
            val infos = am.getHistoricalProcessExitReasons(app.packageName, 0, 10) ?: return null
            val shownTs = prefs.getLong(KEY_SHOWN_EXIT_TS, 0L)
            val candidate = infos
                .asSequence()
                .filter { it.processName == null || it.processName == app.packageName }
                .filter {
                    it.reason == ApplicationExitInfo.REASON_CRASH ||
                        it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                        it.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE ||
                        it.reason == ApplicationExitInfo.REASON_ANR
                }
                .filter { it.timestamp > shownTs }
                .maxByOrNull { it.timestamp }
                ?: return null
            prefs.edit().putLong(KEY_SHOWN_EXIT_TS, candidate.timestamp).commit()
            buildString {
                appendLine("【系统记录的进程退出】（ApplicationExitInfo）")
                appendLine("时间：${formatTime(candidate.timestamp)}")
                appendLine("原因：${reasonLabel(candidate.reason)}（code=${candidate.reason}）")
                appendLine("进程：${candidate.processName ?: app.packageName}")
                candidate.description?.takeIf { it.isNotBlank() }?.let { appendLine("描述：$it") }
                val trace = readExitTrace(candidate)
                if (!trace.isNullOrBlank()) {
                    appendLine()
                    appendLine("---- 系统保存的堆栈 ----")
                    append(trace)
                }
                appendLine()
                appendLine(deviceLine())
                appendLine(appVersionLine(app))
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readExitTrace(info: ApplicationExitInfo): String? {
        return try {
            val input = info.traceInputStream ?: return null
            val out = java.io.ByteArrayOutputStream()
            input.use { stream ->
                val buffer = ByteArray(8192)
                var total = 0
                while (total < MAX_TRACE_BYTES) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
            }
            val raw = String(out.toByteArray(), Charsets.UTF_8)
            // 只保留可打印字符（换行 / 制表符保留），避免二进制 ANR proto 把界面刷成乱码。
            raw.asSequence()
                .map { ch -> if (ch == '\n' || ch == '\r' || ch == '\t' || ch.code in 32..126 || ch.code > 127) ch else '.' }
                .joinToString("")
                .take(MAX_TRACE_CHARS)
        } catch (_: Throwable) {
            null
        }
    }

    private fun reasonLabel(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "Java 未捕获异常"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "原生崩溃（native / RenderThread）"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "应用初始化失败"
        ApplicationExitInfo.REASON_ANR -> "无响应（ANR）"
        else -> "其他（$reason）"
    }

    private fun formatThrowable(thread: Thread, error: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        pw.println("【未捕获异常】")
        pw.println("时间：${formatTime(System.currentTimeMillis())}")
        pw.println("线程：${thread.name}")
        pw.println(deviceLine())
        pw.println()
        pw.println("---- 堆栈 ----")
        error.printStackTrace(pw)
        pw.flush()
        return sw.toString().take(MAX_TRACE_CHARS)
    }

    private fun deviceLine(): String =
        "设备：${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）"

    private fun appVersionLine(context: Context): String {
        return try {
            val pm = context.packageManager
            val info = pm.getPackageInfo(context.packageName, 0)
            "版本：${info.versionName ?: "?"}（${info.longVersionCode}）"
        } catch (_: Throwable) {
            "版本：?"
        }
    }

    private fun formatTime(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))
}
