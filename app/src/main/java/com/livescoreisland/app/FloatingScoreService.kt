package com.livescoreisland.app

import android.app.*
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

private data class DetectedPlay(val id: String, val text: String, val team: String?, val scoring: Boolean, val scorer: String?, val minute: String)

class FloatingScoreService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val overlays = java.util.concurrent.ConcurrentHashMap<String, Overlay>()
    private val blue = Color.rgb(35, 126, 235)
    private val navy = Color.rgb(7, 20, 39)
    private val softWhite = Color.rgb(239, 246, 255)
    private val mutedBlue = Color.rgb(160, 190, 224)
    private val white = Color.WHITE
    private val maxOverlays = 5
    private val crestCache = ConcurrentHashMap<String, Bitmap>()
    private var closeTarget: TextView? = null

    private data class Overlay(
        val id: String, val league: String, var home: String, var away: String,
        var homeLogo: String, var awayLogo: String, var homeScore: String,
        var awayScore: String, var detail: String, var state: String,
        var expanded: Boolean = false, var fake: Boolean = false, var eventBanner: String? = null, var view: LinearLayout? = null,
        var params: WindowManager.LayoutParams? = null, var pollVersion: Int = 0,
        var clockBaseMinute: Int = 0, var clockStartedAt: Long = 0L, var clockPeriod: Int = 0, var clockView: TextView? = null,
        var eventRunning: Boolean = false, var eventToken: Int = 0, var eventType: String = "",
        var kickoffTime: String = "", var eventTeam: String = "home", var popupWidth: Int = 156,
        val scorers: MutableList<String> = mutableListOf(),
        var eventBaselineLoaded: Boolean = false, var statusBaselineLoaded: Boolean = false, val seenEventIds: MutableSet<String> = mutableSetOf()
    )

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        handler.post(clockTicker)
        if (Build.VERSION.SDK_INT >= 26) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel("scores", "Live scoreboard", NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "scores") else Notification.Builder(this)
        startForeground(2, notification.setContentTitle("Lousic Livescore")
            .setContentText("Floating match scoreboards").setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true).build())

        val id = intent?.getStringExtra("event").orEmpty()
        if (id.isBlank()) return START_NOT_STICKY
        val league = intent?.getStringExtra("league").orEmpty()
        val existing = overlays[id]
        if (existing != null) {
            existing.homeScore = intent?.getStringExtra("score")?.substringBefore(" - ") ?: existing.homeScore
            existing.awayScore = intent?.getStringExtra("score")?.substringAfter(" - ") ?: existing.awayScore
            existing.detail = intent?.getStringExtra("status") ?: existing.detail
            existing.kickoffTime = intent?.getStringExtra("kickoffTime") ?: existing.kickoffTime
            existing.eventTeam = intent?.getStringExtra("event_team") ?: existing.eventTeam
            existing.state = stateFrom(existing.detail, existing.state)
            if (intent?.getBooleanExtra("simulate_goal", false) == true || intent?.getBooleanExtra("simulate_event", false) == true) {
                val updatedScore = intent.getStringExtra("score").orEmpty().split(" - ")
                existing.homeScore = updatedScore.getOrNull(0) ?: existing.homeScore
                existing.awayScore = updatedScore.getOrNull(1) ?: existing.awayScore
                playEventSequence(existing, intent?.getStringExtra("event_type") ?: "goal",
                    intent?.getStringExtra("event_detail") ?: "Demo Player • 67′")
            }
            render(existing)
            if (!existing.fake) poll(existing)
            return START_NOT_STICKY
        }
        if (overlays.size >= maxOverlays) {
            android.widget.Toast.makeText(this, "Maximum 5 floating matches. Close one first.", android.widget.Toast.LENGTH_LONG).show()
            return START_NOT_STICKY
        }
        val score = intent?.getStringExtra("score").orEmpty()
        val item = Overlay(
            id, league,
            intent?.getStringExtra("home").orEmpty(), intent?.getStringExtra("away").orEmpty(),
            intent?.getStringExtra("homeLogo").orEmpty(), intent?.getStringExtra("awayLogo").orEmpty(),
            score.substringBefore(" - ").ifBlank { "0" }, score.substringAfter(" - ", "").ifBlank { "0" },
            intent?.getStringExtra("status").orEmpty(),
            stateFrom(intent?.getStringExtra("status").orEmpty(), "pre"),
            fake = intent?.getBooleanExtra("fake", false) == true,
            eventBanner = null,
            kickoffTime = intent?.getStringExtra("kickoffTime").orEmpty(),
            eventTeam = intent?.getStringExtra("event_team") ?: "home",
            popupWidth = 164
        )
        item.clockBaseMinute = parseMinute(item.detail)
        item.clockStartedAt = SystemClock.elapsedRealtime()
        overlays[id] = item
        attach(item)
        if (intent?.getBooleanExtra("simulate_goal", false) == true || intent?.getBooleanExtra("simulate_event", false) == true) {
            playEventSequence(item, intent?.getStringExtra("event_type") ?: "goal",
                intent?.getStringExtra("event_detail") ?: "Demo Player • 67′")
        }
        if (!item.fake) poll(item)
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun popupBackground() = GradientDrawable().apply {
        setColor(navy)
        cornerRadius = dp(24).toFloat()
        setStroke(dp(1), 0xFF398BFA.toInt())
    }
    private fun label(value: String, size: Float, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = value; setTextColor(color); textSize = size
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun attach(item: Overlay) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(6), dp(7), dp(6))
            background = popupBackground()
            elevation = dp(9).toFloat()
        }
        item.view = root
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val prefs = getSharedPreferences("popup_preferences", MODE_PRIVATE)
        val fixedWidth = 164
        val p = WindowManager.LayoutParams(
            dp(fixedWidth), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x_${item.id}", (resources.displayMetrics.widthPixels - dp(fixedWidth) - dp(12)).coerceAtLeast(dp(4)))
            y = prefs.getInt("y_${item.id}", dp(110 + overlays.size * 88))
        }
        item.popupWidth = fixedWidth
        item.params = p
        root.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var sx = 0; var sy = 0; var dragging = false
            val slop = ViewConfiguration.get(this@FloatingScoreService).scaledTouchSlop
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { downX=e.rawX; downY=e.rawY; sx=p.x; sy=p.y; dragging=false; return true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx=(e.rawX-downX).toInt(); val dy=(e.rawY-downY).toInt()
                        if (kotlin.math.abs(dx)>slop || kotlin.math.abs(dy)>slop) dragging=true
                        if (dragging) { p.x=(sx+dx).coerceAtLeast(0); p.y=(sy+dy).coerceAtLeast(0); try { wm.updateViewLayout(root,p) } catch (_:Exception) {}; showCloseTarget() }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (dragging && p.y > resources.displayMetrics.heightPixels - dp(190)) {
                            hideCloseTarget()
                            remove(item.id)
                        } else if (!dragging) {
                            hideCloseTarget()
                            item.expanded = !item.expanded
                            root.animate().cancel()
                            root.animate().scaleX(0.92f).scaleY(0.92f).alpha(0.82f).setDuration(85L).withEndAction {
                                render(item)
                                root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150L).start()
                            }.start()
                        } else {
                            hideCloseTarget()
                            val targetX = if (p.x + root.width / 2 < resources.displayMetrics.widthPixels / 2) dp(5)
                                else (resources.displayMetrics.widthPixels - root.width - dp(5)).coerceAtLeast(dp(5))
                            val startX = p.x
                            ValueAnimator.ofInt(startX, targetX).apply {
                                duration = 210L
                                addUpdateListener { value ->
                                    p.x = value.animatedValue as Int
                                    try { wm.updateViewLayout(root, p) } catch (_: Exception) {}
                                }
                                start()
                            }
                            getSharedPreferences("popup_preferences", MODE_PRIVATE).edit()
                                .putInt("x_${item.id}", targetX).putInt("y_${item.id}", p.y).apply()
                        }
                        return true
                    }
                }
                return true
            }
        })
        try { wm.addView(root, p) } catch (_: Exception) { overlays.remove(item.id); return }
        render(item)
        root.alpha=0f; root.animate().alpha(1f).setDuration(220).start()
    }


    private fun showCloseTarget() {
        if (closeTarget != null) return
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val target = TextView(this).apply {
            text = "×   RELEASE TO CLOSE"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(170, 48, 58), 28)
            elevation = dp(12).toFloat()
        }
        val params = WindowManager.LayoutParams(
            dp(190), dp(52), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(28) }
        try { wm.addView(target, params); closeTarget = target } catch (_: Exception) { closeTarget = null }
    }

    private fun hideCloseTarget() {
        closeTarget?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        closeTarget = null
    }

    private fun shortName(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            words.isEmpty() -> "FC"
            words.size == 1 -> words[0].take(3).uppercase()
            else -> words.take(2).map { it.take(1) }.joinToString("").uppercase()
        }
    }

    private fun render(item: Overlay) {
        val root = item.view ?: return
        root.removeAllViews()
        val desiredWidth = if (item.expanded) 276 else 164
        item.params?.let { params ->
            val newWidthPx = dp(desiredWidth)
            if (params.width != newWidthPx) {
                val oldWidthPx = params.width
                val screenWidth = resources.displayMetrics.widthPixels
                val edgeMargin = dp(5)
                // Keep the same horizontal anchor when expanding/collapsing.
                // A popup docked to the right must grow to the left, not drift.
                val wasRightDocked = params.x + oldWidthPx >= screenWidth - edgeMargin - dp(2)
                params.width = newWidthPx
                params.x = if (wasRightDocked) {
                    (screenWidth - newWidthPx - edgeMargin).coerceAtLeast(0)
                } else {
                    params.x.coerceIn(0, (screenWidth - newWidthPx).coerceAtLeast(0))
                }
                try { wm.updateViewLayout(root, params) } catch (_: Exception) {}
            }
        }
        val live = item.state == "in"
        item.eventBanner?.let { event ->
            val banner = label(event.uppercase(), 15f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(5), dp(5), dp(5))
                background = rounded(
                    when (item.eventType) {
                        "halftime" -> blue
                        "fulltime" -> Color.rgb(35, 126, 235)
                        "goal" -> blue
                        "yellow" -> Color.rgb(246, 194, 54)
                        "red" -> Color.rgb(190, 48, 62)
                        else -> Color.rgb(49, 105, 170)
                    }, 8
                )
            }
            root.addView(banner)
        }
        if (!item.expanded) {
            val compact = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(1), dp(2), dp(1)) }
            compact.addView(crestView(item.homeLogo), LinearLayout.LayoutParams(dp(23), dp(23)))
            compact.addView(label(item.homeScore + " – " + item.awayScore, 14f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(dp(3), 0, dp(3), 0) }, LinearLayout.LayoutParams(0, dp(22), 1f))
            compact.addView(crestView(item.awayLogo), LinearLayout.LayoutParams(dp(20), dp(20)))
            item.clockView = label(clockLabel(item), 9f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = rounded(blue, 12); setPadding(dp(4), dp(2), dp(4), dp(2)) }
            compact.addView(item.clockView, LinearLayout.LayoutParams(-2, dp(18)).apply { leftMargin = dp(3) })
            root.addView(compact)
        } else {
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(label(if (live) "● LIVE" else statusLabel(item).uppercase(), 9f, if (live) Color.rgb(91, 205, 165) else mutedBlue, true), LinearLayout.LayoutParams(0, dp(18), 1f))
            item.clockView = label(clockLabel(item), 9f, Color.rgb(25, 112, 220), true).apply { gravity = Gravity.CENTER }
            top.addView(item.clockView, LinearLayout.LayoutParams(dp(42), dp(18)))
            root.addView(top)
        }
        if (item.expanded) {
            root.addView(label(item.league.replace('.', ' ').uppercase(), 8f, mutedBlue, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(3))
            })
            val matchRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(11), dp(4), dp(11))
            }
            matchRow.addView(teamBlock(item.home, item.homeLogo), LinearLayout.LayoutParams(0, dp(92), 1f))
            matchRow.addView(label(item.homeScore + " : " + item.awayScore, 27f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(5), 0, dp(5), 0)
            })
            matchRow.addView(teamBlock(item.away, item.awayLogo), LinearLayout.LayoutParams(0, dp(92), 1f))
            root.addView(matchRow)
            val separator = View(this).apply { setBackgroundColor(0xFF24486D.toInt()) }
            root.addView(separator, LinearLayout.LayoutParams(-1, dp(1)))
            root.addView(label(if (live) "● LIVE  •  " + clockLabel(item) else statusLabel(item).uppercase(), 9f, if (live) Color.rgb(91, 205, 165) else mutedBlue, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(3))
            })
            if (item.scorers.isNotEmpty()) {
                root.addView(label("GOAL SCORERS", 9f, mutedBlue, true).apply { setPadding(dp(2), dp(5), 0, dp(2)) })
                item.scorers.take(4).forEach { scorer -> root.addView(label("⚽  " + scorer, 10f, softWhite, true).apply { setPadding(dp(3), dp(2), 0, dp(2)) }) }
            }
            root.addView(label("TAP TO MINIMISE  •  DRAG TO MOVE", 8f, mutedBlue, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(1))
            })
        }
    }

    private fun crestView(url: String): ImageView = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(2), dp(2), dp(2), dp(2))
        background = rounded(Color.rgb(20, 58, 99), 6)
        loadCrest(url, this)
    }

    private fun scorerFromDescription(description: String): String? {
        val cleaned = description
            .replace(Regex("(?i)^\\s*(goal!?|scored!?|own goal!?)[\\s:,-]*"), "")
            .replace(Regex("(?i)\\s*(goal|\u26bd).*$"), "")
            .trim()
        if (cleaned.isBlank() || cleaned.length > 70 ||
            cleaned.contains("scorer", true) || cleaned.equals("unknown", true)) return null
        return cleaned.takeIf { it.any(Char::isLetter) }
    }

    private fun parseMinute(detail: String): Int {
        val match = Regex("(\\d{1,3})(?:\\+\\d+)?").find(detail) ?: return 0
        return match.groupValues[1].toIntOrNull() ?: 0
    }

    private fun statusLabel(item: Overlay): String =
        if (item.state == "break") "HALF-TIME" else item.detail.ifBlank { "—" }

    private fun clockLabel(item: Overlay): String {
        if (item.state == "break") return "HALF-TIME"
        if (item.state != "in") return statusLabel(item)
        // Preserve ESPN stoppage-time notation (for example 45+2 or 90+5)
        // instead of reducing it to the base minute.
        val added = Regex("(\\d{1,3})\\s*\\+\\s*(\\d{1,2})").find(item.detail)
        if (added != null) {
            val base = added.groupValues[1]
            val extra = added.groupValues[2]
            return "$base+$extra′"
        }
        val elapsed = ((SystemClock.elapsedRealtime() - item.clockStartedAt).coerceAtLeast(0L) / 60_000L).toInt()
        val totalMinute = item.clockBaseMinute + elapsed
        // Use ESPN's period to format added time even when its detail only says 45' or 90'.
        val period = item.clockPeriod.takeIf { it > 0 } ?: when {
            item.clockBaseMinute >= 90 -> 2
            item.clockBaseMinute in 45..59 -> 1
            else -> 0
        }
        val stoppageBase = when {
            period == 1 && totalMinute >= 45 -> 45
            period == 2 && totalMinute >= 90 -> 90
            else -> 0
        }
        return if (stoppageBase > 0 && totalMinute > stoppageBase) {
            "${stoppageBase}+${totalMinute - stoppageBase}′"
        } else "${totalMinute}′"
    }

    private val clockTicker = object : Runnable {
        override fun run() {
            overlays.values.forEach { item -> item.clockView?.text = clockLabel(item) }
            handler.postDelayed(this, 1000L)
        }
    }
    private fun teamBlock(name: String, logoUrl: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val crest = ImageView(this@FloatingScoreService).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = rounded(Color.rgb(20, 58, 99), 8)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            addView(crest, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(label(name, 11f, softWhite, true).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setPadding(dp(2), dp(5), dp(2), 0)
            }, LinearLayout.LayoutParams(-1, dp(35)))
            loadCrest(logoUrl, crest)
        }

    private fun loadCrest(url: String, target: ImageView) {
        if (url.isBlank()) return
        target.tag = url
        crestCache[url]?.let { target.setImageBitmap(it); return }
        thread(name = "lousic-crest") {
            var connection: HttpURLConnection? = null
            var bitmap: Bitmap? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 3000
                connection.readTimeout = 3000
                connection.useCaches = true
                connection.setRequestProperty("User-Agent", "Mozilla/5.0")
                connection.setRequestProperty("Accept", "image/*")
                bitmap = BitmapFactory.decodeStream(connection.inputStream)
                if (bitmap != null) crestCache.putIfAbsent(url, bitmap!!)
            } catch (_: Exception) {
            } finally {
                connection?.disconnect()
            }
            bitmap?.let { loaded ->
                handler.post {
                    if (target.isAttachedToWindow && target.tag == url) target.setImageBitmap(loaded)
                }
            }
        }
    }

    private fun remove(id: String) {
        val item = overlays.remove(id) ?: return
        item.pollVersion++
        item.view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        item.view = null
        if (overlays.isEmpty()) stopSelf()
    }

    private fun stateFrom(detail: String, fallback: String): String {
        val d=detail.lowercase()
        return when {
            d.contains("full") || d == "ft" -> "post"
            d.contains("half") || d == "ht" -> "break"
            d.contains("scheduled") || d.contains("not started") -> "pre"
            d.contains("live") || d.contains("1st") || d.contains("2nd") || Regex("\\d+['′]").containsMatchIn(d) -> "in"
            else -> fallback
        }
    }

    private inner class GoalFlightView(context: android.content.Context, private val tint: Int) : View(context) {
        private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = dp(3).toFloat() }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; alpha = 65 }
        private val ball = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val seam = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25, 40, 55); style = Paint.Style.STROKE; strokeWidth = dp(1).toFloat() }
        var progress = 0f
            set(value) { field = value; invalidate() }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val y = height * .5f - (kotlin.math.sin(progress * Math.PI).toFloat() * dp(3))
            val start = dp(12).toFloat()
            val end = width - dp(5).toFloat()
            val x = start + (end - start) * progress
            val goalX = width - dp(10).toFloat()
            val goalTop = y - dp(11).toFloat()
            val goalBottom = y + dp(11).toFloat()
            val netPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; alpha = 105; style = Paint.Style.STROKE; strokeWidth = dp(1).toFloat()
            }
            canvas.drawLine(goalX, goalTop, goalX, goalBottom, netPaint)
            canvas.drawLine(goalX - dp(8), goalTop, goalX, goalTop, netPaint)
            canvas.drawLine(goalX - dp(8), goalBottom, goalX, goalBottom, netPaint)
            for (n in 1..3) {
                val nx = goalX - dp(n * 2).toFloat()
                canvas.drawLine(nx, goalTop, nx, goalBottom, netPaint.apply { alpha = (75 + progress * 65).toInt() })
            }
            canvas.drawLine(goalX - dp(8), y, goalX, y + (progress * dp(3)), netPaint)
            trail.shader = LinearGradient(start, y, x.coerceAtLeast(start + 1f), y,
                intArrayOf(Color.TRANSPARENT, tint, Color.WHITE), null, Shader.TileMode.CLAMP)
            canvas.drawLine(start, y, x, y, glow.apply { strokeWidth = dp(9).toFloat() })
            canvas.drawLine(start, y, x, y, trail)
            trail.shader = null
            val radius = dp(6).toFloat()
            canvas.drawCircle(x, y, radius * 1.8f, glow)
            canvas.drawCircle(x, y, radius, ball)
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(progress * 720f)
            canvas.drawOval(-radius * .48f, -radius, radius * .48f, radius, seam)
            val seamPath = Path().apply {
                moveTo(-radius * .85f, -radius * .25f); quadTo(0f, 0f, radius * .85f, radius * .25f)
                moveTo(-radius * .85f, radius * .25f); quadTo(0f, 0f, radius * .85f, -radius * .25f)
            }
            canvas.drawPath(seamPath, seam)
            canvas.restore()
        }
    }

    private fun animateGoalFlight(item: Overlay, root: LinearLayout, token: Int, onEnd: () -> Unit) {
        val tint = if (item.eventTeam.equals("away", true)) Color.rgb(78, 190, 155) else blue
        val flight = GoalFlightView(this, tint)
        root.addView(flight, 0, LinearLayout.LayoutParams(-1, dp(30)))
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 920L
            addUpdateListener { flight.progress = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (item.eventToken != token || overlays[item.id] !== item) return
                    root.removeView(flight)
                    onEnd()
                }
            })
        }
        animator.start()
    }

    private fun playEventSequence(item: Overlay, rawType: String, detail: String) {
        if (item.eventRunning) return
        val type = rawType.lowercase()
        item.eventRunning = true
        item.eventType = type
        val token = ++item.eventToken
        val root = item.view ?: run { item.eventRunning = false; return }
        val wasExpanded = item.expanded
        item.expanded = true
        val originalHome = item.homeScore
        val originalAway = item.awayScore
        val duration = when {
            type == "goal" -> 5000L
            type == "yellow" -> 3000L
            type == "red" -> 4000L
            type.startsWith("penalty") -> 4200L
            type.startsWith("var") -> 4200L
            type == "kickoff" || type == "halftime" -> 2000L
            type == "secondhalf" -> 2600L
            type == "fulltime" -> 4000L
            else -> 3000L
        }
        val accent = when {
            type == "yellow" -> Color.rgb(246, 194, 54)
            type == "goal" -> blue
            type == "red" || type.startsWith("penalty") -> Color.rgb(210, 48, 65)
            type.startsWith("var") -> Color.rgb(55, 145, 255)
            else -> Color.rgb(70, 190, 150)
        }
        val stages = when (type) {
            "goal" -> listOf("⚽  GOAL!", "$originalHome  –  $originalAway", detail)
            "yellow" -> listOf("🟨  YELLOW CARD", detail)
            "red" -> listOf("🟥  RED CARD", detail)
            "penalty" -> listOf("PENALTY!", detail, "RESULT PENDING")
            "penalty_goal" -> listOf("PENALTY!", "GOAL!", detail)
            "penalty_saved" -> listOf("PENALTY!", "SAVED!", detail)
            "penalty_missed" -> listOf("PENALTY!", "MISSED!", detail)
            "var" -> listOf("▤  VAR CHECK", detail, "DECISION REVIEWED")
            "var_confirmed" -> listOf("▤  VAR CHECK", "CONFIRMED", detail)
            "var_overturned" -> listOf("▤  VAR CHECK", "OVERTURNED", detail)
            "kickoff" -> listOf("⚑  KICK-OFF", "MATCH UNDERWAY")
            "halftime" -> listOf("Ⅱ  HALF-TIME", "BREAK")
            "secondhalf" -> listOf("Ⅱ  SECOND HALF", "PLAY RESUMES", "MATCH UNDERWAY")
            "fulltime" -> listOf("FULL-TIME", "FINAL  $originalHome – $originalAway")
            else -> listOf(rawType.uppercase(), detail)
        }
        if (type == "goal") {
            val scorer = detail.substringBefore("•").trim()
            val minute = detail.substringAfter("•", "").trim()
            val validScorer = scorer.isNotBlank() &&
                !scorer.equals("goal scorer", true) &&
                !scorer.equals("score update", true) &&
                !scorer.equals("scorer unavailable", true) &&
                !scorer.contains("goal!")
            if (validScorer) {
                val entry = scorer + if (minute.isNotBlank()) " • " + minute else ""
                if (item.scorers.firstOrNull() != entry) item.scorers.add(0, entry)
                while (item.scorers.size > 4) item.scorers.removeAt(item.scorers.lastIndex)
            }
        }
        val step = (duration / stages.size).coerceAtLeast(650L)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(accent, 0xFF0A1D35.toInt(), 0xFF0A1D35.toInt())
        ).apply { cornerRadius = dp(11).toFloat() }
        fun showStage(index: Int) {
            if (overlays[item.id] !== item || item.eventToken != token) return
            if (index >= stages.size) {
                item.eventBanner = null
                item.eventRunning = false
                item.expanded = wasExpanded
                root.animate().cancel()
                root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260L).withEndAction {
                    root.background = popupBackground()
                    render(item)
                }.start()
                return
            }
            item.eventBanner = stages[index]
            render(item)
            root.animate().cancel()
            val bannerView = root.getChildAt(0)
            if (type.startsWith("var") && index == 0) {
                val scan = View(this).apply { setBackgroundColor(Color.rgb(75, 175, 255)); alpha = 0.9f }
                root.addView(scan, 1, LinearLayout.LayoutParams(dp(3), dp(32)))
                scan.translationX = -dp(12).toFloat()
                scan.animate().translationX((root.width + dp(12)).toFloat()).setDuration(step).start()
            }
            when {
                type == "yellow" -> {
                    bannerView?.rotationY = 88f
                    bannerView?.animate()?.rotationY(0f)?.setDuration(260L)?.start()
                }
                type == "red" -> {
                    bannerView?.translationY = -dp(22).toFloat()
                    bannerView?.alpha = 0f
                    bannerView?.animate()?.translationY(0f)?.alpha(1f)?.setDuration(320L)?.start()
                    root.animate().translationXBy(dp(3).toFloat()).setDuration(45L).withEndAction {
                        root.animate().translationX(0f).setDuration(90L).start()
                    }.start()
                }
                type.startsWith("var") -> {
                    bannerView?.alpha = 0.45f
                    bannerView?.animate()?.alpha(1f)?.setDuration(360L)?.start()
                }
                type.startsWith("penalty") -> {
                    bannerView?.scaleX = 0.92f
                    bannerView?.scaleY = 0.92f
                    bannerView?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(220L)?.start()
                }
            }
            val emphasis = if (type == "goal" || type == "red" || type.startsWith("penalty")) 1.055f else 1.025f
            root.scaleX = 0.96f
            root.scaleY = 0.96f
            root.animate().scaleX(emphasis).scaleY(emphasis).alpha(1f)
                .setDuration(if (type == "goal") 240L else 180L)
                .withEndAction {
                    root.animate().scaleX(1f).scaleY(1f)
                        .setDuration((step - 220L).coerceAtLeast(180L)).start()
                }.start()
            handler.postDelayed({ showStage(index + 1) }, step)
        }
        root.animate().cancel()
        root.animate().scaleX(1.075f).scaleY(1.075f).setDuration(220L).withEndAction {
            if (type == "goal") {
                animateGoalFlight(item, root, token) { showStage(0) }
            } else {
                showStage(0)
            }
        }.start()
    }

    private fun poll(item: Overlay) {
        val version = ++item.pollVersion
        thread(name = "score-${item.id}") {
            while (overlays[item.id] === item && item.pollVersion == version) {
                var newHome: String? = null
                var newAway: String? = null
                var newDetail: String? = null
                var newState: String? = null
                var newPeriod: Int? = null
                var detectedEvent: Pair<String, String>? = null
                var detectedTeam: String? = null
                var detectedStatusEvent: String? = null
                var conn: HttpURLConnection? = null
                try {
                    val espnEventId = item.id.removePrefix("espn:")
                    val target = "/apis/site/v2/sports/soccer/${item.league}/summary?event=$espnEventId"
                    val execution = JSONObject()
                        .put("body", JSONObject().put("target", target).toString())
                        .put("async", false)
                        .put("path", "/")
                        .put("method", "POST")
                        .put("headers", JSONObject().put("content-type", "application/json"))
                    conn = URL("https://cloud.appwrite.io/v1/functions/lousic-football-api/executions").openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 7000
                    conn.readTimeout = 16000
                    conn.doOutput = true
                    conn.setRequestProperty("Accept", "application/json")
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("X-Appwrite-Project", "6b290898000fb1a817c8")
                    conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(execution.toString()) }
                    val httpStatus = conn.responseCode
                    val responseStream = if (httpStatus in 200..299) conn.inputStream else conn.errorStream
                    val envelopeText = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (httpStatus !in 200..299) throw IllegalStateException("Football backend HTTP $httpStatus")
                    val envelope = JSONObject(envelopeText)
                    val providerStatus = envelope.optInt("responseStatusCode", 200)
                    val providerBody = envelope.optString("responseBody")
                    if (providerStatus !in 200..299 || providerBody.isBlank()) {
                        throw IllegalStateException("Football provider HTTP $providerStatus")
                    }
                    val json = JSONObject(providerBody)
                    val comp = json.optJSONObject("header")?.optJSONArray("competitions")?.optJSONObject(0)
                    val teams = comp?.optJSONArray("competitors")
                    if (teams != null) {
                        for (i in 0 until teams.length()) {
                            val team = teams.optJSONObject(i) ?: continue
                            if (team.optString("homeAway") == "home") newHome = team.optString("score", item.homeScore)
                            else if (team.optString("homeAway") == "away") newAway = team.optString("score", item.awayScore)
                        }
                    }
                    val statusObject = comp?.optJSONObject("status")
                    val statusType = statusObject?.optJSONObject("type")
                    newDetail = statusType?.optString("shortDetail")?.takeIf { it.isNotBlank() }
                        ?: statusType?.optString("detail")?.takeIf { it.isNotBlank() }
                    newState = statusType?.optString("state")?.takeIf { it.isNotBlank() }
                    newPeriod = statusType?.optInt("period", 0)?.takeIf { it > 0 }
                        ?: statusObject?.optInt("period", 0)?.takeIf { it > 0 }
                    if (statusType?.optBoolean("completed", false) == true ||
                        statusType?.optString("name").orEmpty().lowercase() in setOf("status_final", "final", "full_time")) {
                        newState = "post"
                        if (newDetail.isNullOrBlank()) newDetail = "FT"
                    }

                    // Read ESPN play records and extract a real player name where available.
                    // First response is only a baseline, preventing old events replaying on open.
                    fun playerName(value: JSONObject?): String? {
                        if (value == null) return null
                        for (key in listOf("displayName", "fullName", "name", "shortName")) {
                            val candidate = value.optString(key).trim()
                            if (candidate.isNotBlank() && candidate != "null" &&
                                !candidate.equals("Goal scorer", true) && !candidate.equals("Unknown", true)) return candidate
                        }
                        return null
                    }
                    fun extractScorer(play: JSONObject): String? {
                        for (key in listOf("scoringPlayer", "scorer", "athlete", "player")) {
                            val value = play.opt(key)
                            if (value is JSONObject) playerName(value)?.let { return it }
                            if (value is String && value.isNotBlank() && value.length < 70) return value.trim()
                        }
                        for (arrayKey in listOf("participants", "athletes", "players", "scoringPlayers")) {
                            val people = play.optJSONArray(arrayKey) ?: continue
                            for (index in 0 until people.length()) {
                                val person = people.optJSONObject(index) ?: continue
                                val nested = person.optJSONObject("athlete") ?: person.optJSONObject("player")
                                (playerName(nested) ?: playerName(person))?.let { return it }
                            }
                        }
                        return null
                    }
                    val plays = json.optJSONArray("plays")
                    if (plays != null) {
                        val fresh = mutableListOf<DetectedPlay>()
                        for (i in 0 until plays.length()) {
                            val play = plays.optJSONObject(i) ?: continue
                            val typeObject = play.optJSONObject("type")
                            // ESPN varies the wording between play text and the structured type fields.
                            // Keep all available labels so card events are not missed when one field is blank.
                            val description = listOf(
                                play.optString("text"),
                                play.optString("shortText"),
                                typeObject?.optString("text").orEmpty(),
                                typeObject?.optString("name").orEmpty(),
                                typeObject?.optString("abbreviation").orEmpty(),
                                typeObject?.optString("id").orEmpty()
                            ).map { it.trim() }.filter { it.isNotBlank() && it != "null" }
                                .distinct().joinToString(" • ")
                            val clock = play.optJSONObject("clock")?.optString("displayValue").orEmpty()
                            val id = play.optString("id").ifBlank { (clock + "_" + description).hashCode().toString() }
                            if (id !in item.seenEventIds) {
                                fresh.add(DetectedPlay(
                                    id, description,
                                    play.optJSONObject("team")?.optString("displayName"),
                                    play.optBoolean("scoringPlay", false),
                                    extractScorer(play),
                                    clock
                                ))
                            }
                        }
                        if (!item.eventBaselineLoaded) {
                            item.seenEventIds.addAll(fresh.map { it.id })
                            item.eventBaselineLoaded = true
                        } else if (fresh.isNotEmpty()) {
                            fun cardKind(text: String): String? {
                                val normalized = text.lowercase().replace(Regex("[_\\-]+"), " ")
                                return when {
                                    Regex("\\b(red card|redcard|sent off|second yellow|dismissed|expelled|rc)\\b").containsMatchIn(normalized) -> "red"
                                    Regex("\\b(yellow card|yellowcard|booked|booking|caution|cautioned|yc)\\b").containsMatchIn(normalized) -> "yellow"
                                    else -> null
                                }
                            }
                            // A later routine play must not hide a card event in the same ESPN update.
                            val latest = fresh.lastOrNull { cardKind(it.text) != null } ?: fresh.last()
                            val lower = latest.text.lowercase()
                            val scoring = latest.scoring
                            val kind = cardKind(latest.text) ?: when {
                                lower.contains("var") || lower.contains("video assistant referee") -> "var"
                                lower.contains("penalty") && lower.contains("saved") -> "penalty_saved"
                                lower.contains("penalty") && (lower.contains("missed") || lower.contains("wide")) -> "penalty_missed"
                                lower.contains("penalty") && (lower.contains("scored") || lower.contains("converted")) -> "penalty_goal"
                                lower.contains("penalty") -> "penalty"
                                scoring -> "goal"
                                else -> null
                            }
                            if (kind != null) {
                                val eventDetail = if (kind == "goal") {
                                    val scorer = latest.scorer ?: scorerFromDescription(latest.text)
                                    val minute = latest.minute.ifBlank { parseMinute(item.detail).takeIf { it > 0 }?.let { "$it′" }.orEmpty() }
                                    when {
                                        !scorer.isNullOrBlank() && minute.isNotBlank() -> "$scorer • $minute"
                                        !scorer.isNullOrBlank() -> scorer
                                        else -> "SCORER UNAVAILABLE"
                                    }
                                } else latest.text
                                detectedEvent = kind to eventDetail
                                detectedTeam = latest.team
                            }
                            item.seenEventIds.addAll(fresh.map { it.id })
                            while (item.seenEventIds.size > 120) item.seenEventIds.remove(item.seenEventIds.first())
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    conn?.disconnect()
                }

                if (newDetail != null || newState != null || newPeriod != null || newHome != null || newAway != null || detectedEvent != null) {
                    handler.post {
                        if (overlays[item.id] === item && item.pollVersion == version) {
                            val oldScore = item.homeScore + "-" + item.awayScore
                            val previousDetail = item.detail.lowercase()
                            val previousState = item.state
                            val incomingDetail = newDetail?.lowercase().orEmpty()
                            if (!item.statusBaselineLoaded) {
                                item.statusBaselineLoaded = true
                            } else if (incomingDetail.isNotBlank() || newState != null) {
                                val wasHalf = previousState == "break" || previousDetail.contains("half-time") || previousDetail.contains("halftime") || previousDetail == "ht"
                                val isHalf = incomingDetail.contains("half-time") || incomingDetail.contains("halftime") || incomingDetail == "ht" ||
                                    newState?.lowercase() in setOf("halftime", "half_time", "break")
                                val wasFull = previousDetail.contains("full-time") || previousDetail.contains("fulltime") || previousDetail == "ft" || previousState == "post"
                                val isFull = incomingDetail.contains("full-time") || incomingDetail.contains("fulltime") || incomingDetail == "ft" ||
                                    newState?.lowercase() in setOf("post", "final", "completed")
                                val incomingMinute = parseMinute(newDetail.orEmpty())
                                val isSecondHalf = wasHalf && !isHalf &&
                                    (newState?.lowercase() in setOf("in", "live") ||
                                     incomingDetail.contains("2nd") || incomingDetail.contains("second half") || incomingMinute > 45)
                                if (isHalf && !wasHalf) detectedStatusEvent = "halftime"
                                else if (isSecondHalf) detectedStatusEvent = "secondhalf"
                                else if (isFull && !wasFull) detectedStatusEvent = "fulltime"
                            }
                            item.homeScore = newHome ?: item.homeScore
                            item.awayScore = newAway ?: item.awayScore
                            item.detail = newDetail ?: item.detail
                            item.clockPeriod = newPeriod ?: item.clockPeriod
                            item.state = when {
                                detectedStatusEvent == "halftime" -> "break"
                                detectedStatusEvent == "secondhalf" -> "in"
                                newDetail?.lowercase()?.let {
                                    it.contains("half-time") || it.contains("halftime") || it == "ht"
                                } == true || newState?.lowercase() in setOf("halftime", "half_time", "break") -> "break"
                                else -> newState ?: stateFrom(item.detail, item.state)
                            }
                            val minute = parseMinute(item.detail)
                            if (minute > item.clockBaseMinute) {
                                item.clockBaseMinute = minute
                                item.clockStartedAt = SystemClock.elapsedRealtime()
                            }
                            render(item)
                            val oldHome = oldScore.substringBefore("-").toIntOrNull() ?: 0
                            val oldAway = oldScore.substringAfter("-", "").toIntOrNull() ?: 0
                            val homeNow = item.homeScore.toIntOrNull() ?: oldHome
                            val awayNow = item.awayScore.toIntOrNull() ?: oldAway
                            val scoreIncreased = homeNow + awayNow > oldHome + oldAway
                            if (scoreIncreased) {
                                item.eventTeam = if (homeNow > oldHome) "home" else "away"
                                playEventSequence(item, "goal", detectedEvent?.second ?: "SCORER UNAVAILABLE")
                            } else if (detectedEvent != null) {
                                val team = detectedTeam.orEmpty()
                                item.eventTeam = if (team.equals(item.away, true)) "away" else "home"
                                playEventSequence(item, detectedEvent!!.first, detectedEvent!!.second)
                            } else if (detectedStatusEvent != null) {
                                val message = when (detectedStatusEvent) {
                                    "halftime" -> "MATCH BREAK"
                                    "secondhalf" -> "PLAY RESUMES"
                                    else -> "MATCH COMPLETE"
                                }
                                playEventSequence(item, detectedStatusEvent!!, message)
                            } else if (oldScore != item.homeScore + "-" + item.awayScore) {
                                playEventSequence(item, "var_overturned", "SCORE CORRECTED • " + item.detail)
                            }
                        }
                    }
                }
                try { Thread.sleep(15000) } catch (_: InterruptedException) { break }
            }
        }
    }
    override fun onDestroy() {
        handler.removeCallbacks(clockTicker)
        hideCloseTarget()
        overlays.values.toList().forEach { item ->
            item.pollVersion++
            item.view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        }
        overlays.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
