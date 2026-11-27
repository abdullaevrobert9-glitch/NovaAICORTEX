package ru.nikeboss.nova

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat

class IslandService : Service() {
    companion object {
        var running = false
        private var pill: TextView? = null
        fun setState(text: String) { pill?.post { pill?.text = "✦ $text" } }
    }

    private lateinit var wm: WindowManager
    private lateinit var island: TextView

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("nova", "Нова", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, NotificationCompat.Builder(this, "nova")
            .setSmallIcon(android.R.drawable.star_on)
            .setContentTitle("Нова на связи")
            .setOngoing(true).build())

        wm = getSystemService(WindowManager::class.java)
        island = TextView(this).apply {
            text = "✦ Нова"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(44, 22, 44, 22)
            background = GradientDrawable().apply { cornerRadius = 80f; setColor(Color.parseColor("#EE000000")) }
            setOnClickListener {
                startActivity(Intent(this@IslandService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            setOnLongClickListener { stopSelf(); true }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 10 }
        wm.addView(island, lp)
        pill = island
        running = true
    }

    override fun onDestroy() {
        if (::island.isInitialized) wm.removeView(island)
        pill = null
        running = false
        super.onDestroy()
    }
}
