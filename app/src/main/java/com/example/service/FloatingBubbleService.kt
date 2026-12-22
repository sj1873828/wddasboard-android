package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.util.AppLogger
import kotlin.math.abs

class FloatingBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var floatView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var isForegroundStarted = false

    companion object {
        private const val CHANNEL_ID = "floating_bubble_channel"
        private const val CHANNEL_NAME = "Icono flotante"
        private const val NOTIFICATION_ID = 4001
        private const val PREFS_NAME = "wddashboard_prefs"
        private const val PREF_BUBBLE_X = "floating_bubble_pos_x"
        private const val PREF_BUBBLE_Y = "floating_bubble_pos_y"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                return
            }
            try {
                val appContext = context.applicationContext
                val intent = Intent(appContext, FloatingBubbleService::class.java)
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                AppLogger.logError("FloatingBubbleService", "Error al iniciar servicio flotante", e)
            }
        }

        fun stop(context: Context) {
            try {
                val appContext = context.applicationContext
                val intent = Intent(appContext, FloatingBubbleService::class.java)
                appContext.stopService(intent)
            } catch (_: Exception) {
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true

        // Call startForeground immediately to satisfy Android O+/14+ startForegroundService timeout
        startForegroundWithNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
        ensureFloatingBubbleAttached()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundWithNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (windowManager == null) {
            windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
        }
        ensureFloatingBubbleAttached()
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        try {
            createNotificationChannelIfNeeded()
            val notification = buildForegroundNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } catch (e: Exception) {
            AppLogger.logError("FloatingBubbleService", "Error en startForeground", e)
        }
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Mantiene visible el acceso directo flotante sobre otras aplicaciones"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildForegroundNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, openIntent, pendingIntentFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Icono flotante activo · Toca para abrir")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureFloatingBubbleAttached() {
        if (floatView != null) return
        val wm = windowManager ?: return

        val density = resources.displayMetrics.density
        val bubbleSizePx = (56 * density).toInt().coerceAtLeast(112)
        val paddingPx = (6 * density).toInt()
        val touchSlopPx = (8 * density).toInt()

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val savedX = prefs.getInt(PREF_BUBBLE_X, (24 * density).toInt())
        val savedY = prefs.getInt(PREF_BUBBLE_Y, (180 * density).toInt())

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        val outerLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
            clipChildren = false
            clipToPadding = false
        }

        val circleBackground = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E61E293B"))
            setStroke((2 * density).toInt().coerceAtLeast(2), Color.parseColor("#38BDF8"))
        }

        val bubble = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher_round)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(bubbleSizePx, bubbleSizePx).apply {
                gravity = Gravity.CENTER
            }
            background = circleBackground
            elevation = 12f * density
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
            contentDescription = "Abrir ${getString(R.string.app_name)}"
        }

        outerLayout.addView(bubble)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        outerLayout.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params?.x ?: 0
                    initialY = params?.y ?: 0
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (!isDragging && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                        isDragging = true
                    }
                    params?.let { p ->
                        p.x = initialX + dx
                        p.y = initialY + dy
                        try {
                            wm.updateViewLayout(outerLayout, p)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    params?.let { p ->
                        prefs.edit()
                            .putInt(PREF_BUBBLE_X, p.x)
                            .putInt(PREF_BUBBLE_Y, p.y)
                            .apply()
                    }
                    if (!isDragging) {
                        launchMainDashboard()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(outerLayout, params)
            floatView = outerLayout
        } catch (e: Exception) {
            AppLogger.logError("FloatingBubbleService", "No se pudo añadir el icono flotante", e)
            stopSelf()
        }
    }

    private fun launchMainDashboard() {
        try {
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(launchIntent)
        } catch (e: Exception) {
            AppLogger.logError("FloatingBubbleService", "Error al abrir la app desde el icono flotante", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        try {
            floatView?.let { view ->
                windowManager?.removeView(view)
                floatView = null
            }
        } catch (_: Exception) {
        }
        try {
            if (isForegroundStarted) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                isForegroundStarted = false
            }
        } catch (_: Exception) {
        }
    }
}
