package com.example.util

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object AppLogger {

    private const val PREFS_NAME = "wddashboard_prefs"
    private const val PREF_ENABLE_LOGS = "pref_enable_logs"
    private const val LOG_FILE_NAME = "diagnostics.log"
    private const val MAX_LOG_SIZE_BYTES = 500 * 1024L // 500 KB limit
    private const val TRIM_TARGET_BYTES = 250 * 1024L // Trim to ~250 KB

    private val isEnabled = AtomicBoolean(false)
    private val currentScreen = AtomicReference("MainScreen")
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    private var appContext: Context? = null
    private var defaultUncaughtHandler: Thread.UncaughtExceptionHandler? = null

    // Watchdog variables
    private var watchdogThread: HandlerThread? = null
    private var watchdogHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lastHeartbeat = AtomicLong(0)
    private val lastLoggedFreezeTime = AtomicLong(0)
    private var watchdogRunning = false

    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(PREF_ENABLE_LOGS, false)
        isEnabled.set(enabled)

        setupUncaughtExceptionHandler()

        if (enabled) {
            logInfo("SYSTEM", "Aplicación iniciada con registro de diagnóstico HABILITADO.")
            startWatchdog()
        }
    }

    fun isLoggingEnabled(): Boolean = isEnabled.get()

    fun setLoggingEnabled(context: Context, enabled: Boolean) {
        isEnabled.set(enabled)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(PREF_ENABLE_LOGS, enabled).apply()

        if (enabled) {
            logInfo("SYSTEM", "=== REGISTRO DE DIAGNÓSTICO REHABILITADO POR EL USUARIO ===")
            startWatchdog()
        } else {
            logInfo("SYSTEM", "=== REGISTRO DE DIAGNÓSTICO DESHABILITADO POR EL USUARIO ===")
            stopWatchdog()
        }
    }

    fun setCurrentScreen(screenName: String) {
        currentScreen.set(screenName)
    }

    fun getCurrentScreen(): String = currentScreen.get()

    // --- Logging Methods ---

    fun logInfo(tag: String, message: String) {
        writeEntry("INFO", tag, message, null)
    }

    fun logWarning(tag: String, message: String) {
        writeEntry("WARN", tag, message, null)
    }

    fun logError(tag: String, message: String, throwable: Throwable? = null) {
        writeEntry("ERROR", tag, message, throwable)
    }

    fun logBreadcrumb(action: String, details: String = "") {
        if (!isEnabled.get()) return
        val msg = if (details.isNotBlank()) "$action -> $details" else action
        writeEntry("BREADCRUMB", "UI_ACTION", msg, null)
    }

    private fun writeEntry(level: String, tag: String, message: String, throwable: Throwable?) {
        if (!isEnabled.get()) return

        val timestamp = synchronized(dateFormat) { dateFormat.format(Date()) }
        val screen = currentScreen.get()
        val memMb = getUsedMemoryMb()
        val sanitizedMsg = sanitize(message)

        val logLine = StringBuilder()
            .append("[$timestamp] [$level/$tag] [Screen: $screen] [Mem: ${memMb}MB] $sanitizedMsg\n")

        if (throwable != null) {
            logLine.append("Exception: ${throwable.javaClass.name}: ${throwable.message}\n")
            throwable.stackTrace.take(15).forEach { element ->
                logLine.append("   at $element\n")
            }
        }

        val textToAppend = logLine.toString()

        GlobalScope.launch(Dispatchers.IO) {
            try {
                val ctx = appContext ?: return@launch
                val logDir = File(ctx.filesDir, "logs").apply { if (!exists()) mkdirs() }
                val logFile = File(logDir, LOG_FILE_NAME)

                // Rotate if size exceeds limit
                if (logFile.exists() && logFile.length() > MAX_LOG_SIZE_BYTES) {
                    trimLogFile(logFile)
                }

                logFile.appendText(textToAppend)
            } catch (_: Exception) {
                // Ignore log write errors to prevent log system from crashing app
            }
        }
    }

    private fun sanitize(input: String): String {
        // Redact passwords or sensitive parameters if present
        return input.replace(Regex("(?i)(password|pass|clave|secret|token)=([^&\\s,]+)"), "$1=********")
    }

    private fun getUsedMemoryMb(): Long {
        val runtime = Runtime.getRuntime()
        val used = runtime.totalMemory() - runtime.freeMemory()
        return used / (1024 * 1024)
    }

    private fun trimLogFile(logFile: File) {
        try {
            if (!logFile.exists()) return
            val text = logFile.readText()
            if (text.length > TRIM_TARGET_BYTES.toInt()) {
                val trimmed = text.takeLast(TRIM_TARGET_BYTES.toInt())
                val cleanStart = trimmed.indexOf("\n[")
                val finalContent = if (cleanStart != -1) {
                    "[TRUNCATED OLD LOGS...]\n" + trimmed.substring(cleanStart + 1)
                } else {
                    "[TRUNCATED OLD LOGS...]\n" + trimmed
                }
                logFile.writeText(finalContent)
            }
        } catch (_: Exception) {}
    }

    // --- Uncaught Exception Handler ---

    private fun setupUncaughtExceptionHandler() {
        if (defaultUncaughtHandler == null) {
            defaultUncaughtHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                if (isEnabled.get()) {
                    val msg = "¡EXCEPCIÓN NO CONTROLADA EN HILO '${thread.name}'! La app se cerrará."
                    logError("CRASH", msg, throwable)
                    // Wait briefly for file write
                    SystemClock.sleep(200)
                }
                defaultUncaughtHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    // --- Watchdog for UI Thread Freezes & Slow Frames ---

    @Synchronized
    private fun startWatchdog() {
        if (watchdogRunning) return
        watchdogRunning = true

        watchdogThread = HandlerThread("MainThreadWatchdog").apply {
            start()
            watchdogHandler = Handler(looper)
        }

        val watchdogRunnable = object : Runnable {
            override fun run() {
                if (!watchdogRunning || !isEnabled.get()) return

                val startTime = SystemClock.uptimeMillis()
                val isCompleted = AtomicBoolean(false)

                // Post a heartbeat to main thread
                mainHandler.post {
                    isCompleted.set(true)
                    lastHeartbeat.set(SystemClock.uptimeMillis())
                }

                // Wait 1000ms to see if main thread executes the heartbeat
                SystemClock.sleep(1000)

                val elapsed = SystemClock.uptimeMillis() - startTime
                if (!isCompleted.get()) {
                    // Main thread is blocked! Wait up to 1500ms more to measure exact stall duration
                    val waitExtra = 1500L
                    val checkTime = SystemClock.uptimeMillis()
                    while (!isCompleted.get() && (SystemClock.uptimeMillis() - checkTime) < waitExtra) {
                        SystemClock.sleep(200)
                    }

                    val totalStallMs = SystemClock.uptimeMillis() - startTime
                    val now = SystemClock.uptimeMillis()

                    // Avoid duplicate logging of the same hang within 3 seconds
                    if (now - lastLoggedFreezeTime.get() > 3000L) {
                        lastLoggedFreezeTime.set(now)

                        val mainThread = Looper.getMainLooper().thread
                        val stackTrace = mainThread.stackTrace
                        val sb = StringBuilder()
                        sb.append("¡CONGELACIÓN / LENTITUD DEL HILO PRINCIPAL DETECTADA! Duración: ").append(totalStallMs).append(" ms.\n")
                        sb.append("Stack trace del hilo principal (UI):\n")
                        stackTrace.take(20).forEach { element ->
                            sb.append("   at ").append(element.toString()).append("\n")
                        }

                        logError("WATCHDOG_FREEZE", sb.toString(), null)
                    }
                }

                // Schedule next check in 1.5 seconds
                watchdogHandler?.postDelayed(this, 1500)
            }
        }

        watchdogHandler?.post(watchdogRunnable)
    }

    @Synchronized
    private fun stopWatchdog() {
        watchdogRunning = false
        watchdogThread?.quitSafely()
        watchdogThread = null
        watchdogHandler = null
    }

    // --- Log File Management (Copy & Clear) ---

    fun getLogFileContent(context: Context): String {
        return try {
            val logFile = File(File(context.filesDir, "logs"), LOG_FILE_NAME)
            if (logFile.exists() && logFile.length() > 0) {
                logFile.readText()
            } else ""
        } catch (e: Exception) {
            "Error al leer archivo de logs: ${e.message}"
        }
    }

    fun getLogFileSizeKb(context: Context): Long {
        return try {
            val logFile = File(File(context.filesDir, "logs"), LOG_FILE_NAME)
            if (logFile.exists()) logFile.length() / 1024 else 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun clearLogs(context: Context): Boolean {
        return try {
            val logFile = File(File(context.filesDir, "logs"), LOG_FILE_NAME)
            if (logFile.exists()) {
                logFile.delete()
            }
            if (isEnabled.get()) {
                logInfo("SYSTEM", "=== ARCHIVO DE LOGS REINICIADO / BORRADO POR EL USUARIO ===")
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
