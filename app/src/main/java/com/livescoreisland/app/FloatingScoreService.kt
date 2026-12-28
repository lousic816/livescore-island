package com.livescoreisland.app

import android.app.*
import android.animation.ObjectAnimator
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.util.TypedValue
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class FloatingScoreService : Service() {
    private lateinit var wm: WindowManager
    private var panel: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var event = ""
    private var league = ""
    private var home = ""
    private var away = ""
    private var homeLogo = ""
    private var awayLogo = ""
    private var score = ""
    private var status = ""
    @Volatile private var running = true
    private var expanded = true
    private var lastAnimatedScore = ""
    private var pollThreadActive = false

    private val blue = Color.rgb(25, 76, 128)
    private val navy = Color.rgb(8, 25, 47)
    private val white = Color.WHITE

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel("scores", "Live scoreboard", NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        event = i?.getStringExtra("event") ?: event
        league = i?.getStringExtra("league") ?: league
        home = i?.getStringExtra("home") ?: home
        away = i?.getStringExtra("away") ?: away
        homeLogo = i?.getStringExtra("homeLogo") ?: homeLogo
        awayLogo = i?.getStringExtra("awayLogo") ?: awayLogo
        score = i?.getStringExtra("score") ?: score
        status = i?.getStringExtra("status") ?: status

        val notification = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "scores") else Notification.Builder(this)
        startForeground(2, notification.setContentTitle("Lousic Livescore")
            .setContentText("$home $score $away")
            .setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true).build())
        attach()
        poll()
        return START_STICKY
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun text(value: String, size: Float, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            setTextColor(white)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun attach() {
        if (panel != null) { refresh(); return }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(0xF20A1D35.toInt(), 18)
            elevation = dp(12).toFloat()
        }
        panel = root
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val p = WindowManager.LayoutParams(
            dp(154), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (resources.displayMetrics.widthPixels - dp(166)).coerceAtLeast(dp(8)); y = dp(180) }
        params = p
        root.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
            var dragging = false
            val touchSlop = ViewConfiguration.get(this@FloatingScoreService).scaledTouchSlop
            override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; dragging = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - downX).toInt()
                        val dy = (e.rawY - downY).toInt()
                        if (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop) dragging = true
                        if (dragging) {
                            p.x = (startX + dx).coerceAtLeast(0)
                            p.y = (startY + dy).coerceAtLeast(0)
                            try { wm.updateViewLayout(root, p) } catch (_: Exception) { }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!dragging) {
                            expanded = !expanded
                            refresh()
                        }
                        return true
                    }
                }
                return true
            }
        })
        root.alpha = 0f
        root.scaleX = 0.94f
        root.scaleY = 0.94f
        wm.addView(root, p)
        root.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(320).setInterpolator(DecelerateInterpolator()).start()
        refresh()
    }

    private fun logo(url: String): ImageView = ImageView(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        scaleType = ImageView.ScaleType.FIT_CENTER
        background = rounded(Color.rgb(22, 42, 65), 9)
        setPadding(dp(3), dp(3), dp(3), dp(3))
        setImageResource(android.R.drawable.ic_menu_gallery)
        if (url.isNotBlank()) {
            val target = this
            thread {
                try {
                    val connection = URL(url).openConnection() as HttpURLConnection
                    connection.connectTimeout = 7000
                    connection.readTimeout = 7000
                    val bitmap = BitmapFactory.decodeStream(connection.inputStream)
                    connection.disconnect()
                    if (bitmap != null) android.os.Handler(mainLooper).post { target.setImageBitmap(bitmap) }
                } catch (_: Exception) { }
            }
        }
    }

    private fun refresh() {
        val root = panel ?: return
        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(8), dp(6), dp(8), dp(6))
        root.background = rounded(Color.WHITE, 13)
        root.elevation = dp(10).toFloat()

        val live = status.contains("LIVE", true) || status.contains("HALF", true) ||
            status.contains("1ST", true) || status.contains("2ND", true) ||
            status.contains("'", true) || status.matches(Regex(".*\\d+.*"))
        val minute = Regex("\\d+").find(status)?.value?.let { "$it′" }
            ?: if (live) "LIVE" else status.take(10).uppercase()

        val timePill = TextView(this).apply {
            text = minute
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(35, 115, 245), 20)
            setPadding(dp(9), dp(3), dp(9), dp(3))
        }
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        timeRow.addView(timePill)
        root.addView(timeRow)

        val scoreRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(1))
        }
        fun miniCrest(url: String): ImageView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(android.R.drawable.ic_menu_gallery)
            if (url.isNotBlank()) {
                val target = this
                thread {
                    try {
                        val connection = URL(url).openConnection() as HttpURLConnection
                        connection.connectTimeout = 3500
                        connection.readTimeout = 3500
                        val bitmap = BitmapFactory.decodeStream(connection.inputStream)
                        connection.disconnect()
                        if (bitmap != null) android.os.Handler(mainLooper).post { target.setImageBitmap(bitmap) }
                    } catch (_: Exception) { }
                }
            }
        }
        scoreRow.addView(miniCrest(homeLogo))
        scoreRow.addView(text(score.substringBefore("-").trim().ifBlank { "0" }, 14f, true).apply {
            setTextColor(Color.rgb(220, 65, 75))
            gravity = Gravity.CENTER
            setPadding(dp(5), 0, dp(2), 0)
        })
        scoreRow.addView(text("-", 12f, true).apply {
            setTextColor(Color.rgb(110, 110, 110))
            gravity = Gravity.CENTER
        })
        scoreRow.addView(text(score.substringAfter("-", "").trim().ifBlank { "0" }, 14f, true).apply {
            setTextColor(Color.rgb(220, 65, 75))
            gravity = Gravity.CENTER
            setPadding(dp(2), 0, dp(5), 0)
        })
        scoreRow.addView(miniCrest(awayLogo))
        root.addView(scoreRow)

        if (expanded) {
            root.addView(text("$home  •  $away", 8f, true).apply {
                setTextColor(Color.DKGRAY)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        root.alpha = 1f
        root.scaleX = 1f
        root.scaleY = 1f
    }

    private fun poll() {
        if (pollThreadActive) return
        pollThreadActive = true
        thread(name = "score-poller") {
            while (running) {
                try {
                    val c = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/$league/summary?event=$event")
                        .openConnection() as HttpURLConnection
                    c.connectTimeout = 5000
                    c.readTimeout = 5000
                    c.setRequestProperty("Cache-Control", "no-cache")
                    c.setRequestProperty("Pragma", "no-cache")
                    val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    val cp = j.optJSONObject("header")?.optJSONArray("competitions")?.optJSONObject(0)
                    val teams = cp?.optJSONArray("competitors")
                    if (teams != null) {
                        var h = "0"; var a = "0"
                        for (k in 0 until teams.length()) {
                            val t = teams.getJSONObject(k)
                            if (t.optString("homeAway") == "home") h = t.optString("score", "0") else a = t.optString("score", "0")
                        }
                        score = "$h - $a"
                    }
                    status = cp?.optJSONObject("status")?.optJSONObject("type")?.optString("shortDetail", status) ?: status
                    c.disconnect()
                    android.os.Handler(mainLooper).post { refresh() }
                } catch (_: Exception) { }
                try { Thread.sleep(10000) } catch (_: Exception) { }
            }
        }
    }

    override fun onDestroy() {
        running = false
        panel?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        panel = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}