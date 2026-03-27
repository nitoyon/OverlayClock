package com.nitoyon.overlayclock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OverlayService : Service() {

    companion object {
        var isRunning = false
            private set
    }

    private lateinit var windowManager: WindowManager
    private lateinit var textView: TextView
    private lateinit var screenshotButton: ImageView
    private lateinit var buttonParams: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private val dateFormat = SimpleDateFormat("M月d日(E) HH:mm", Locale.JAPANESE)

    private val TARGET_PACKAGE = "jp.pokemon.pokemonsleep"
    private var lastKnownPackage: String = ""
    private var screenshotButtonEnabled = true

    // Drag state
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    private val updateRunnable = object : Runnable {
        override fun run() {
            val foregroundApp = getForegroundPackageName()
            if (foregroundApp != null) {
                lastKnownPackage = foregroundApp
            }
            if (lastKnownPackage == TARGET_PACKAGE) {
                textView.text = dateFormat.format(Date())
                textView.visibility = View.VISIBLE
                screenshotButton.visibility = if (screenshotButtonEnabled) View.VISIBLE else View.INVISIBLE
            } else {
                textView.visibility = View.INVISIBLE
                screenshotButton.visibility = View.INVISIBLE
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        startForegroundWithNotification()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        // Clock overlay
        textView = TextView(this).apply {
            text = dateFormat.format(Date())
            setTextColor(Color.WHITE)
            textSize = 14f
            background = GradientDrawable().apply {
                setColor(Color.argb(128, 0, 0, 0))
                cornerRadius = 16f
            }
            typeface = ResourcesCompat.getFont(this@OverlayService, R.font.mplus1p_extrabold)
            setPadding(16, 8, 16, 8)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 48
            y = 16
        }

        textView.setOnClickListener {
            screenshotButtonEnabled = !screenshotButtonEnabled
            if (lastKnownPackage == TARGET_PACKAGE) {
                screenshotButton.visibility = if (screenshotButtonEnabled) View.VISIBLE else View.INVISIBLE
            }
        }

        windowManager.addView(textView, params)

        // Screenshot button
        val buttonSizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 64f, resources.displayMetrics
        ).toInt()
        val iconPaddingPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 16f, resources.displayMetrics
        ).toInt()
        val borderWidthPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 2f, resources.displayMetrics
        ).toInt()

        screenshotButton = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_camera)
            setColorFilter(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(180, 50, 50, 50))
                setStroke(borderWidthPx, Color.argb(200, 255, 255, 255))
            }
            setPadding(iconPaddingPx, iconPaddingPx, iconPaddingPx, iconPaddingPx)
        }

        buttonParams = WindowManager.LayoutParams(
            buttonSizePx,
            buttonSizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 24f, resources.displayMetrics
            ).toInt()
            y = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 96f, resources.displayMetrics
            ).toInt()
        }

        screenshotButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = buttonParams.x
                    initialY = buttonParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    // For BOTTOM|END gravity, x increases leftward, y increases upward
                    buttonParams.x = initialX - (event.rawX - initialTouchX).toInt()
                    buttonParams.y = initialY - (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(screenshotButton, buttonParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (Math.abs(dx) < 10 && Math.abs(dy) < 10) {
                        takeScreenshot()
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(screenshotButton, buttonParams)
        handler.post(updateRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacks(updateRunnable)
        windowManager.removeView(textView)
        windowManager.removeView(screenshotButton)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun showOverlayMessage(message: String) {
        val messageView = TextView(this).apply {
            text = message
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.argb(200, 50, 50, 50))
                cornerRadius = 24f
            }
            setPadding(32, 16, 32, 16)
        }

        val messageParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        windowManager.addView(messageView, messageParams)
        handler.postDelayed({
            try {
                windowManager.removeView(messageView)
            } catch (_: Exception) {}
        }, 3000)
    }

    private fun takeScreenshot() {
        val service = ScreenshotAccessibilityService.instance
        if (service == null) {
            showOverlayMessage("ユーザー補助サービスが有効になっていません\n設定画面を開きます…")
            handler.postDelayed({
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }, 1500)
            return
        }

        // Hide screenshot button so it doesn't appear in the screenshot
        // (keep the clock visible so the date/time is captured)
        screenshotButton.visibility = View.INVISIBLE

        handler.postDelayed({
            service.takeScreenshot()
            // Restore button visibility after a delay for the screenshot to complete
            handler.postDelayed({
                if (lastKnownPackage == TARGET_PACKAGE && screenshotButtonEnabled) {
                    screenshotButton.visibility = View.VISIBLE
                }
            }, 500)
        }, 200)
    }

    private fun getForegroundPackageName(): String? {
        val usageStatsManager = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val usageEvents = usageStatsManager.queryEvents(now - 10_000, now)
        val event = android.app.usage.UsageEvents.Event()
        var lastPackage: String? = null
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            if (event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) {
                lastPackage = event.packageName
            }
        }
        return lastPackage
    }

    private fun startForegroundWithNotification() {
        val channelId = "overlay_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "オーバーレイ時計",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification = Notification.Builder(this, channelId)
            .setContentTitle("時計オーバーレイ")
            .setContentText("時刻を表示中")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()

        startForeground(1, notification)
    }
}
