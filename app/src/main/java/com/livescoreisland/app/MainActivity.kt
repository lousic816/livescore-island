package com.livescoreisland.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
    private var searchQuery = ""
    // Worldwide competitions exposed by the ESPN public scoreboard API.
    private val leagues = listOf(
        "eng.1","eng.2","eng.3","eng.4","esp.1","esp.2","esp.3","ita.1","ita.2","ita.3",
        "ger.1","ger.2","fra.1","fra.2","uefa.champions","uefa.europa","uefa.europa.conf","uefa.nations",
        "bra.1","bra.2","arg.1","mex.1","mex.2","usa.1","usa.2","usa.nwsl","ned.1","por.1","sco.1","tur.1","sa.1",
        "jpn.1","jpn.2","aus.1","aus.2","idn.1","kor.1","chn.1","ind.1","tha.1","rsa.1","egy.1","mar.1",
        "uru.1","chi.1","col.1","ecu.1","per.1","par.1","bol.1","conmebol.libertadores","conmebol.sudamericana"
    )
    private val leagueNames = mapOf(
        "all" to "WORLDWIDE FOOTBALL",
        "eng.1" to "ENGLISH PREMIER LEAGUE","eng.2" to "ENGLISH CHAMPIONSHIP","eng.3" to "ENGLISH LEAGUE ONE","eng.4" to "ENGLISH LEAGUE TWO",
        "esp.1" to "LA LIGA","esp.2" to "SPANISH SEGUNDA","esp.3" to "SPANISH TERCERA",
        "ita.1" to "ITALIAN SERIE A","ita.2" to "ITALIAN SERIE B","ita.3" to "ITALIAN SERIE C",
        "ger.1" to "GERMAN BUNDESLIGA","ger.2" to "GERMAN 2. BUNDESLIGA","fra.1" to "FRENCH LIGUE 1","fra.2" to "FRENCH LIGUE 2",
        "uefa.champions" to "UEFA CHAMPIONS LEAGUE","uefa.europa" to "UEFA EUROPA LEAGUE","uefa.europa.conf" to "UEFA CONFERENCE LEAGUE","uefa.nations" to "UEFA NATIONS LEAGUE",
        "bra.1" to "BRAZIL SERIE A","bra.2" to "BRAZIL SERIE B","arg.1" to "ARGENTINA PRIMERA","mex.1" to "MEXICAN LIGA MX","mex.2" to "MEXICAN LIGA DE EXPANSION",
        "usa.1" to "MLS","usa.2" to "USL CHAMPIONSHIP","usa.nwsl" to "NWSL","ned.1" to "DUTCH EREDIVISIE","por.1" to "PORTUGAL PRIMEIRA LIGA",
        "sco.1" to "SCOTTISH PREMIERSHIP","tur.1" to "TURKISH SUPER LIG","sa.1" to "SAUDI PRO LEAGUE",
        "jpn.1" to "JAPAN J1 LEAGUE","jpn.2" to "JAPAN J2 LEAGUE","aus.1" to "AUSTRALIA A-LEAGUE","aus.2" to "AUSTRALIA A-LEAGUE 2",
        "idn.1" to "INDONESIA LIGA 1","kor.1" to "KOREA K LEAGUE 1","chn.1" to "CHINA SUPER LEAGUE","ind.1" to "INDIAN SUPER LEAGUE",
        "tha.1" to "THAI LEAGUE 1","rsa.1" to "SOUTH AFRICAN PREMIERSHIP","egy.1" to "EGYPTIAN PREMIER LEAGUE","mar.1" to "MOROCCAN BOTOLA",
        "uru.1" to "URUGUAY PRIMERA","chi.1" to "CHILEAN PRIMERA","col.1" to "COLOMBIAN PRIMERA","ecu.1" to "ECUADOR SERIE A",
        "per.1" to "PERU LIGA 1","par.1" to "PARAGUAY PRIMERA","bol.1" to "BOLIVIA DIVISION PROFESIONAL",
        "conmebol.libertadores" to "CONMEBOL LIBERTADORES","conmebol.sudamericana" to "CONMEBOL SUDAMERICANA"
    )
    private val allMatches = mutableListOf<Match>()
    private var selected: Match? = null
    private var activeFilter = "ALL"
    private val favouriteMatches = mutableSetOf<String>()
    private val followedTeams = mutableSetOf<String>()
    private val crestCache = mutableMapOf<String, Bitmap>()
    @Volatile private var refreshInProgress = false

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
        favouriteMatches.addAll(getSharedPreferences("lousic_scores", MODE_PRIVATE).getStringSet("favourite_matches", emptySet()) ?: emptySet())
        followedTeams.addAll(getSharedPreferences("lousic_scores", MODE_PRIVATE).getStringSet("followed_teams", emptySet()) ?: emptySet())
        buildHome()
        loadMatches()
    }

    private fun buildHome() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(10))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleBlock.addView(label("FOOTBALL", 10f, Color.rgb(105, 174, 255), true))
        titleBlock.addView(label("Scores", 27f, white, true))
        header.addView(titleBlock)
        refreshButton = label("↻", 25f, white, true).apply {
            gravity = Gravity.CENTER
            background = rounded(panel, 14)
            setPadding(dp(13), dp(5), dp(13), dp(5))
            setOnClickListener { loadMatches() }
        }
        header.addView(refreshButton)
        content.addView(header)
        content.addView(space(6))

        val filters = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("ALL", "LIVE", "UPCOMING", "FINISHED", "FAVOURITES").forEach { f ->
            val chip = TextView(this).apply {
                text = if (f == "LIVE") "●  LIVE" else f
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(15), dp(9), dp(15), dp(9))
                setTextColor(if (activeFilter == f) white else muted)
                background = rounded(if (activeFilter == f) blue else panel, 22)
                setOnClickListener {
                    activeFilter = f
                    for (i in 0 until filterRow.childCount) {
                        val child = filterRow.getChildAt(i) as TextView
                        val key = child.text.toString()
                        child.background = rounded(if (key == f) blue else panel, 22)
                        child.setTextColor(if (key == f) white else muted)
                    }
                    renderMatches()
                }
            }
            val lp = LinearLayout.LayoutParams(-2, -2)
            lp.rightMargin = dp(7)
            filterRow.addView(chip, lp)
        }
        filters.addView(filterRow)
        content.addView(filters)
        content.addView(space(10))

        val chooseCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(Color.rgb(13, 48, 88), 16)
        }
        chooseCard.addView(label("YOUR FOOTBALL, YOUR WAY", 10f, Color.rgb(150, 200, 255), true))
        chooseCard.addView(space(4))
        chooseCard.addView(label("Choose a match to follow", 18f, white, true))
        chooseCard.addView(label("Pick a fixture for your floating scoreboard. Follow a team to pin its upcoming matches here.", 11f, Color.rgb(210, 225, 245), false))
        chooseCard.addView(space(9))
        chooseCard.addView(actionButton("CHOOSE A MATCH  →", true) { showMatchPicker() }, LinearLayout.LayoutParams(-1, dp(40)))
        content.addView(chooseCard)
        content.addView(space(12))

        val section = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        section.addView(label("Matches", 19f, white, true), LinearLayout.LayoutParams(0, -2, 1f))
        statusText = label("Connecting to live scores…", 10f, muted, false)
        section.addView(statusText)
        content.addView(section)
        content.addView(space(8))

        val searchBox = EditText(this).apply {
            hint = "Search teams, leagues or live matches"
            setSingleLine(true)
            textSize = 13f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = rounded(panel, 12)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    renderMatches()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        content.addView(searchBox, LinearLayout.LayoutParams(-1, dp(46)))
        content.addView(space(7))

        matchList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(matchList)
        val loading = TextView(this).apply {
            text = "Loading today's football…"
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(34), 0, dp(34))
        }
        matchList.addView(loading)
        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(7), dp(6), dp(7))
            setBackgroundColor(Color.rgb(8, 19, 33))
        }
        listOf("●\nSCORES", "◉\nLIVE", "▤\nLEAGUES", "⚙\nSETTINGS").forEachIndexed { index, title ->
            val item = TextView(this).apply {
                text = title
                gravity = Gravity.CENTER
                textSize = 10f
                setLineSpacing(dp(3).toFloat(), 1f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (index == 0) Color.rgb(100, 175, 255) else muted)
                setOnClickListener {
                    when (index) {
                        0 -> { activeFilter = "ALL"; renderMatches() }
                        1 -> { activeFilter = "LIVE"; renderMatches() }
                        2 -> showCompetitions()
                        3 -> showSettings()
                    }
                }
            }
            bottom.addView(item, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        page.addView(bottom)
        setContentView(page)
    }


    private fun showCompetitions() {
        val rows = leagues.map { code ->
            val count = allMatches.count { it.league == code }
            (leagueNames[code] ?: code.uppercase()) + "  •  " + count + " fixtures"
        }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("COMPETITIONS")
            .setItems(rows) { _, which -> showStandings(leagues[which]) }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showStandings(league: String) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(leagueNames[league] ?: league.uppercase())
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("CLOSE", null)
            .create()
        body.addView(label("Loading league table…", 13f, muted, false))
        dialog.show()
        thread(name = "league-table") {
            val lines = mutableListOf<String>()
            var failure = ""
            var connection: HttpURLConnection? = null
            try {
                val endpoint = "https://site.api.espn.com/apis/v2/sports/soccer/" + league + "/standings"
                connection = URL(endpoint).openConnection() as HttpURLConnection
                connection.connectTimeout = 6000
                connection.readTimeout = 7000
                val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val groups = root.optJSONArray("children")
                val entries = if (groups != null && groups.length() > 0) {
                    groups.optJSONObject(0)?.optJSONObject("standings")?.optJSONArray("entries")
                } else root.optJSONObject("standings")?.optJSONArray("entries")
                if (entries != null) for (i in 0 until entries.length()) {
                    val entry = entries.optJSONObject(i) ?: continue
                    val team = entry.optJSONObject("team")?.optString("displayName").orEmpty()
                    val stats = entry.optJSONArray("stats")
                    var points = "-"
                    var played = "-"
                    var won = "-"
                    var drawn = "-"
                    var lost = "-"
                    var goalDiff = "-"
                    if (stats != null) for (j in 0 until stats.length()) {
                        val stat = stats.optJSONObject(j) ?: continue
                        val key = stat.optString("name") + " " + stat.optString("abbreviation")
                        val value = stat.optString("displayValue", stat.optString("value", "-"))
                        when {
                            key.contains("points", true) -> points = value
                            key.contains("gamesPlayed", true) || key.contains("played", true) -> played = value
                            key.contains("wins", true) -> won = value
                            key.contains("ties", true) || key.contains("draw", true) -> drawn = value
                            key.contains("losses", true) -> lost = value
                            key.contains("pointDifferential", true) || key.contains("goalDifference", true) -> goalDiff = value
                        }
                    }
                    if (team.isNotBlank()) lines.add((i + 1).toString() + ". " + team + "   Pts " + points + "   MP " + played + "   W " + won + " D " + drawn + " L " + lost + "   GD " + goalDiff)
                }
                if (lines.isEmpty()) failure = "The provider has not supplied a table for this competition."
            } catch (_: Exception) {
                failure = "League standings are unavailable right now. Try again later."
            } finally { connection?.disconnect() }
            runOnUiThread {
                body.removeAllViews()
                if (failure.isNotBlank()) body.addView(label(failure, 13f, muted, false))
                else lines.forEach { line ->
                    body.addView(label(line, 12f, white, false).apply {
                        setPadding(dp(4), dp(10), dp(4), dp(10))
                        background = rounded(panel, 8)
                    })
                    body.addView(space(5))
                }
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(blue)
            }
        }
    }

    private fun showMatchPicker() {
        val choices = allMatches.filter { it.state != "post" }
            .sortedWith(compareBy<Match> { if (it.state == "in") 0 else 1 })
            .take(100)
        if (choices.isEmpty()) {
            android.app.AlertDialog.Builder(this).setTitle("CHOOSE A MATCH")
                .setMessage("No fixtures are loaded yet. Refresh and try again.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = choices.map { m ->
            (if (m.state == "in") "● LIVE  " else "") + m.home + "  " +
                m.homeScore + " - " + m.awayScore + "  " + m.away +
                "\n" + (leagueNames[m.league] ?: m.league.uppercase()) + " • " + m.detail
        }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("SELECT YOUR MATCH")
            .setItems(labels) { _, which ->
                val m = choices[which]
                selected = m
                if (!Settings.canDrawOverlays(this)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    Toast.makeText(this, "Allow display over other apps, then choose the match again.", Toast.LENGTH_LONG).show()
                } else {
                    startForegroundService(Intent(this, FloatingScoreService::class.java).apply {
                        putExtra("event", m.id); putExtra("league", m.league)
                        putExtra("home", m.home); putExtra("away", m.away)
                        putExtra("homeLogo", m.homeLogo); putExtra("awayLogo", m.awayLogo)
                        putExtra("score", "${m.homeScore} - ${m.awayScore}"); putExtra("status", m.detail)
                    })
                    Toast.makeText(this, "Floating scoreboard started", Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("CLOSE", null).show()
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

    private fun parseScoreboard(root: JSONObject, league: String): List<Match> {
        val fresh = mutableListOf<Match>()
        val events = root.optJSONArray("events") ?: return fresh
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val comp = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val teams = comp.optJSONArray("competitors") ?: continue
            var home = "Home"; var away = "Away"
            var homeLogo = ""; var awayLogo = ""
            var hs = "0"; var ascore = "0"
            for (j in 0 until teams.length()) {
                val team = teams.optJSONObject(j) ?: continue
                val info = team.optJSONObject("team")
                val name = info?.optString("displayName") ?: "Team"
                val logo = info?.optString("logo")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: info?.optJSONArray("logos")?.optJSONObject(0)?.optString("href", "").orEmpty()
                if (team.optString("homeAway") == "home") {
                    home = name; homeLogo = logo; hs = team.optString("score", "0")
                } else {
                    away = name; awayLogo = logo; ascore = team.optString("score", "0")
                }
            }
            val type = comp.optJSONObject("status")?.optJSONObject("type")
            val state = type?.optString("state", "pre") ?: "pre"
            val detail = type?.optString("shortDetail", "Scheduled") ?: "Scheduled"
            fresh.add(Match(event.optString("id"), league, home, away, homeLogo, awayLogo, hs, ascore, detail, state))
        }
        return fresh
    }

    private fun loadMatches() {
        if (refreshInProgress) return
        refreshInProgress = true
        // Quiet background refresh: keep the current screen and scores visible.
        thread(name = "score-loader") {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(5)
            val successfulLeagues = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
            val tasks = leagues.map { league ->
                java.util.concurrent.Callable {
                    val fresh = mutableListOf<Match>()
                    var conn: HttpURLConnection? = null
                    try {
                        conn = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/$league/scoreboard")
                            .openConnection() as HttpURLConnection
                        conn.connectTimeout = 5000
                        conn.readTimeout = 5000
                        conn.setRequestProperty("Cache-Control", "no-cache")
                        val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        successfulLeagues.add(league)
                        val events = root.optJSONArray("events")
                        if (events != null) for (i in 0 until events.length()) {
                            val event = events.getJSONObject(i)
                            val comp = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                            val teams = comp.optJSONArray("competitors") ?: continue
                            var home = "Home"; var away = "Away"
                            var homeLogo = ""; var awayLogo = ""
                            var hs = "0"; var ascore = "0"
                            for (j in 0 until teams.length()) {
                                val team = teams.getJSONObject(j)
                                val info = team.optJSONObject("team")
                                val name = info?.optString("displayName") ?: "Team"
                                val logo = info?.optString("logo")?.takeIf { it.isNotBlank() && it != "null" }
                                    ?: info?.optJSONArray("logos")?.optJSONObject(0)?.optString("href", "").orEmpty()
                                if (team.optString("homeAway") == "home") {
                                    home = name; homeLogo = logo; hs = team.optString("score", "0")
                                } else {
                                    away = name; awayLogo = logo; ascore = team.optString("score", "0")
                                }
                            }
                            val type = comp.optJSONObject("status")?.optJSONObject("type")
                            val state = type?.optString("state", "pre") ?: "pre"
                            val detail = type?.optString("shortDetail", "Scheduled") ?: "Scheduled"
                            fresh.add(Match(event.optString("id"), league, home, away, homeLogo, awayLogo, hs, ascore, detail, state))
                        }
                    } catch (_: Exception) {
                    } finally {
                        conn?.disconnect()
                    }
                    fresh
                }
            }
            val fresh = mutableListOf<Match>()
            try {
                // Global ESPN soccer scoreboard covers competitions beyond our curated league list.
                var globalConn: HttpURLConnection? = null
                try {
                    globalConn = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard")
                        .openConnection() as HttpURLConnection
                    globalConn.connectTimeout = 7000
                    globalConn.readTimeout = 9000
                    globalConn.setRequestProperty("Cache-Control", "no-cache")
                    val globalRoot = JSONObject(globalConn.inputStream.bufferedReader().use { it.readText() })
                    successfulLeagues.add("all")
                    fresh.addAll(parseScoreboard(globalRoot, "all"))
                } catch (_: Exception) {
                } finally {
                    globalConn?.disconnect()
                }
                pool.invokeAll(tasks).forEach { future -> fresh.addAll(future.get()) }
            } catch (_: Exception) {
            } finally {
                pool.shutdownNow()
            }
            // Prefer the competition-specific copy when an event appears in both feeds.
            val uniqueFresh = fresh.distinctBy { it.id }
            runOnUiThread {
                if (successfulLeagues.isNotEmpty()) {
                    allMatches.removeAll { successfulLeagues.contains(it.league) || it.id in uniqueFresh.map { m -> m.id }.toSet() }
                    allMatches.addAll(uniqueFresh)
                    renderMatches()
                    statusText.text = "${allMatches.count { it.state == "in" }} LIVE  •  ${allMatches.size} matches"
                } else if (allMatches.isEmpty()) {
                    statusText.text = "Live scores unavailable. Check your connection and refresh."
                    matchList.removeAllViews()
                    matchList.addView(TextView(this).apply {
                        text = "We couldn't reach the live-score provider. This app uses ESPN data, not Supabase. Try again when your connection is stable."
                        setTextColor(muted); textSize = 12f; gravity = Gravity.CENTER
                        setPadding(dp(18), dp(24), dp(18), dp(24))
                        background = rounded(panel, 14)
                    })
                } else {
                    statusText.text = "Showing last loaded scores • refresh failed"
                }
                refreshInProgress = false
            }
        }
    }

    private fun renderMatches() {
        matchList.removeAllViews()
        val query = searchQuery.lowercase()
        val filtered = allMatches.filter { match ->
            val matchesFilter = when (activeFilter) {
                "LIVE" -> match.state == "in"
                "UPCOMING" -> match.state == "pre"
                "FINISHED" -> match.state == "post"
                "FAVOURITES" -> favouriteMatches.contains(match.id)
                else -> true
            }
            val matchesSearch = query.isBlank() ||
                match.home.lowercase().contains(query) ||
                match.away.lowercase().contains(query) ||
                (leagueNames[match.league] ?: match.league).lowercase().contains(query) ||
                match.detail.lowercase().contains(query)
            matchesFilter && matchesSearch
        }.sortedWith(compareBy<Match> { if (followedTeams.contains(it.home) || followedTeams.contains(it.away)) 0 else 1 }
            .thenBy { if (it.state == "in") 0 else if (it.state == "pre") 1 else 2 })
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
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), dp(9), dp(11), dp(9)); background = rounded(panel, 15) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val live = m.state == "in"
        top.addView(label(if (live) "● LIVE" else m.detail.uppercase(), 9f, if (live) Color.rgb(65, 220, 150) else muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(label("⚽  MATCH", 9f, muted, true))
        top.addView(label(if (favouriteMatches.contains(m.id)) "★" else "☆", 19f, if (favouriteMatches.contains(m.id)) Color.rgb(255, 196, 70) else muted, true).apply {
            setPadding(dp(10), 0, 0, 0)
            setOnClickListener {
                if (!favouriteMatches.add(m.id)) favouriteMatches.remove(m.id)
                getSharedPreferences("lousic_scores", MODE_PRIVATE).edit().putStringSet("favourite_matches", favouriteMatches.toSet()).apply()
                text = if (favouriteMatches.contains(m.id)) "★" else "☆"
                setTextColor(if (favouriteMatches.contains(m.id)) Color.rgb(255, 196, 70) else muted)
                if (activeFilter == "FAVOURITES") renderMatches()
            }
        })
        card.addView(top)
        card.addView(space(6))
        val teams = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val homeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        homeRow.addView(teamLogo(m.homeLogo), LinearLayout.LayoutParams(dp(23), dp(23)))
        val homeName = label(m.home, 13f, white, true); homeName.setPadding(dp(9), 0, 0, 0)
        homeRow.addView(homeName)
        names.addView(homeRow)
        names.addView(space(4))
        val awayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        awayRow.addView(teamLogo(m.awayLogo), LinearLayout.LayoutParams(dp(27), dp(27)))
        val awayName = label(m.away, 13f, white, true); awayName.setPadding(dp(9), 0, 0, 0)
        awayRow.addView(awayName)
        names.addView(awayRow)
        teams.addView(names)
        val scores = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        scores.addView(label(m.homeScore, 15f, white, true))
        scores.addView(space(4))
        scores.addView(label(m.awayScore, 15f, white, true))
        teams.addView(scores)
        card.addView(teams)
        val followTeam = label(
            if (followedTeams.contains(m.home) || followedTeams.contains(m.away)) "★  FOLLOWED TEAM SETTINGS"
            else "＋  FOLLOW A TEAM • PIN ITS NEXT FIXTURES",
            9f, Color.rgb(115, 180, 255), true
        ).apply {
            setPadding(0, dp(8), 0, dp(3))
            setOnClickListener {
                val choices = arrayOf(
                    (if (followedTeams.contains(m.home)) "✓  " else "＋  ") + m.home,
                    (if (followedTeams.contains(m.away)) "✓  " else "＋  ") + m.away
                )
                android.app.AlertDialog.Builder(this@MainActivity).setTitle("FOLLOW A TEAM")
                    .setItems(choices) { _, which ->
                        val team = if (which == 0) m.home else m.away
                        if (!followedTeams.add(team)) followedTeams.remove(team)
                        getSharedPreferences("lousic_scores", MODE_PRIVATE).edit()
                            .putStringSet("followed_teams", followedTeams.toSet()).apply()
                        renderMatches()
                    }.show()
            }
        }
        card.addView(followTeam)
        card.addView(space(7))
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
        card.setOnClickListener { showMatchCentre(m) }
        return card
    }


    private fun showMatchCentre(m: Match) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(18))
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("MATCH CENTRE")
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("CLOSE", null)
            .create()
        var currentHomeScore = m.homeScore
        var currentAwayScore = m.awayScore
        var currentDetail = m.detail
        var currentState = m.state
        fun section(title: String, value: String) {
            body.addView(label(title.uppercase(), 10f, Color.rgb(90, 160, 245), true).apply { setPadding(0, dp(15), 0, dp(5)) })
            body.addView(label(value, 13f, white, false).apply { setLineSpacing(dp(4).toFloat(), 1f) })
        }
        fun header() {
            body.addView(label(leagueNames[m.league] ?: m.league.uppercase(), 10f, muted, true))
            body.addView(space(8))
            body.addView(label(m.home, 18f, white, true))
            body.addView(label(currentHomeScore + " - " + currentAwayScore, 28f, white, true))
            body.addView(label(m.away, 18f, white, true))
            body.addView(label(currentDetail.uppercase(), 11f, if (currentState == "in") Color.rgb(65, 220, 150) else muted, true))
        }
        header()
        section("Match centre", "Loading match events and statistics…")
        dialog.show()
        thread(name = "match-centre") {
            var eventsText = "No event timeline is available for this match yet."
            var statsText = "Detailed statistics are not available for this fixture."
            var venueText = ""
            var lineupsText = "Lineup information is not available for this match yet."
            var failure = ""
            var connection: HttpURLConnection? = null
            try {
                val endpoint = "https://site.api.espn.com/apis/site/v2/sports/soccer/" + m.league + "/summary?event=" + m.id
                connection = URL(endpoint).openConnection() as HttpURLConnection
                connection.connectTimeout = 6000
                connection.readTimeout = 7000
                val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val competition = root.optJSONObject("header")?.optJSONArray("competitions")?.optJSONObject(0)
                venueText = competition?.optJSONObject("venue")?.optString("fullName").orEmpty()
                val statusType = competition?.optJSONObject("status")?.optJSONObject("type")
                currentDetail = statusType?.optString("shortDetail")?.takeIf { it.isNotBlank() } ?: currentDetail
                currentState = statusType?.optString("state")?.takeIf { it.isNotBlank() } ?: currentState
                val freshTeams = competition?.optJSONArray("competitors")
                if (freshTeams != null) for (teamIndex in 0 until freshTeams.length()) {
                    val freshTeam = freshTeams.optJSONObject(teamIndex) ?: continue
                    if (freshTeam.optString("homeAway") == "home") currentHomeScore = freshTeam.optString("score", currentHomeScore)
                    if (freshTeam.optString("homeAway") == "away") currentAwayScore = freshTeam.optString("score", currentAwayScore)
                }
                val plays = root.optJSONArray("plays")
                val lines = mutableListOf<String>()
                if (plays != null) for (i in 0 until plays.length()) {
                    val play = plays.optJSONObject(i) ?: continue
                    val description = play.optString("text").ifBlank { play.optJSONObject("type")?.optString("text").orEmpty() }
                    val clock = play.optJSONObject("clock")?.optString("displayValue").orEmpty()
                    if (description.isNotBlank()) lines.add(if (clock.isBlank()) description else clock + "  " + description)
                }
                if (lines.isNotEmpty()) eventsText = lines.takeLast(20).reversed().joinToString("\n")
                val teams = root.optJSONObject("boxscore")?.optJSONArray("teams")
                val statLines = mutableListOf<String>()
                if (teams != null) for (i in 0 until teams.length()) {
                    val team = teams.optJSONObject(i) ?: continue
                    val teamName = team.optJSONObject("team")?.optString("displayName").orEmpty()
                    if (teamName.isNotBlank()) statLines.add(teamName)
                    val stats = team.optJSONArray("statistics")
                    if (stats != null) for (j in 0 until stats.length()) {
                        val stat = stats.optJSONObject(j) ?: continue
                        val name = stat.optString("name")
                        val value = stat.optString("displayValue", stat.optString("value"))
                        if (name.isNotBlank() && value.isNotBlank()) statLines.add(name + ": " + value)
                    }
                }
                if (statLines.isNotEmpty()) statsText = statLines.take(32).joinToString("\n")
                val playerGroups = root.optJSONObject("boxscore")?.optJSONArray("players")
                val lineupLines = mutableListOf<String>()
                if (playerGroups != null) for (i in 0 until playerGroups.length()) {
                    val group = playerGroups.optJSONObject(i) ?: continue
                    val teamName = group.optJSONObject("team")?.optString("displayName").orEmpty()
                    if (teamName.isNotBlank()) lineupLines.add(teamName.uppercase())
                    val statistics = group.optJSONArray("statistics")
                    if (statistics != null) for (s in 0 until statistics.length()) {
                        val statGroup = statistics.optJSONObject(s) ?: continue
                        val athletes = statGroup.optJSONArray("athletes") ?: continue
                        for (a in 0 until athletes.length()) {
                            val player = athletes.optJSONObject(a) ?: continue
                            val athlete = player.optJSONObject("athlete")
                            val playerName = athlete?.optString("displayName").orEmpty()
                            if (playerName.isBlank()) continue
                            val position = athlete?.optJSONObject("position")?.optString("abbreviation").orEmpty()
                            val starter = player.optBoolean("starter", false)
                            val stats = player.optJSONArray("stats")
                            val statSummary = if (stats != null && stats.length() > 0) {
                                "  " + (0 until minOf(stats.length(), 4)).joinToString(" · ") { stats.optString(it) }
                            } else ""
                            lineupLines.add((if (starter) "XI  " else "SUB  ") + playerName +
                                (if (position.isNotBlank()) " ($position)" else "") + statSummary)
                        }
                    }
                    lineupLines.add("")
                }
                if (lineupLines.isNotEmpty()) lineupsText = lineupLines.take(36).joinToString("\n")
            } catch (_: Exception) {
                failure = "Match details could not be loaded. Check your connection and try again."
            } finally { connection?.disconnect() }
            runOnUiThread {
                body.removeAllViews()
                header()
                if (failure.isNotBlank()) section("Match details", failure) else {
                    section("Venue", venueText.ifBlank { "Venue information not supplied." })
                    section("Events and commentary", eventsText)
                    section("Match statistics", statsText)
                    section("Lineups and player stats", lineupsText)
                }
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(blue)
            }
        }
    }

    private fun teamLogo(url: String): ImageView {
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(Color.rgb(22, 42, 65), 8)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        if (url.isBlank()) return image
        synchronized(crestCache) {
            crestCache[url]?.let { image.setImageBitmap(it); return image }
        }
        thread(name = "team-crest") {
            var connection: HttpURLConnection? = null
            var bitmap: android.graphics.Bitmap? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                bitmap = BitmapFactory.decodeStream(connection.inputStream)
                if (bitmap != null) synchronized(crestCache) { crestCache[url] = bitmap!! }
                if (bitmap != null) runOnUiThread { image.setImageBitmap(bitmap) }
            } catch (_: Exception) {
            } finally { connection?.disconnect() }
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
