package com.livescoreisland.app

import android.app.*
import android.animation.ObjectAnimator
import android.animation.AnimatorSet
import android.content.Intent
import android.graphics.Bitmap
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
    private val crestCache = mutableMapOf<String, Bitmap>()
    private var lastEventIds = mutableSetOf<String>()
    private var eventBaselineReady = false
    private var lastStatusCategory = ""
    private var momentBanner: TextView? = null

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
            dp(132), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (resources.displayMetrics.widthPixels - dp(140)).coerceAtLeast(dp(6)); y = dp(180) }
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
        if (statusCategory(status) == "FULL") {
            root.post { showFullTimeCelebration() }
        }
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

    private fun miniCrest(url: String): ImageView {
        val image = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(Color.rgb(22, 42, 65), 6)
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        if (url.isBlank()) return image
        synchronized(crestCache) {
            crestCache[url]?.let { image.setImageBitmap(it); return image }
        }
        thread(name = "overlay-crest") {
            var connection: HttpURLConnection? = null
            var bitmap: Bitmap? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                bitmap = BitmapFactory.decodeStream(connection.inputStream)
                if (bitmap != null) synchronized(crestCache) { crestCache[url] = bitmap!! }
                if (bitmap != null) android.os.Handler(mainLooper).post { image.setImageBitmap(bitmap) }
            } catch (_: Exception) {
            } finally { connection?.disconnect() }
        }
        return image
    }

    private fun refresh() {
        val root = panel ?: return
        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(5), dp(4), dp(5), dp(4))
        root.background = rounded(0xF20A1D35.toInt(), 11)
        root.elevation = dp(8).toFloat()
        val live = status.contains("LIVE", true) || status.contains("HALF", true) ||
            status.contains("1ST", true) || status.contains("2ND", true) ||
            status.contains("'", true) || status.matches(Regex(".*\\d+.*"))
        val addedTime = Regex("(\\d{1,2})\\s*['′]?\\s*\\+\\s*(\\d{1,2})").find(status)
        val minute = when {
            addedTime != null -> "${addedTime.groupValues[1]}+${addedTime.groupValues[2]}′"
            Regex("\\d{1,2}\\s*['′]").containsMatchIn(status) ->
                Regex("\\d{1,2}").find(status)?.value?.plus("′") ?: status.take(8).uppercase()
            else -> Regex("\\d+").find(status)?.value?.let { it + "′" }
                ?: if (live) "LIVE" else status.take(8).uppercase()
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val statusLabel = text(if (statusCategory(status) == "FULL") "FULL TIME" else "LIVE SCORE", 7f, true).apply {
            setTextColor(if (statusCategory(status) == "FULL") Color.rgb(105, 220, 165) else Color.rgb(145, 175, 210))
        }
        topRow.addView(statusLabel, LinearLayout.LayoutParams(0, dp(18), 1f))
        val close = text("×", 17f, true).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(55, 75, 98), 7)
            isClickable = true
            isFocusable = true
            contentDescription = "Close floating scoreboard"
            setOnClickListener { stopSelf() }
        }
        topRow.addView(close, LinearLayout.LayoutParams(dp(22), dp(20)))
        root.addView(topRow)

        val scoreRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            tag = "score-row"
        }
        scoreRow.addView(miniCrest(homeLogo))
        scoreRow.addView(text(score.substringBefore("-").trim().ifBlank { "0" }, 13f, true).apply {
            setTextColor(white); gravity = Gravity.CENTER; setPadding(dp(4), 0, dp(2), 0); tag = "home-score"
        })
        scoreRow.addView(text(":", 11f, true).apply {
            setTextColor(Color.rgb(130, 165, 205)); gravity = Gravity.CENTER
        })
        scoreRow.addView(text(score.substringAfter("-", "").trim().ifBlank { "0" }, 13f, true).apply {
            setTextColor(white); gravity = Gravity.CENTER; setPadding(dp(2), 0, dp(4), 0); tag = "away-score"
        })
        scoreRow.addView(miniCrest(awayLogo))
        root.addView(scoreRow)
        val info = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        info.addView(text(minute, 8f, true).apply {
            setTextColor(if (live) Color.rgb(72, 220, 150) else Color.rgb(160, 185, 215))
            gravity = Gravity.CENTER; maxLines = 1
        })
        if (expanded) info.addView(text("  ·  " + home + " vs " + away, 7f, true).apply {
            setTextColor(Color.rgb(205, 220, 238)); gravity = Gravity.CENTER
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        root.addView(info)
        root.alpha = 1f
        root.scaleX = 1f
        root.scaleY = 1f
    }

    private fun animateScoreChange() {
        val root = panel ?: return
        val scoreRow = root.findViewWithTag<View>("score-row") ?: root
        scoreRow.animate().cancel()
        scoreRow.scaleX = 1f
        scoreRow.scaleY = 1f
        scoreRow.animate().scaleX(1.16f).scaleY(1.16f).setDuration(180)
            .withEndAction {
                scoreRow.animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator()).start()
            }.start()
    }

    private fun showMoment(label: String, color: Int) {
        val root = panel ?: return
        momentBanner?.let { root.removeView(it) }
        val banner = text(label, 10f, true).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = rounded(color, 7)
            alpha = 0f
            scaleX = 0.72f
            scaleY = 0.72f
        }
        momentBanner = banner
        root.addView(banner, 0, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        banner.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
            .setInterpolator(OvershootInterpolator()).withEndAction {
                banner.postDelayed({
                    if (momentBanner === banner) {
                        banner.animate().alpha(0f).translationY(-dp(5).toFloat()).setDuration(250)
                            .withEndAction {
                                if (momentBanner === banner) {
                                    root.removeView(banner)
                                    momentBanner = null
                                }
                            }.start()
                    }
                }, 2600)
            }.start()
        val pulse = ObjectAnimator.ofFloat(root, View.ELEVATION, dp(8).toFloat(), dp(18).toFloat(), dp(8).toFloat())
        pulse.duration = 650
        pulse.start()
    }

    private fun showFullTimeCelebration() {
        val root = panel ?: return
        showMoment("FULL-TIME  ✓", Color.rgb(25, 145, 95))
        root.animate().cancel()
        root.scaleX = 1f
        root.scaleY = 1f
        root.animate().scaleX(1.10f).scaleY(1.10f).setDuration(240)
            .setInterpolator(OvershootInterpolator()).withEndAction {
                root.animate().scaleX(1f).scaleY(1f).setDuration(320)
                    .setInterpolator(DecelerateInterpolator()).start()
            }.start()
        val flash = ObjectAnimator.ofFloat(root, View.ALPHA, 1f, 0.72f, 1f, 0.82f, 1f)
        flash.duration = 700
        flash.start()
    }

    private fun statusCategory(value: String): String {
        val v = value.lowercase()
        return when {
            v.contains("full") || v == "ft" -> "FULL"
            v.contains("half") || v == "ht" -> "HALF"
            v.contains("live") || v.contains("1st") || v.contains("2nd") || v.contains("period") -> "LIVE"
            v.contains("scheduled") || v.contains("not started") -> "PRE"
            else -> v
        }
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
                    var newScore = score
                    if (teams != null) {
                        var h = "0"; var a = "0"
                        for (k in 0 until teams.length()) {
                            val t = teams.getJSONObject(k)
                            if (t.optString("homeAway") == "home") h = t.optString("score", "0")
                            else a = t.optString("score", "0")
                        }
                        newScore = "$h - $a"
                    }
                    val newStatus = cp?.optJSONObject("status")?.optJSONObject("type")
                        ?.optString("shortDetail", status) ?: status
                    val newCategory = statusCategory(newStatus)
                    val oldCategory = statusCategory(status)
                    val oldParts = Regex("\\d+").findAll(score).map { it.value.toIntOrNull() ?: 0 }.toList()
                    val newParts = Regex("\\d+").findAll(newScore).map { it.value.toIntOrNull() ?: 0 }.toList()
                    val scoreChanged = newScore != score
                    val categoryChanged = newCategory != oldCategory
                    val eventIdsNow = mutableSetOf<String>()
                    val eventMessages = mutableListOf<Triple<String, String, Int>>()
                    val plays = j.optJSONArray("plays") ?: j.optJSONArray("keyEvents")
                    if (plays != null) {
                        for (i in 0 until plays.length()) {
                            val play = plays.optJSONObject(i) ?: continue
                            val id = play.optString("id", play.optString("sequenceNumber", "play-$i"))
                            val detail = (play.optString("text") + " " +
                                play.optJSONObject("type")?.optString("text", "")).lowercase()
                            if (id.isNotBlank()) eventIdsNow.add(id)
                            when {
                                detail.contains("red card") -> eventMessages.add(Triple(id, "RED CARD", Color.rgb(210, 48, 58)))
                                detail.contains("yellow card") -> eventMessages.add(Triple(id, "YELLOW CARD", Color.rgb(205, 155, 25)))
                                detail.contains("goal") -> eventMessages.add(Triple(id, "GOAL!", Color.rgb(25, 160, 100)))
                            }
                        }
                    }
                    val newIds = eventIdsNow - lastEventIds
                    val newlyAddedEvent = if (eventBaselineReady) eventMessages.lastOrNull { newIds.contains(it.first) } else null
                    if (!eventBaselineReady) eventBaselineReady = true
                    lastEventIds = eventIdsNow
                    c.disconnect()

                    android.os.Handler(mainLooper).post {
                        if (scoreChanged) {
                            score = newScore
                            status = newStatus
                            refresh()
                            animateScoreChange()
                            val homeScored = newParts.isNotEmpty() && oldParts.isNotEmpty() && newParts[0] > oldParts[0]
                            val awayScored = newParts.size > 1 && oldParts.size > 1 && newParts[1] > oldParts[1]
                            val goalLabel = when {
                                homeScored -> "GOAL!  $home"
                                awayScored -> "GOAL!  $away"
                                else -> "GOAL!"
                            }
                            showMoment(goalLabel, Color.rgb(25, 160, 100))
                        } else if (categoryChanged) {
                            status = newStatus
                            refresh()
                            when (newCategory) {
                                "HALF" -> showMoment("HALF-TIME", Color.rgb(45, 100, 180))
                                "FULL" -> showFullTimeCelebration()
                                "LIVE" -> if (oldCategory == "PRE") showMoment("KICK-OFF!", Color.rgb(25, 125, 90))
                            }
                        } else {
                            status = newStatus
                        }
                        if (newlyAddedEvent != null && !scoreChanged) {
                            showMoment(newlyAddedEvent.second, newlyAddedEvent.third)
                        }
                    }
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