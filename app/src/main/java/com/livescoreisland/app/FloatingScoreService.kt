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
            dp(292), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(110) }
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
        root.setPadding(dp(14), dp(13), dp(14), dp(12))
        root.background = rounded(0xF20A1D35.toInt(), 20)

        val live = status.contains("LIVE", true) || status.contains("HALF", true) ||
            status.contains("1ST", true) || status.contains("2ND", true) ||
            status.contains("'", true)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val leagueLabel = text(league.uppercase().replace(".", " "), 10f, true).apply {
            setTextColor(0xFFB8D9FF.toInt())
            maxLines = 1
        }
        header.addView(leagueLabel, LinearLayout.LayoutParams(0, dp(24), 1f))
        val stateLabel = text(if (live) "● LIVE" else status.uppercase().ifBlank { "SCHEDULED" }, 10f, true).apply {
            setTextColor(if (live) 0xFF62E6A6.toInt() else 0xFFB8C7D9.toInt())
        }
        header.addView(stateLabel)
        root.addView(header)

        val accent = View(this).apply {
            background = rounded(0xFF287FE8.toInt(), 4)
        }
        root.addView(accent, LinearLayout.LayoutParams(-1, dp(2)).apply {
            topMargin = dp(7)
            bottomMargin = dp(10)
        })

        fun teamRow(name: String, crest: String, teamScore: String, delay: Long): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(5), dp(2), dp(5))
            }
            val crestView = logo(crest).apply {
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    rightMargin = dp(11)
                }
                alpha = 0f
                scaleX = 0.9f
                scaleY = 0.9f
            }
            row.addView(crestView)
            val teamName = text(name, 13f, true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(white)
            }
            row.addView(teamName, LinearLayout.LayoutParams(0, dp(38), 1f))
            val scoreText = text(teamScore.ifBlank { "–" }, 19f, true).apply {
                gravity = Gravity.CENTER
                setTextColor(white)
                minWidth = dp(28)
            }
            row.addView(scoreText)
            crestView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(delay).setDuration(260)
                .setInterpolator(DecelerateInterpolator()).start()
            return row
        }

        if (expanded) {
            root.addView(teamRow(home, homeLogo, score.substringBefore("-").trim(), 40L))
            val divider = View(this).apply { setBackgroundColor(0xFF29415B.toInt()) }
            root.addView(divider, LinearLayout.LayoutParams(-1, dp(1)).apply {
                leftMargin = dp(46)
            })
            root.addView(teamRow(away, awayLogo, score.substringAfter("-", "").trim().ifBlank { "–" }, 100L))
            val footer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(8), dp(2), 0)
            }
            footer.addView(text(if (live) "MATCH IN PLAY" else status.uppercase().ifBlank { "MATCH CENTRE" }, 9f, true).apply {
                setTextColor(if (live) 0xFF62E6A6.toInt() else 0xFF8CC5FF.toInt())
            }, LinearLayout.LayoutParams(0, dp(18), 1f))
            footer.addView(text("TAP TO MINIMISE", 8f, true).apply {
                setTextColor(0xFF8CC5FF.toInt())
            })
            root.addView(footer)
        } else {
            val compact = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(5), 0, 0)
            }
            compact.addView(text(home, 10f, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0, dp(24), 1f))
            compact.addView(text(score.ifBlank { "–  –" }, 16f, true).apply {
                gravity = Gravity.CENTER
                setTextColor(white)
            })
            compact.addView(text(away, 10f, true).apply {
                gravity = Gravity.END
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, dp(24), 1f))
            root.addView(compact)
        }

        if (live) {
            stateLabel.alpha = 0.72f
            stateLabel.animate().alpha(1f).setDuration(650).start()
        }
    }

    private fun poll() {
        thread(name = "score-poller") {
            while (running) {
                try {
                    val c = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/$league/summary?event=$event")
                        .openConnection() as HttpURLConnection
                    c.connectTimeout = 9000
                    c.readTimeout = 9000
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
                try { Thread.sleep(20000) } catch (_: Exception) { }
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