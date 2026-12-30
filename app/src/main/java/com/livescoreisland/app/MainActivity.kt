package com.livescoreisland.app

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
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
    private val crestCache = android.util.LruCache<String, Bitmap>(4 * 1024 * 1024)
    private val crestRequests = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val crestExecutor = java.util.concurrent.Executors.newFixedThreadPool(2)
    @Volatile private var refreshInProgress = false
    private var animateNextMatchRender = true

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
        restoreCachedMatches()
        buildHome()
        if (allMatches.isNotEmpty()) {
            renderMatches()
            statusText.text = "Showing saved scores • updating…"
        }
        loadMatches()
    }

    private fun buildHome() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(5, 12, 23))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(18))
        }

        // Lousic's own match-centre identity with a familiar, information-dense football layout.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val identity = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        identity.addView(label("LOUSIC  /  FOOTBALL", 9f, Color.rgb(92, 170, 255), true))
        identity.addView(label("Livescore", 27f, white, true))
        top.addView(identity)
        val liveCount = label("● LIVE", 10f, Color.rgb(62, 224, 157), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(9), dp(11), dp(9))
            background = rounded(Color.rgb(12, 48, 48), 18)
        }
        top.addView(liveCount)
        refreshButton = label("↻", 22f, white, true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(19, 37, 59), 13)
            setPadding(dp(13), dp(8), dp(13), dp(8))
            setOnClickListener { loadMatches() }
        }
        val refreshLp = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }
        top.addView(refreshButton, refreshLp)
        content.addView(top)
        content.addView(space(15))

        val livePanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(Color.rgb(11, 39, 65), 13)
        }
        val liveDot = label("●", 13f, Color.rgb(60, 224, 153), true)
        livePanel.addView(liveDot)
        val liveInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setPadding(dp(9), 0, 0, 0)
        }
        liveInfo.addView(label("MATCH CENTRE", 9f, Color.rgb(125, 190, 255), true))
        statusText = label("Connecting to live football data…", 11f, Color.rgb(225, 235, 247), false)
        liveInfo.addView(statusText)
        livePanel.addView(liveInfo)
        val compButton = label("LEAGUES  ›", 9f, white, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = rounded(Color.rgb(28, 82, 139), 9)
            setOnClickListener { showCompetitions() }
        }
        livePanel.addView(compButton)
        content.addView(livePanel)
        content.addView(space(17))

        val searchBox = EditText(this).apply {
            hint = "Search teams, matches or leagues"
            setSingleLine(true)
            textSize = 13f
            setTextColor(white)
            setHintTextColor(Color.rgb(128, 150, 174))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(Color.rgb(15, 29, 47), 11)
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
        content.addView(space(16))

        val filterHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterHeading.addView(label("MATCHES", 12f, white, true), LinearLayout.LayoutParams(0, -2, 1f))
        filterHeading.addView(label("ALL COMPETITIONS", 8f, Color.rgb(119, 150, 181), true))
        content.addView(filterHeading)
        content.addView(space(9))

        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val filterViews = mutableMapOf<String, TextView>()
        listOf("ALL", "LIVE", "UPCOMING", "FINISHED", "FAVOURITES").forEach { filter ->
            val chip = TextView(this).apply {
                text = if (filter == "ALL") "All" else filter.lowercase().replaceFirstChar { it.uppercase() }
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(15), dp(9), dp(15), dp(9))
                setTextColor(if (activeFilter == filter) white else Color.rgb(155, 174, 197))
                background = rounded(
                    if (activeFilter == filter) Color.rgb(32, 111, 196) else Color.rgb(16, 29, 46), 18
                )
                setOnClickListener {
                    activeFilter = filter
                    filterViews.forEach { (key, view) ->
                        val selected = key == filter
                        view.background = rounded(
                            if (selected) Color.rgb(32, 111, 196) else Color.rgb(16, 29, 46), 18
                        )
                        view.setTextColor(if (selected) white else Color.rgb(155, 174, 197))
                    }
                    renderMatches()
                }
            }
            filterViews[filter] = chip
            val lp = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(7) }
            filterRow.addView(chip, lp)
        }
        filterScroll.addView(filterRow)
        content.addView(filterScroll)
        content.addView(space(17))

        val feedTitle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        feedTitle.addView(label("Today's matches", 19f, white, true), LinearLayout.LayoutParams(0, -2, 1f))
        feedTitle.addView(label("LIVE • SCORES • FIXTURES", 8f, Color.rgb(113, 153, 194), true))
        content.addView(feedTitle)
        content.addView(space(4))
        content.addView(label("Follow every moment across the competitions you follow.", 10f, muted, false))
        content.addView(space(11))

        // The floating scoreboard remains the app's signature feature: long-press any match.
        val overlayHint = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), dp(10), dp(11), dp(10))
            background = rounded(Color.rgb(12, 31, 51), 10)
        }
        overlayHint.addView(label("◉", 16f, Color.rgb(102, 183, 255), true))
        overlayHint.addView(label("  FLOATING LIVE SCORE", 9f, Color.rgb(179, 210, 241), true),
            LinearLayout.LayoutParams(0, -2, 1f))
        overlayHint.addView(label("Hold a match for options  ›", 9f, muted, false))
        content.addView(overlayHint)
        content.addView(space(7))
        content.addView(actionButton("TEST GOAL ANIMATION  •  DEMO ONLY", false) {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                Toast.makeText(this, "Allow display over other apps, then tap TEST GOAL ANIMATION again.", Toast.LENGTH_LONG).show()
            } else {
                startForegroundService(Intent(this, FloatingScoreService::class.java).apply {
                    putExtra("event", "lousic-demo-goal")
                    putExtra("league", "DEMO")
                    putExtra("home", "LOUSIC FC")
                    putExtra("away", "VISITORS")
                    putExtra("homeLogo", "")
                    putExtra("awayLogo", "")
                    putExtra("score", "1 - 0")
                    putExtra("status", "LIVE")
                    putExtra("fake", true)
                    putExtra("simulate_goal", true)
                    putExtra("event_type", "goal")
                    putExtra("event_team", "home")
                    putExtra("event_detail", "Demo Scorer • 67′")
                })
            }
        }, LinearLayout.LayoutParams(-1, dp(42)))
        content.addView(space(11))

        matchList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "Loading fixtures and live scores…"
                textSize = 12f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(32), 0, dp(32))
            })
        }
        content.addView(matchList)
        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
            setBackgroundColor(Color.rgb(7, 16, 28))
            elevation = dp(12).toFloat()
        }
        val navItems = listOf("⌂" to "HOME", "●" to "LIVE", "▤" to "LEAGUES", "★" to "SAVED", "⌕" to "SEARCH")
        navItems.forEachIndexed { index, pair ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, dp(3))
                setOnClickListener {
                    when (index) {
                        0 -> {
                            activeFilter = "ALL"
                            searchQuery = ""
                            searchBox.setText("")
                            renderMatches()
                        }
                        1 -> {
                            activeFilter = "LIVE"
                            filterViews.forEach { (key, view) ->
                                val chosen = key == "LIVE"
                                view.background = rounded(if (chosen) Color.rgb(32, 111, 196) else Color.rgb(16, 29, 46), 18)
                                view.setTextColor(if (chosen) white else Color.rgb(155, 174, 197))
                            }
                            renderMatches()
                        }
                        2 -> showCompetitions()
                        3 -> {
                            activeFilter = "FAVOURITES"
                            filterViews.forEach { (key, view) ->
                                val chosen = key == "FAVOURITES"
                                view.background = rounded(if (chosen) Color.rgb(32, 111, 196) else Color.rgb(16, 29, 46), 18)
                                view.setTextColor(if (chosen) white else Color.rgb(155, 174, 197))
                            }
                            renderMatches()
                        }
                        4 -> {
                            searchBox.requestFocus()
                            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                            imm.showSoftInput(searchBox, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                        }
                    }
                }
            }
            val active = index == 0
            item.addView(label(pair.first, 19f, if (active) Color.rgb(103, 184, 255) else Color.rgb(133, 155, 180), true))
            item.addView(label(pair.second, 8f, if (active) Color.rgb(103, 184, 255) else Color.rgb(133, 155, 180), true))
            bottom.addView(item, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        page.addView(bottom)
        setContentView(page)
    }

    private fun showCompetitions() {
        val dialogBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
        }
        val search = EditText(this).apply {
            hint = "Find a competition"; setSingleLine(true); textSize = 13f
            setTextColor(white); setHintTextColor(muted); background = rounded(panel, 10)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        dialogBody.addView(search, LinearLayout.LayoutParams(-1, dp(44)))
        dialogBody.addView(space(8))
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(rows) }
        dialogBody.addView(scroll, LinearLayout.LayoutParams(-1, dp(430)))
        val dialog = android.app.AlertDialog.Builder(this).setTitle("COMPETITION HUB")
            .setView(dialogBody).setNegativeButton("CLOSE", null).create()
        fun populate(query: String) {
            rows.removeAllViews()
            leagues.filter { code ->
                val name = leagueNames[code] ?: code
                query.isBlank() || name.contains(query, true) || code.contains(query, true)
            }.forEach { code ->
                val matches = allMatches.filter { it.league == code }
                val live = matches.count { it.state == "in" }
                val upcoming = matches.count { it.state == "pre" }
                val finished = matches.count { it.state == "post" }
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(11), dp(12), dp(11))
                    background = rounded(Color.rgb(13, 34, 56), 12)
                    isClickable = true; setOnClickListener { showCompetitionPage(code) }
                }
                card.addView(label(leagueNames[code] ?: code.uppercase(), 12f, white, true))
                card.addView(space(4))
                card.addView(label("$live LIVE  •  $upcoming UPCOMING  •  $finished FINISHED", 9f, muted, false))
                val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(7); rows.addView(card, lp)
            }
            if (rows.childCount == 0) rows.addView(label("No matching competitions.", 12f, muted, false))
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { populate(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        populate("")
        dialog.show()
    }

    private fun showCompetitionPage(league: String) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(14)) }
        val scroll = ScrollView(this).apply { addView(body) }
        val dialog = android.app.AlertDialog.Builder(this).setTitle(leagueNames[league] ?: league.uppercase())
            .setView(scroll).setPositiveButton("TABLE", null).setNegativeButton("CLOSE", null).create()
        val matches = allMatches.filter { it.league == league }
        body.addView(label("MATCHDAY OVERVIEW", 10f, Color.rgb(100, 177, 255), true))
        body.addView(label("${matches.size} loaded fixtures  •  ${matches.count { it.state == "in" }} live", 12f, muted, false))
        body.addView(space(10))
        listOf("LIVE", "UPCOMING", "FINISHED").forEach { group ->
            val subset = matches.filter { when(group) { "LIVE" -> it.state == "in"; "UPCOMING" -> it.state == "pre"; else -> it.state == "post" } }
            if (subset.isNotEmpty()) {
                body.addView(label(group, 11f, Color.rgb(100, 177, 255), true)); body.addView(space(5))
                subset.forEach { match ->
                    val row = label("${match.home}  ${match.homeScore} - ${match.awayScore}  ${match.away}\n${match.detail}", 12f, white, true)
                    row.setPadding(dp(10), dp(10), dp(10), dp(10)); row.background = rounded(panel, 9)
                    row.setOnClickListener { showMatchCentre(match) }
                    body.addView(row); body.addView(space(5))
                }
            }
        }
        dialog.setOnShowListener { dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener { dialog.dismiss(); showStandings(league) } }
        dialog.show()
    }

    private fun showTeamProfile(teamName: String) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        val dialog = android.app.AlertDialog.Builder(this).setTitle("TEAM PROFILE")
            .setView(ScrollView(this).apply { addView(body) }).setPositiveButton("CLOSE", null).create()
        body.addView(label(teamName, 22f, white, true))
        body.addView(label("TEAM FORM  •  LOADED MATCH DATA", 9f, Color.rgb(100, 177, 255), true))
        val teamMatches = allMatches.filter { it.home.equals(teamName, true) || it.away.equals(teamName, true) }
            .sortedByDescending { it.detail }.take(12)
        val form = teamMatches.mapNotNull { match ->
            if (match.state != "post") null else {
                val isHome = match.home.equals(teamName, true)
                val scored = (if (isHome) match.homeScore else match.awayScore).toIntOrNull()
                val conceded = (if (isHome) match.awayScore else match.homeScore).toIntOrNull()
                if (scored == null || conceded == null) null else if (scored > conceded) "W" else if (scored < conceded) "L" else "D"
            }
        }.take(5)
        body.addView(label(if (form.isEmpty()) "Recent form unavailable from currently loaded fixtures." else "Recent results: " + form.joinToString("  "), 12f, white, true))
        body.addView(space(10))
        body.addView(label("MATCHES IN THIS SESSION", 10f, Color.rgb(100, 177, 255), true))
        if (teamMatches.isEmpty()) body.addView(label("No matches for this team are currently loaded.", 12f, muted, false))
        teamMatches.forEach { match ->
            val row = label("${match.home}  ${match.homeScore} - ${match.awayScore}  ${match.away}\n${leagueNames[match.league] ?: match.league} • ${match.detail}", 11f, white, false)
            row.setPadding(dp(10), dp(9), dp(10), dp(9)); row.background = rounded(panel, 9)
            row.setOnClickListener { showMatchCentre(match) }
            body.addView(row); body.addView(space(5))
        }
        body.addView(space(8))
        val h2h = teamMatches.filter { (it.home.equals(teamName, true) && it.away.equals(teamName, true)).not() }
        body.addView(actionButton("HEAD-TO-HEAD SEARCH", true) {
            val opponents = allMatches.flatMap { listOf(it.home, it.away) }.filter { !it.equals(teamName, true) }.distinct().sorted()
            if (opponents.isEmpty()) Toast.makeText(this, "No opponent data loaded yet.", Toast.LENGTH_SHORT).show()
            else android.app.AlertDialog.Builder(this).setTitle("COMPARE $teamName")
                .setItems(opponents.toTypedArray()) { _, which -> showHeadToHead(teamName, opponents[which]) }.show()
        })
        dialog.show()
    }

    private fun showHeadToHead(first: String, second: String) {
        val meetings = allMatches.filter {
            (it.home.equals(first, true) && it.away.equals(second, true)) ||
            (it.home.equals(second, true) && it.away.equals(first, true))
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(15), dp(12), dp(15), dp(15)) }
        body.addView(label("$first  vs  $second", 18f, white, true))
        body.addView(space(8))
        if (meetings.isEmpty()) body.addView(label("No head-to-head meetings are present in the currently loaded scoreboard data. This is not a full historical record.", 12f, muted, false))
        else meetings.forEach { match ->
            val row = label("${match.home}  ${match.homeScore} - ${match.awayScore}  ${match.away}\n${match.detail}", 12f, white, false)
            row.setPadding(dp(10), dp(10), dp(10), dp(10)); row.background = rounded(panel, 9)
            row.setOnClickListener { showMatchCentre(match) }
            body.addView(row); body.addView(space(5))
        }
        android.app.AlertDialog.Builder(this).setTitle("HEAD-TO-HEAD").setView(body).setPositiveButton("CLOSE", null).show()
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
            android.app.AlertDialog.Builder(this).setTitle("PIN LIVE SCORES")
                .setMessage("No fixtures are loaded yet. Refresh and try again.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = choices.map { m ->
            (if (m.state == "in") "● LIVE  " else "") + m.home + "  " +
                m.homeScore + " - " + m.awayScore + "  " + m.away +
                "\n" + (leagueNames[m.league] ?: m.league.uppercase()) + " • " + m.detail
        }.toTypedArray()
        val checked = BooleanArray(choices.size)
        val picked = mutableListOf<Int>()
        android.app.AlertDialog.Builder(this).setTitle("PIN MATCHES")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) picked.add(which) else picked.remove(which)
            }
            .setPositiveButton("PIN SELECTED") { _, _ ->
                if (picked.isEmpty()) {
                    Toast.makeText(this, "Select at least one match to pin.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (!Settings.canDrawOverlays(this)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
                    Toast.makeText(this, "Allow display over other apps, then select the matches again.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                picked.take(5).forEach { index ->
                    val m = choices[index]
                    startForegroundService(Intent(this, FloatingScoreService::class.java).apply {
                        putExtra("event", m.id); putExtra("league", m.league)
                        putExtra("home", m.home); putExtra("away", m.away)
                        putExtra("homeLogo", m.homeLogo); putExtra("awayLogo", m.awayLogo)
                        putExtra("score", m.homeScore + " - " + m.awayScore); putExtra("status", m.detail)
                    })
                }
                if (picked.size > 5) Toast.makeText(this, "Only five pinned matches are supported.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("CANCEL", null).show()
    }

    private fun enableScoreAlerts() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 816)
            return
        }
        scheduleScoreAlerts()
    }

    private fun scheduleScoreAlerts() {
        val request = PeriodicWorkRequestBuilder<ScoreAlertWorker>(15, java.util.concurrent.TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "followed-team-score-alerts", ExistingPeriodicWorkPolicy.KEEP, request
        )
        Toast.makeText(this, "Followed-team score alerts enabled. Android checks periodically.", Toast.LENGTH_LONG).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 816) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) scheduleScoreAlerts()
            else Toast.makeText(this, "Notifications are off. You can enable them in Android app settings.", Toast.LENGTH_LONG).show()
        }
    }

    private fun showSettings() {
        val options = arrayOf("Refresh match data", "Enable followed-team score alerts", "Stop floating scoreboard", "About Lousic Livescore")
        android.app.AlertDialog.Builder(this).setTitle("Settings").setItems(options) { _, which ->
            when (which) {
                0 -> loadMatches()
                1 -> enableScoreAlerts()
                2 -> stopService(Intent(this, FloatingScoreService::class.java))
                3 -> android.app.AlertDialog.Builder(this).setTitle("Lousic Livescore").setMessage("A football live-score companion by Lousic Entertainment. Follow teams to receive score-change alerts. Background checks depend on Android scheduling and the available ESPN feed.").setPositiveButton("OK", null).show()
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
            // The worldwide feed includes the actual competition code in its event links.
            var eventLeague = league
            val links = event.optJSONArray("links")
            if (links != null) for (k in 0 until links.length()) {
                val href = links.optJSONObject(k)?.optString("href").orEmpty()
                val marker = "/league/"
                if (href.contains(marker)) {
                    eventLeague = href.substringAfter(marker).substringBefore("/").substringBefore("?")
                    break
                }
            }
            if (eventLeague == "all") {
                val note = comp.optString("altGameNote").lowercase()
                eventLeague = when {
                    note.contains("a-league men") -> "aus.1"
                    note.contains("a-league women") -> "aus.w.1"
                    note.contains("premier league") && note.contains("england") -> "eng.1"
                    else -> league
                }
            }
            fresh.add(Match(event.optString("id"), eventLeague, home, away, homeLogo, awayLogo, hs, ascore, detail, state))
        }
        return fresh
    }

    private fun restoreCachedMatches() {
        try {
            val raw = getSharedPreferences("lousic_scores", MODE_PRIVATE).getString("cached_matches", null) ?: return
            val array = org.json.JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                allMatches.add(Match(
                    item.optString("id"), item.optString("league"), item.optString("home"),
                    item.optString("away"), item.optString("homeLogo"), item.optString("awayLogo"),
                    item.optString("homeScore"), item.optString("awayScore"),
                    item.optString("detail"), item.optString("state")
                ))
            }
        } catch (_: Exception) { allMatches.clear() }
    }

    private fun saveMatchesToCache(matches: List<Match>) {
        try {
            val array = org.json.JSONArray()
            matches.forEach { m ->
                array.put(JSONObject().apply {
                    put("id", m.id); put("league", m.league); put("home", m.home); put("away", m.away)
                    put("homeLogo", m.homeLogo); put("awayLogo", m.awayLogo)
                    put("homeScore", m.homeScore); put("awayScore", m.awayScore)
                    put("detail", m.detail); put("state", m.state)
                })
            }
            getSharedPreferences("lousic_scores", MODE_PRIVATE).edit().putString("cached_matches", array.toString()).apply()
        } catch (_: Exception) {}
    }

    private fun loadMatches() {
        if (refreshInProgress) return
        refreshInProgress = true
        statusText.text = if (allMatches.isEmpty()) "Loading live scores…" else "Refreshing scores…"

        // One worldwide scoreboard request replaces 51 simultaneous league requests.
        // League feeds can be fetched on demand from the competition screen later.
        thread(name = "world-score-loader") {
            var connection: HttpURLConnection? = null
            var failure = false
            val fresh = mutableListOf<Match>()
            try {
                connection = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard").openConnection() as HttpURLConnection
                connection.connectTimeout = 4000
                connection.readTimeout = 5000
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "LivescoreAndroid/1.0")
                val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                fresh.addAll(parseScoreboard(root, "all"))
                if (fresh.isEmpty()) failure = true
            } catch (_: Exception) {
                failure = true
            } finally {
                connection?.disconnect()
            }
            runOnUiThread {
                if (!failure && fresh.isNotEmpty()) {
                    allMatches.clear()
                    allMatches.addAll(fresh.distinctBy { it.id })
                    renderMatches()
                    val liveCount = allMatches.count { it.state == "in" }
                    statusText.text = liveCount.toString() + " LIVE  •  " + allMatches.size + " matches"
                    saveMatchesToCache(allMatches)
                } else if (allMatches.isNotEmpty()) {
                    statusText.text = "Showing saved scores • refresh unavailable"
                } else {
                    statusText.text = "Scores unavailable. Check your connection and refresh."
                    matchList.removeAllViews()
                    matchList.addView(TextView(this).apply {
                        text = "We couldn't reach the live-score provider. Try refreshing in a moment."
                        setTextColor(muted); textSize = 12f; gravity = Gravity.CENTER
                        setPadding(dp(18), dp(24), dp(18), dp(24)); background = rounded(panel, 14)
                    })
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
        val animateCards = animateNextMatchRender
        filtered.take(60).forEachIndexed { index, match ->
            if (lastLeague != match.league) {
                val heading = label(leagueNames[match.league] ?: match.league.uppercase(), 10f, Color.rgb(110, 177, 255), true)
                heading.setPadding(dp(3), dp(15), 0, dp(8)); matchList.addView(heading)
                lastLeague = match.league
            }
            val card = matchCard(match)
            if (animateCards && index < 12) {
                card.alpha = 0f
                card.translationY = dp(9).toFloat()
                card.animate().alpha(1f).translationY(0f).setStartDelay((index * 32L).coerceAtMost(260L)).setDuration(240L).start()
            }
            matchList.addView(card)
            val gap = View(this); matchList.addView(gap, LinearLayout.LayoutParams(1, dp(9)))
        }
        animateNextMatchRender = false
    }

    private fun matchCard(m: Match): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(13), dp(11))
            background = rounded(Color.rgb(15, 30, 49), 17); isClickable = true; isFocusable = true
            elevation = dp(3).toFloat()
        }
        val live = m.state == "in"
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val status = if (live) "● LIVE  " + m.detail else if (m.state == "post") "FULL TIME" else m.detail.uppercase()
        top.addView(label(status, 9f, if (live) Color.rgb(65, 225, 157) else Color.rgb(150, 172, 196), true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(label(leagueNames[m.league] ?: m.league.uppercase(), 8f, Color.rgb(113, 150, 190), true))
        top.addView(label(if (favouriteMatches.contains(m.id)) "★" else "☆", 19f, if (favouriteMatches.contains(m.id)) Color.rgb(255, 197, 75) else muted, true).apply {
            setPadding(dp(9), 0, 0, 0)
            setOnClickListener {
                if (!favouriteMatches.add(m.id)) favouriteMatches.remove(m.id)
                getSharedPreferences("lousic_scores", MODE_PRIVATE).edit().putStringSet("favourite_matches", favouriteMatches.toSet()).apply()
                text = if (favouriteMatches.contains(m.id)) "★" else "☆"
                setTextColor(if (favouriteMatches.contains(m.id)) Color.rgb(255, 197, 75) else muted)
                if (activeFilter == "FAVOURITES") renderMatches()
            }
        })
        card.addView(top); card.addView(space(12))
        val teams = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun team(name: String, logo: String): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(teamLogo(logo, name), LinearLayout.LayoutParams(dp(34), dp(34)))
            addView(label(name, 10f, white, true).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(-1, dp(30)))
        }
        teams.addView(team(m.home, m.homeLogo), LinearLayout.LayoutParams(0, -2, 1f))
        val score = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(5), 0, dp(5), 0) }
        score.addView(label(m.homeScore + "  :  " + m.awayScore, 23f, white, true).apply {
            background = rounded(Color.rgb(24, 48, 75), 11); setPadding(dp(9), dp(5), dp(9), dp(5))
        })
        score.addView(label(if (live) "● LIVE" else if (m.state == "post") "FULL TIME" else "KICK-OFF", 8f, if (live) Color.rgb(65, 225, 157) else muted, true).apply { setPadding(0, dp(5), 0, 0) })
        teams.addView(score, LinearLayout.LayoutParams(dp(116), -2))
        teams.addView(team(m.away, m.awayLogo), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(teams); card.addView(space(10))
        val footer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        footer.addView(label("MATCH CENTRE  ·  STATS  ·  INSIGHTS  ↗", 9f, Color.rgb(111, 183, 255), true), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(footer)
        card.setOnClickListener {
            card.animate().cancel()
            card.animate().scaleX(0.985f).scaleY(0.985f).setDuration(75L).withEndAction {
                card.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
                showMatchCentre(m)
            }.start()
        }
        card.setOnLongClickListener {
            showMatchOptions(m)
            true
        }
        return card
    }

    private fun showMatchOptions(m: Match) {
        val options = arrayOf(
            "Start floating scoreboard",
            "Follow home and away teams",
            if (favouriteMatches.contains(m.id)) "Remove from saved matches" else "Save match",
            "Share match",
            "Open match centre"
        )
        android.app.AlertDialog.Builder(this)
            .setTitle(m.home + " vs " + m.away)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startFloatingScoreboard(m)
                    1 -> {
                        val names = arrayOf(m.home, m.away)
                        val checked = booleanArrayOf(followedTeams.contains(m.home), followedTeams.contains(m.away))
                        android.app.AlertDialog.Builder(this)
                            .setTitle("FOLLOW TEAMS")
                            .setMultiChoiceItems(names, checked) { _, index, isChecked ->
                                if (isChecked) followedTeams.add(names[index]) else followedTeams.remove(names[index])
                            }
                            .setPositiveButton("SAVE") { _, _ ->
                                getSharedPreferences("lousic_scores", MODE_PRIVATE).edit()
                                    .putStringSet("followed_teams", followedTeams.toSet()).apply()
                                renderMatches()
                                Toast.makeText(this, "Team preferences saved.", Toast.LENGTH_SHORT).show()
                            }
                            .setNegativeButton("CANCEL", null).show()
                    }
                    2 -> {
                        if (!favouriteMatches.add(m.id)) favouriteMatches.remove(m.id)
                        getSharedPreferences("lousic_scores", MODE_PRIVATE).edit()
                            .putStringSet("favourite_matches", favouriteMatches.toSet()).apply()
                        renderMatches()
                        Toast.makeText(this, if (favouriteMatches.contains(m.id)) "Match saved." else "Match removed.", Toast.LENGTH_SHORT).show()
                    }
                    3 -> shareMatch(m)
                    4 -> showMatchCentre(m)
                }
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun startFloatingScoreboard(m: Match) {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
            Toast.makeText(this, "Allow Lousic Livescore to display over other apps, then hold the match again.", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, FloatingScoreService::class.java).apply {
            putExtra("event", m.id); putExtra("league", m.league)
            putExtra("home", m.home); putExtra("away", m.away)
            putExtra("homeLogo", m.homeLogo); putExtra("awayLogo", m.awayLogo)
            putExtra("score", m.homeScore + " - " + m.awayScore); putExtra("status", m.detail)
        })
        Toast.makeText(this, "Floating scoreboard started.", Toast.LENGTH_SHORT).show()
    }

    private fun shareMatch(m: Match) {
        val shareText = m.home + " " + m.homeScore + " - " + m.awayScore + " " + m.away +
            "\\n" + (leagueNames[m.league] ?: m.league.uppercase()) + " • " + m.detail +
            "\\nFollow live football on Lousic Livescore."
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, m.home + " vs " + m.away)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }, "Share match"))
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
            val hero = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = rounded(Color.rgb(13, 39, 65), 17)
            }
            hero.addView(label(leagueNames[m.league] ?: m.league.uppercase(), 9f, Color.rgb(133, 190, 245), true))
            hero.addView(space(13))
            val teamsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            fun teamBlock(name: String, logo: String): LinearLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(teamLogo(logo, name), LinearLayout.LayoutParams(dp(45), dp(45)))
                addView(label(name, 11f, white, true).apply {
                    gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(-1, dp(34)))
            }
            teamsRow.addView(teamBlock(m.home, m.homeLogo).apply { setOnClickListener { showTeamProfile(m.home) } }, LinearLayout.LayoutParams(0, -2, 1f))
            val centreScore = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            centreScore.addView(label(currentHomeScore + " : " + currentAwayScore, 27f, white, true).apply {
                background = rounded(Color.rgb(24, 57, 91), 12)
                setPadding(dp(10), dp(7), dp(10), dp(7))
            })
            centreScore.addView(label(currentDetail.uppercase(), 9f,
                if (currentState == "in") Color.rgb(65, 225, 157) else muted, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(7), 0, 0)
            })
            teamsRow.addView(centreScore, LinearLayout.LayoutParams(dp(112), -2))
            teamsRow.addView(teamBlock(m.away, m.awayLogo).apply { setOnClickListener { showTeamProfile(m.away) } }, LinearLayout.LayoutParams(0, -2, 1f))
            hero.addView(teamsRow)
            body.addView(hero)
            body.addView(space(9))
        }
        fun matchActions() {
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val follow = actionButton(
                if (followedTeams.contains(m.home) && followedTeams.contains(m.away)) "FOLLOWING TEAMS" else "FOLLOW TEAMS",
                true
            ) {
                val names = arrayOf(m.home, m.away)
                val checked = booleanArrayOf(followedTeams.contains(m.home), followedTeams.contains(m.away))
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("FOLLOW TEAMS")
                    .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                        if (isChecked) followedTeams.add(names[which]) else followedTeams.remove(names[which])
                    }
                    .setPositiveButton("SAVE") { _, _ ->
                        getSharedPreferences("lousic_scores", MODE_PRIVATE).edit()
                            .putStringSet("followed_teams", followedTeams.toSet()).apply()
                        renderMatches()
                        Toast.makeText(this@MainActivity, "Team preferences saved.", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("CANCEL", null)
                    .show()
            }
            actions.addView(follow, LinearLayout.LayoutParams(0, dp(40), 1f))
            val share = actionButton("SHARE MATCH", false) {
                val shareText = buildString {
                    append(m.home).append(" ").append(currentHomeScore).append(" - ")
                    append(currentAwayScore).append(" ").append(m.away).append("\\n")
                    append(leagueNames[m.league] ?: m.league.uppercase()).append(" • ")
                    append(currentDetail).append("\\n")
                    append("Follow live football on Lousic Livescore.")
                }
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, m.home + " vs " + m.away)
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }, "Share match"))
            }
            val shareLp = LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(7) }
            actions.addView(share, shareLp)
            body.addView(actions)
            body.addView(space(7))
        }
        header()
        matchActions()
        section("Match centre", "Loading match events and statistics…")
        dialog.show()
        body.alpha = 0f
        body.translationY = dp(12).toFloat()
        body.animate().alpha(1f).translationY(0f).setDuration(220L).start()
        val playerRows = mutableListOf<Triple<String, String, String>>()
        thread(name = "match-centre") {
            var eventsText = "No event timeline is available for this match yet."
            var statsText = "Detailed statistics are not available for this fixture."
            var venueText = ""
            var lineupsText = "Lineup information is not available for this match yet."
            var intelligence: Triple<Int, Int, String>? = null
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
                intelligence = calculatePerformanceRatings(teams)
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
                            val playerId = athlete?.optString("id").orEmpty()
                            val roleAndStats = (if (starter) "STARTER" else "SUBSTITUTE") +
                                (if (position.isNotBlank()) " • $position" else "") + statSummary
                            lineupLines.add((if (starter) "XI  " else "SUB  ") + playerName +
                                (if (position.isNotBlank()) " ($position)" else "") + statSummary)
                            if (playerId.isNotBlank()) playerRows.add(Triple(playerName, playerId, roleAndStats))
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
                matchActions()
                if (failure.isNotBlank()) section("Match details", failure) else {
                    if (intelligence != null) addIntelligenceCard(body, m, intelligence!!)
                    section("Venue", venueText.ifBlank { "Venue information not supplied." })
                    section("Events and commentary", eventsText)
                    section("Match statistics", statsText)
                    body.addView(label("LINEUPS & PLAYER PROFILES", 10f, Color.rgb(90, 160, 245), true).apply { setPadding(0, dp(15), 0, dp(6)) })
                    if (playerRows.isEmpty()) {
                        body.addView(label(lineupsText, 12f, white, false).apply { setLineSpacing(dp(4).toFloat(), 1f) })
                    } else {
                        playerRows.distinctBy { it.second }.forEach { player ->
                            val playerCard = label(player.first + "\\n" + player.third + "\\nTAP FOR PLAYER DETAILS", 11f, white, true)
                            playerCard.setPadding(dp(11), dp(9), dp(11), dp(9))
                            playerCard.background = rounded(panel, 9)
                            playerCard.setOnClickListener { showPlayerProfile(m.league, player.second, player.first, player.third) }
                            body.addView(playerCard); body.addView(space(5))
                        }
                    }
                }
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(blue)
            }
        }
    }


    private fun showPlayerProfile(league: String, athleteId: String, playerName: String, matchInfo: String) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        val dialog = android.app.AlertDialog.Builder(this).setTitle("PLAYER PROFILE")
            .setView(ScrollView(this).apply { addView(body) }).setPositiveButton("CLOSE", null).create()
        body.addView(label(playerName, 21f, white, true))
        body.addView(label(matchInfo, 11f, Color.rgb(113, 184, 255), true))
        body.addView(space(10))
        val details = label("Loading player information…", 12f, muted, false)
        body.addView(details)
        dialog.show()
        thread(name = "player-profile") {
            var profile = "The provider has not supplied a detailed profile for this player."
            var connection: HttpURLConnection? = null
            try {
                val endpoint = "https://site.api.espn.com/apis/site/v2/sports/soccer/$league/athletes/$athleteId"
                connection = URL(endpoint).openConnection() as HttpURLConnection
                connection.connectTimeout = 5000; connection.readTimeout = 6000
                val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val athlete = root.optJSONObject("athlete") ?: root
                val fields = mutableListOf<String>()
                listOf("displayName" to "Name", "position" to "Position", "displayHeight" to "Height",
                    "displayWeight" to "Weight", "age" to "Age", "jersey" to "Squad number",
                    "birthPlace" to "Birthplace").forEach { (key, title) ->
                    val value = when (key) {
                        "position" -> athlete.optJSONObject(key)?.optString("displayName").orEmpty()
                        "birthPlace" -> athlete.optJSONObject(key)?.let { it.optString("city") + ", " + it.optString("country") }.orEmpty()
                        else -> athlete.optString(key).orEmpty()
                    }
                    if (value.isNotBlank() && value != "null") fields.add("$title: $value")
                }
                if (fields.isNotEmpty()) profile = fields.joinToString("\\n")
            } catch (_: Exception) {
                profile = "Detailed profile is unavailable from the free data feed right now. Matchday information above is still available."
            } finally { connection?.disconnect() }
            runOnUiThread { details.text = profile }
        }
    }

    // A transparent, statistics-based performance index. It is not a result prediction or a claimed machine-learning model.
    private fun calculatePerformanceRatings(teams: org.json.JSONArray?): Triple<Int, Int, String>? {
        if (teams == null || teams.length() < 2) return null
        val values = mutableMapOf<String, MutableMap<String, Double>>()
        for (i in 0 until teams.length()) {
            val team = teams.optJSONObject(i) ?: continue
            val side = team.optString("homeAway")
            if (side != "home" && side != "away") continue
            val stats = team.optJSONArray("statistics") ?: continue
            val map = mutableMapOf<String, Double>()
            for (j in 0 until stats.length()) {
                val stat = stats.optJSONObject(j) ?: continue
                val key = stat.optString("name").lowercase().replace(Regex("[^a-z]"), "")
                val raw = stat.optString("displayValue", stat.optString("value", ""))
                val number = Regex("-?\\d+(?:\\.\\d+)?").find(raw)?.value?.toDoubleOrNull()
                if (number != null) map[key] = number
            }
            values[side] = map
        }
        val home = values["home"] ?: return null
        val away = values["away"] ?: return null
        val metrics = listOf(
            listOf("possessionpct", "possession") to 0.25,
            listOf("totalshots", "shots") to 0.30,
            listOf("shotsontarget", "shotsontarget") to 0.30,
            listOf("cornerkicks", "corners") to 0.10,
            listOf("accuratepasses", "passescompleted") to 0.05
        )
        var homeAdvantage = 0.0
        var totalWeight = 0.0
        var used = 0
        for ((aliases, weight) in metrics) {
            val h = aliases.firstNotNullOfOrNull { home[it] }
            val a = aliases.firstNotNullOfOrNull { away[it] }
            if (h != null && a != null && h + a > 0.0) {
                homeAdvantage += ((h - a) / (h + a)).coerceIn(-1.0, 1.0) * weight
                totalWeight += weight
                used++
            }
        }
        if (used < 2 || totalWeight <= 0.0) return null
        val advantage = (homeAdvantage / totalWeight).coerceIn(-1.0, 1.0)
        val homeRating = (50.0 + advantage * 35.0).toInt().coerceIn(35, 85)
        val awayRating = (50.0 - advantage * 35.0).toInt().coerceIn(35, 85)
        val note = when {
            advantage > 0.18 -> "The home side leads the available performance metrics."
            advantage < -0.18 -> "The away side leads the available performance metrics."
            else -> "The available performance metrics are closely balanced."
        }
        return Triple(homeRating, awayRating, note)
    }

    private fun addIntelligenceCard(container: LinearLayout, match: Match, ratings: Triple<Int, Int, String>) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(Color.rgb(13, 39, 65), 15)
        }
        card.addView(label("PITCHSIDE IQ  •  PERFORMANCE INDEX", 10f, Color.rgb(111, 185, 255), true))
        card.addView(space(8))
        fun ratingRow(name: String, score: Int) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(label(name, 12f, white, true), LinearLayout.LayoutParams(0, dp(22), 1f))
            row.addView(label(score.toString() + " / 100", 13f, Color.rgb(133, 196, 255), true))
            card.addView(row)
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100; progress = score; progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(47, 143, 245))
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(35, 59, 82))
            }
            card.addView(bar, LinearLayout.LayoutParams(-1, dp(6)))
            card.addView(space(7))
        }
        ratingRow(match.home, ratings.first)
        ratingRow(match.away, ratings.second)
        card.addView(label(ratings.third, 11f, Color.rgb(215, 229, 244), false))
        card.addView(space(5))
        card.addView(label("Based only on available match statistics. Not a prediction. Scores may change as the match develops.", 9f, muted, false))
        container.addView(card)
        container.addView(space(8))
    }

    private fun teamLogo(url: String, teamName: String): ImageView {
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(Color.rgb(22, 42, 65), 9)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val initials = teamName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifBlank { "FC" }
        val fallback = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(fallback)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(27, 63, 101); canvas.drawCircle(48f, 48f, 46f, paint)
        paint.color = Color.WHITE; paint.textAlign = android.graphics.Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = 30f; canvas.drawText(initials, 48f, 58f, paint)
        image.setImageBitmap(fallback)
        if (url.isBlank()) return image
        image.tag = url
        crestCache.get(url)?.let { image.setImageBitmap(it); return image }
        if (!crestRequests.add(url)) return image
        crestExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 2500; connection.readTimeout = 3000
                connection.setRequestProperty("User-Agent", "Mozilla/5.0")
                connection.setRequestProperty("Accept", "image/*")
                val bytes = connection.inputStream.use { it.readBytes() }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val sample = if (bounds.outWidth > 256 || bounds.outHeight > 256) 4 else 1
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                if (bitmap != null) {
                    crestCache.put(url, bitmap)
                    runOnUiThread { if (image.tag == url) image.setImageBitmap(bitmap) }
                }
            } catch (_: Exception) {
            } finally { connection?.disconnect(); crestRequests.remove(url) }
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
