package com.livescoreisland.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var matchList: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var refreshButton: TextView
    private val leagues = listOf("eng.1", "eng.2", "esp.1", "ita.1", "ger.1", "fra.1", "uefa.champions", "uefa.europa", "uefa.europa.conf", "bra.1", "bra.2", "arg.1", "mex.1", "usa.1", "ned.1", "por.1", "sco.1", "tur.1", "sa.1", "jpn.1", "aus.1", "idn.1")
    private val leagueNames = mapOf("eng.1" to "PREMIER LEAGUE", "eng.2" to "CHAMPIONSHIP", "esp.1" to "LA LIGA", "ita.1" to "SERIE A", "ger.1" to "BUNDESLIGA", "fra.1" to "LIGUE 1", "uefa.champions" to "UEFA CHAMPIONS LEAGUE", "uefa.europa" to "UEFA EUROPA LEAGUE", "uefa.europa.conf" to "UEFA CONFERENCE LEAGUE", "bra.1" to "BRAZIL SERIE A", "bra.2" to "BRAZIL SERIE B", "arg.1" to "ARGENTINA PRIMERA", "mex.1" to "MEXICAN LIGA MX", "usa.1" to "MLS", "ned.1" to "DUTCH EREDIVISIE", "por.1" to "PORTUGAL PRIMEIRA LIGA", "sco.1" to "SCOTTISH PREMIERSHIP", "tur.1" to "TURKISH SUPER LIG", "sa.1" to "SAUDI PRO LEAGUE", "jpn.1" to "JAPAN J1 LEAGUE", "aus.1" to "AUSTRALIA A-LEAGUE", "idn.1" to "INDONESIA LIGA 1")
    private val allMatches = mutableListOf<Match>()
    private var selected: Match? = null
    private var activeFilter = "ALL"

    private val bg = Color.rgb(5, 15, 29)
    private val panel = Color.rgb(12, 29, 50)
    private val blue = Color.rgb(35, 125, 245)
    private val muted = Color.rgb(151, 169, 190)
    private val white = Color.WHITE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildHome()
        loadMatches()
    }

    private fun buildHome() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(20)) }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        brand.addView(label("LOUSIC", 13f, blue, true))
        brand.addView(label("LIVESCORE", 25f, white, true))
        header.addView(brand)
        val livePill = TextView(this).apply { text = "●  LIVE SCORES"; setTextColor(Color.rgb(140, 205, 255)); textSize = 10f; typeface = Typeface.DEFAULT_BOLD; setPadding(dp(11), dp(8), dp(11), dp(8)); background = rounded(Color.rgb(14, 48, 82), 40) }
        header.addView(livePill)
        content.addView(header)
        content.addView(space(20))

        val intro = label("The world of football. Live.", 19f, white, true)
        content.addView(intro)
        content.addView(label("Scores, fixtures and match updates in one place.", 12f, muted, false))
        content.addView(space(18))

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(Color.rgb(14, 54, 101), 18)
        }
        val heroTop = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heroTop.addView(label("MATCH CENTRE", 11f, Color.rgb(180, 215, 255), true), LinearLayout.LayoutParams(0, -2, 1f))
        heroTop.addView(label("●  LIVE & UPCOMING", 9f, Color.rgb(195, 225, 255), true))
        hero.addView(heroTop)
        hero.addView(space(12))
        hero.addView(label("Follow every moment.", 21f, white, true))
        hero.addView(space(4))
        hero.addView(label("Choose a match below to launch your floating scoreboard.", 12f, Color.rgb(210, 226, 245), false))
        hero.addView(space(14))
        val jump = actionButton("EXPLORE MATCHES", true) { scroll.smoothScrollTo(0, matchList.top) }
        hero.addView(jump, LinearLayout.LayoutParams(-1, dp(42)))
        content.addView(hero)
        content.addView(space(22))

        val section = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val sectionTitle = label("Today's matches", 19f, white, true)
        section.addView(sectionTitle, LinearLayout.LayoutParams(0, -2, 1f))
        refreshButton = label("↻  REFRESH", 11f, Color.rgb(115, 180, 255), true)
        refreshButton.setPadding(dp(8), dp(8), dp(4), dp(8))
        refreshButton.setOnClickListener { loadMatches() }
        section.addView(refreshButton)
        content.addView(section)
        statusText = label("Loading scores…", 11f, muted, false)
        content.addView(statusText)
        content.addView(space(12))

        val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        listOf("ALL", "LIVE", "UPCOMING", "FINISHED").forEach { f ->
            val chip = TextView(this).apply {
                text = f; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = rounded(if (activeFilter == f) blue else panel, 30)
                setTextColor(white); tag = f
                setOnClickListener { activeFilter = f; renderMatches() }
            }
            val lp = LinearLayout.LayoutParams(-2, -2); lp.rightMargin = dp(7); filters.addView(chip, lp)
        }
        content.addView(filters)
        content.addView(space(12))
        matchList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(matchList)

        val note = label("Match data provided by ESPN. Coverage and update times may vary.", 10f, muted, false)
        note.setPadding(0, dp(18), 0, dp(8))
        content.addView(note)
        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(9), dp(8), dp(9))
            setBackgroundColor(Color.rgb(9, 23, 40))
        }
        listOf("⌂\nHOME", "◷\nMATCHES", "◎\nSCORES", "⚙\nSETTINGS").forEachIndexed { index, title ->
            val item = TextView(this).apply {
                text = title; gravity = Gravity.CENTER; textSize = 10f; setLineSpacing(dp(3).toFloat(), 1f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (index == 0) Color.rgb(100, 175, 255) else muted)
                setOnClickListener {
                    if (index == 1 || index == 2) scroll.smoothScrollTo(0, matchList.top)
                    if (index == 3) showSettings()
                }
            }
            bottom.addView(item, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        page.addView(bottom)
        setContentView(page)
    }

    private fun showSettings() {
        val options = arrayOf("Refresh match data", "Stop floating scoreboard", "About Lousic Livescore")
        android.app.AlertDialog.Builder(this).setTitle("Settings").setItems(options) { _, which ->
            when (which) {
                0 -> loadMatches()
                1 -> stopService(Intent(this, FloatingScoreService::class.java))
                2 -> android.app.AlertDialog.Builder(this).setTitle("Lousic Livescore").setMessage("A football live-score companion by Lousic Entertainment.").setPositiveButton("OK", null).show()
            }
        }.show()
    }

    private fun loadMatches() {
        statusText.text = "Updating fixtures and scores…"
        refreshButton.isEnabled = false
        thread {
            val fresh = mutableListOf<Match>()
            leagues.forEach { league ->
                try {
                    val conn = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/$league/scoreboard").openConnection() as HttpURLConnection
                    conn.connectTimeout = 9000; conn.readTimeout = 9000
                    val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val events = root.optJSONArray("events")
                    if (events != null) for (i in 0 until events.length()) {
                        val event = events.getJSONObject(i)
                        val comp = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                        val teams = comp.optJSONArray("competitors") ?: continue
                        var home = "Home"; var away = "Away"; var homeLogo = ""; var awayLogo = ""; var hs = "0"; var ascore = "0"
                        for (j in 0 until teams.length()) {
                            val team = teams.getJSONObject(j)
                            val teamInfo = team.optJSONObject("team")
                            val name = teamInfo?.optString("displayName") ?: "Team"
                            val logo = teamInfo?.optString("logo")?.takeIf { it.isNotBlank() && it != "null" }
                                ?: teamInfo?.optJSONArray("logos")?.optJSONObject(0)?.optString("href", "").orEmpty()
                            if (team.optString("homeAway") == "home") { home = name; homeLogo = logo; hs = team.optString("score", "0") }
                            else { away = name; awayLogo = logo; ascore = team.optString("score", "0") }
                        }
                        val type = comp.optJSONObject("status")?.optJSONObject("type")
                        val state = type?.optString("state", "pre") ?: "pre"
                        val detail = type?.optString("shortDetail", "Scheduled") ?: "Scheduled"
                        fresh.add(Match(event.optString("id"), league, home, away, homeLogo, awayLogo, hs, ascore, detail, state))
                    }
                    conn.disconnect()
                } catch (_: Exception) { }
            }
            runOnUiThread {
                allMatches.clear(); allMatches.addAll(fresh)
                refreshButton.isEnabled = true
                statusText.text = if (fresh.isEmpty()) "No matches available right now. Pull refresh to try again." else "${fresh.size} matches found across ${leagues.size} competitions"
                renderMatches()
            }
        }
    }

    private fun renderMatches() {
        matchList.removeAllViews()
        val filtered = allMatches.filter {
            when (activeFilter) {
                "LIVE" -> it.state == "in"
                "UPCOMING" -> it.state == "pre"
                "FINISHED" -> it.state == "post"
                else -> true
            }
        }
        if (filtered.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (allMatches.isEmpty()) "Fixtures will appear here when available." else "No matches in this category right now."
                setTextColor(muted); textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(18), dp(28), dp(18), dp(28)); background = rounded(panel, 16)
            }
            matchList.addView(empty)
            return
        }
        var lastLeague = ""
        filtered.take(60).forEach { match ->
            if (lastLeague != match.league) {
                val heading = label(leagueNames[match.league] ?: match.league.uppercase(), 10f, Color.rgb(110, 177, 255), true)
                heading.setPadding(dp(3), dp(15), 0, dp(8)); matchList.addView(heading)
                lastLeague = match.league
            }
            matchList.addView(matchCard(match))
            val gap = View(this); matchList.addView(gap, LinearLayout.LayoutParams(1, dp(9)))
        }
    }

    private fun matchCard(m: Match): View {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = rounded(panel, 15) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val live = m.state == "in"
        top.addView(label(if (live) "● LIVE" else m.detail.uppercase(), 9f, if (live) Color.rgb(65, 220, 150) else muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(label("⚽  MATCH", 9f, muted, true))
        card.addView(top)
        card.addView(space(10))
        val teams = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val homeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        homeRow.addView(teamLogo(m.homeLogo), LinearLayout.LayoutParams(dp(27), dp(27)))
        val homeName = label(m.home, 13f, white, true); homeName.setPadding(dp(9), 0, 0, 0)
        homeRow.addView(homeName)
        names.addView(homeRow)
        names.addView(space(7))
        val awayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        awayRow.addView(teamLogo(m.awayLogo), LinearLayout.LayoutParams(dp(27), dp(27)))
        val awayName = label(m.away, 13f, white, true); awayName.setPadding(dp(9), 0, 0, 0)
        awayRow.addView(awayName)
        names.addView(awayRow)
        teams.addView(names)
        val scores = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        scores.addView(label(m.homeScore, 15f, white, true))
        scores.addView(space(7))
        scores.addView(label(m.awayScore, 15f, white, true))
        teams.addView(scores)
        card.addView(teams)
        card.addView(space(12))
        val launch = actionButton(if (selected?.id == m.id) "SELECTED • FLOATING SCOREBOARD" else "OPEN FLOATING SCOREBOARD", false) {
            selected = m
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                Toast.makeText(this, "Allow display over other apps, then select the match again.", Toast.LENGTH_LONG).show()
            } else {
                startForegroundService(Intent(this, FloatingScoreService::class.java).apply {
                    putExtra("event", m.id); putExtra("league", m.league); putExtra("home", m.home); putExtra("away", m.away)
                    putExtra("homeLogo", m.homeLogo); putExtra("awayLogo", m.awayLogo)
                    putExtra("score", "${m.homeScore} - ${m.awayScore}"); putExtra("status", m.detail)
                })
                Toast.makeText(this, "Floating scoreboard started", Toast.LENGTH_SHORT).show()
            }
        }
        card.addView(launch, LinearLayout.LayoutParams(-1, dp(38)))
        return card
    }

    private fun teamLogo(url: String): ImageView {
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(Color.rgb(22, 42, 65), 8)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            setImageResource(android.R.drawable.ic_menu_gallery)
        }
        if (url.isNotBlank()) thread {
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 6000; connection.readTimeout = 6000
                val bitmap = android.graphics.BitmapFactory.decodeStream(connection.inputStream)
                connection.disconnect()
                if (bitmap != null) runOnUiThread { image.setImageBitmap(bitmap) }
            } catch (_: Exception) { }
        }
        return image
    }

    private fun actionButton(textValue: String, primary: Boolean, click: () -> Unit): TextView =
        TextView(this).apply {
            text = textValue; gravity = Gravity.CENTER; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(white); background = rounded(if (primary) blue else Color.rgb(25, 65, 110), 10)
            setOnClickListener { click() }
        }

    private fun label(value: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply { text = value; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD }

    private fun space(height: Int): View = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    data class Match(val id: String, val league: String, val home: String, val away: String, val homeLogo: String, val awayLogo: String, val homeScore: String, val awayScore: String, val detail: String, val state: String)
}
