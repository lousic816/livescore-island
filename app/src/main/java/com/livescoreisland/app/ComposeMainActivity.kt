package com.livescoreisland.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.TimeUnit

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF0D2038)
private val Electric = Color(0xFF328BFF)
private val Mint = Color(0xFF8FC2FF)
private val InkMuted = Color(0xFF9BB0C8)

private data class LiveMatch(
    val id: String, val leagueCode: String, val league: String,
    val home: String, val away: String, val homeScore: Int, val awayScore: Int,
    val detail: String, val state: String, val homeLogo: String, val awayLogo: String, val kickoffUtc: String, val kickoffTime: String,
    val espnLinks: List<EspnLink>
)

private data class MatchEvent(
    val id: String, val minute: String, val description: String, val kind: String
)

private data class EspnLink(val title: String, val url: String)
private data class MatchStat(val label: String, val home: String, val away: String)
private data class MatchDetails(
    val events: List<MatchEvent>,
    val links: List<EspnLink>,
    val stats: List<MatchStat>
)

private fun collectEspnLinks(value: Any?): List<EspnLink> {
    val found = linkedMapOf<String, EspnLink>()
    fun walk(node: Any?) {
        when (node) {
            is JSONObject -> {
                val rawUrl = node.optString("href").trim()
                if (rawUrl.isNotBlank()) {
                    val url = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        val rel = node.optJSONArray("rel")
                        val relation = if (rel != null && rel.length() > 0) rel.optString(0) else ""
                        val title = node.optString("shortText").ifBlank {
                            node.optString("text").ifBlank {
                                node.optString("title").ifBlank { relation.replaceFirstChar { it.uppercase() }.ifBlank { "Open on ESPN" } }
                            }
                        }
                        if (!found.containsKey(url)) found[url] = EspnLink(title, url)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) walk(node.opt(keys.next()))
            }
            is org.json.JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
        }
    }
    walk(value)
    return found.values.toList()
}

private val competitions = listOf(
    "eng.1" to "ENGLISH PREMIER LEAGUE",
    "eng.2" to "ENGLISH CHAMPIONSHIP",
    "eng.3" to "ENGLISH LEAGUE ONE",
    "eng.4" to "ENGLISH LEAGUE TWO",
    "esp.3" to "SPANISH TERCERA",
    "ita.3" to "ITALIAN SERIE C",
    "bra.2" to "BRAZIL SERIE B",
    "uefa.nations" to "UEFA NATIONS LEAGUE",
    "mex.1" to "MEXICAN LIGA MX",
    "ned.1" to "DUTCH EREDIVISIE",
    "por.1" to "PORTUGUESE PRIMEIRA LIGA",
    "sco.1" to "SCOTTISH PREMIERSHIP",
    "tur.1" to "TURKISH SUPER LIG",
    "aus.1" to "AUSTRALIAN A-LEAGUE",
    "jpn.2" to "JAPAN J2 LEAGUE",
    "conmebol.libertadores" to "CONMEBOL LIBERTADORES",
    "conmebol.sudamericana" to "CONMEBOL SUDAMERICANA",
    "esp.1" to "SPANISH LALIGA",
    "esp.2" to "SPANISH SEGUNDA",
    "ita.1" to "ITALIAN SERIE A",
    "ita.2" to "ITALIAN SERIE B",
    "ger.1" to "GERMAN BUNDESLIGA",
    "ger.2" to "GERMAN 2. BUNDESLIGA",
    "fra.1" to "FRENCH LIGUE 1",
    "fra.2" to "FRENCH LIGUE 2",
    "uefa.champions" to "UEFA CHAMPIONS LEAGUE",
    "uefa.europa" to "UEFA EUROPA LEAGUE",
    "uefa.europa.conf" to "UEFA CONFERENCE LEAGUE",
    "bra.1" to "BRAZIL SERIE A",
    "arg.1" to "ARGENTINA PRIMERA",
    "usa.1" to "MLS",
    "rsa.1" to "SOUTH AFRICAN PREMIERSHIP",
    "sa.1" to "SAUDI PRO LEAGUE",
    "jpn.1" to "JAPAN J1 LEAGUE"
)

class ComposeMainActivity : ComponentActivity() {
    var overlayPermissionGranted by mutableStateOf(false)
    var resumeVersion by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 20, 38)
        window.navigationBarColor = android.graphics.Color.rgb(7, 20, 38)
        overlayPermissionGranted = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
        setContent { LousicScoreApp(overlayPermissionGranted, resumeVersion) }
    }
    override fun onResume() {
        super.onResume()
        overlayPermissionGranted = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
        resumeVersion++
    }
}

internal fun localDateKey(date: Date = Date()): String =
    SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(date)

internal fun parseLocalDateKey(key: String): Date? =
    try {
        SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
            isLenient = false
        }.parse(key)
    } catch (_: Exception) { null }

internal fun formatLocalDate(date: Date, pattern: String): String =
    SimpleDateFormat(pattern, Locale.getDefault()).apply { timeZone = TimeZone.getDefault() }.format(date)
internal fun selectedDateAfterDayChange(selectedDateKey: String, previousTodayKey: String, newTodayKey: String): String =
    if (selectedDateKey == previousTodayKey) newTodayKey else selectedDateKey

internal fun dateStripLabel(day: Date, today: Date = Date()): String {
    val tomorrow = Calendar.getInstance().apply { time = today; add(Calendar.DAY_OF_YEAR, 1) }
    val yesterday = Calendar.getInstance().apply { time = today; add(Calendar.DAY_OF_YEAR, -1) }
    return when (localDateKey(day)) {
        localDateKey(today) -> "Today"
        localDateKey(tomorrow.time) -> "Tomorrow"
        localDateKey(yesterday.time) -> "Yesterday"
        else -> formatLocalDate(day, "EEE d")
    }
}

internal fun normalizeEspnMatchState(rawState: String, rawDetail: String, rawName: String, completed: Boolean = false): String {
    val state = rawState.trim().lowercase()
    val labels = "${rawDetail.trim()} ${rawName.trim()}".lowercase()
    return when {
        labels.contains("half-time") || labels.contains("halftime") || labels == "ht" ||
            state in setOf("halftime", "half_time", "break") -> "break"
        labels.contains("postpon") -> "postponed"
        labels.contains("cancel") -> "cancelled"
        labels.contains("suspend") -> "suspended"
        labels.contains("abandon") -> "abandoned"
        labels.contains("delay") -> "delayed"
        state == "in" || labels.contains("in progress") || labels.contains("live") -> "in"
        completed || state == "post" || labels.contains("full time") || labels.contains("final") -> "post"
        state == "pre" || labels.contains("scheduled") || labels.contains("not started") -> "pre"
        else -> "unknown"
    }
}

private fun formatKickoffForDevice(utcDate: String): String {
    if (utcDate.isBlank()) return ""
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mmX"
    )
    for (pattern in patterns) {
        try {
            val input = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val instant: Date = input.parse(utcDate) ?: continue
            return SimpleDateFormat("h:mm a z", Locale.getDefault()).apply { timeZone = TimeZone.getDefault() }.format(instant)
        } catch (_: Exception) {
            // Try the next valid ISO-8601 timestamp shape.
        }
    }
    return ""
}
private fun fetchEspnJson(url: String): JSONObject {
    var connection: HttpURLConnection? = null
    try {
        val upstream = URL(url)
        require(upstream.host == "site.api.espn.com" &&
            upstream.path.startsWith("/apis/site/v2/sports/soccer/")) {
            "Unsupported football data endpoint"
        }
        val target = upstream.path + (upstream.query?.let { "?$it" } ?: "")
        val execution = JSONObject()
            .put("body", JSONObject().put("target", target).toString())
            .put("async", false)
            .put("path", "/")
            .put("method", "POST")
            .put("headers", JSONObject().put("content-type", "application/json"))

        connection = (URL("https://cloud.appwrite.io/v1/functions/lousic-football-api/executions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7000
            readTimeout = 16000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-Appwrite-Project", "6b290898000fb1a817c8")
        }
        connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(execution.toString()) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status !in 200..299) throw IllegalStateException("Lousic football backend returned HTTP $status")
        val result = JSONObject(body)
        val functionStatus = result.optInt("responseStatusCode", 200)
        val responseBody = result.optString("responseBody")
        if (functionStatus !in 200..299 || responseBody.isBlank()) {
            throw IllegalStateException("Football data is temporarily unavailable (HTTP $functionStatus)")
        }
        return JSONObject(responseBody)
    } finally {
        connection?.disconnect()
    }
}

private fun parseEspnMatches(root: JSONObject, leagueCode: String, leagueName: String): List<LiveMatch> {
    val events = root.optJSONArray("events") ?: return emptyList()
    val result = mutableListOf<LiveMatch>()
    for (i in 0 until events.length()) {
        val event = events.optJSONObject(i) ?: continue
        val id = event.optString("id")
        if (id.isBlank()) continue
        val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: JSONObject()
        val competitors = competition.optJSONArray("competitors") ?: continue
        var home: JSONObject? = null
        var away: JSONObject? = null
        for (j in 0 until competitors.length()) {
            val competitor = competitors.optJSONObject(j) ?: continue
            when (competitor.optString("homeAway")) {
                "home" -> home = competitor
                "away" -> away = competitor
            }
        }
        val h = home ?: continue
        val a = away ?: continue
        val homeTeam = h.optJSONObject("team") ?: JSONObject()
        val awayTeam = a.optJSONObject("team") ?: JSONObject()
        val statusType = competition.optJSONObject("status")?.optJSONObject("type")
            ?: event.optJSONObject("status")?.optJSONObject("type") ?: JSONObject()
        val rawState = statusType.optString("state")
        val rawDetail = statusType.optString("shortDetail").ifBlank { statusType.optString("detail") }
        val rawName = statusType.optString("name")
        val state = normalizeEspnMatchState(rawState, rawDetail, rawName, statusType.optBoolean("completed"))
        val detail = when (state) {
            "in" -> rawDetail.ifBlank { "LIVE" }
            "break" -> "HALF-TIME"
            "post" -> rawDetail.ifBlank { "FULL TIME" }
            "postponed" -> "POSTPONED"
            "cancelled" -> "CANCELLED"
            "suspended" -> "SUSPENDED"
            "abandoned" -> "ABANDONED"
            "delayed" -> "DELAYED"
            "pre" -> rawDetail.ifBlank { "SCHEDULED" }
            else -> rawDetail.ifBlank { "STATUS UNAVAILABLE" }
        }
        result.add(
            LiveMatch(
                id, leagueCode, leagueName,
                homeTeam.optString("displayName").ifBlank { homeTeam.optString("name", "Home") },
                awayTeam.optString("displayName").ifBlank { awayTeam.optString("name", "Away") },
                h.optString("score").toIntOrNull() ?: 0,
                a.optString("score").toIntOrNull() ?: 0,
                detail, state,
                homeTeam.optString("logo"), awayTeam.optString("logo"),
                event.optString("date"), formatKickoffForDevice(event.optString("date")),
                (collectEspnLinks(event) + collectEspnLinks(root.optJSONArray("leagues")))
                    .distinctBy { it.url }
            )
        )
    }
    return result
}

private suspend fun loadLiveMatches(dateKey: String): List<LiveMatch> = withContext(Dispatchers.IO) {
    val executor = Executors.newFixedThreadPool(8)
    try {
        val requests = competitions.map { (code, name) ->
            executor.submit<List<LiveMatch>> {
                try {
                    val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/$code/scoreboard?dates=$dateKey&limit=100"
                    parseEspnMatches(fetchEspnJson(url), code, name)
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
        requests.flatMap { future ->
            try { future.get(12, TimeUnit.SECONDS) } catch (_: Exception) { emptyList() }
        }.distinctBy { it.id }
            .sortedWith(compareBy<LiveMatch>({ when (it.state) { "in" -> 0; "break" -> 0; "pre" -> 1; else -> 2 } }, { it.league }, { it.kickoffTime }))
    } finally {
        executor.shutdownNow()
    }
}

private suspend fun fetchMatchDetails(match: LiveMatch): MatchDetails = withContext(Dispatchers.IO) {
    try {
        val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/${match.leagueCode}/summary?event=${match.id}"
        val root = fetchEspnJson(url)
        val links = (match.espnLinks + collectEspnLinks(root)).distinctBy { it.url }
        val plays = root.optJSONArray("plays")
        val events = buildList {
            if (plays != null) for (i in 0 until plays.length()) {
                val play = plays.optJSONObject(i) ?: continue
                val description = play.optString("text").ifBlank {
                    play.optJSONObject("type")?.optString("text").orEmpty()
                }
                if (description.isBlank()) continue
                val lower = description.lowercase()
                val kind = when {
                    lower.contains("goal") -> "GOAL"
                    lower.contains("red card") || lower.contains("sent off") -> "RED CARD"
                    lower.contains("yellow card") || lower.contains("booked") -> "YELLOW CARD"
                    lower.contains("penalty") -> "PENALTY"
                    lower.contains("var") -> "VAR"
                    else -> "EVENT"
                }
                val minute = play.optJSONObject("clock")?.optString("displayValue").orEmpty()
                add(MatchEvent(play.optString("id", i.toString()), minute, description, kind))
            }
        }.takeLast(40).reversed()

        val teamStats = linkedMapOf<String, Map<String, String>>()
        val teamRows = root.optJSONObject("boxscore")?.optJSONArray("teams")
        if (teamRows != null) for (i in 0 until teamRows.length()) {
            val row = teamRows.optJSONObject(i) ?: continue
            val team = row.optJSONObject("team") ?: JSONObject()
            val teamName = team.optString("displayName").ifBlank { team.optString("name") }
            val values = linkedMapOf<String, String>()
            val stats = row.optJSONArray("statistics")
            if (stats != null) for (j in 0 until stats.length()) {
                val stat = stats.optJSONObject(j) ?: continue
                val label = stat.optString("label").ifBlank {
                    stat.optString("displayName").ifBlank { stat.optString("name") }
                }
                val value = stat.optString("displayValue").ifBlank { stat.optString("value") }
                if (label.isNotBlank() && value.isNotBlank()) values[label] = value
            }
            if (teamName.isNotBlank() && values.isNotEmpty()) teamStats[teamName] = values
        }
        val homeStats = teamStats.entries.firstOrNull { it.key.contains(match.home, true) || match.home.contains(it.key, true) }?.value.orEmpty()
        val awayStats = teamStats.entries.firstOrNull { it.key.contains(match.away, true) || match.away.contains(it.key, true) }?.value.orEmpty()
        val stats = homeStats.keys.intersect(awayStats.keys).map { label ->
            MatchStat(label, homeStats[label].orEmpty(), awayStats[label].orEmpty())
        }

        MatchDetails(events, links, stats)
    } catch (_: Exception) {
        MatchDetails(emptyList(), match.espnLinks, emptyList())
    }
}
@Composable
private fun LousicScoreApp(permissionGranted: Boolean, resumeVersion: Int) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val hasOverlay = permissionGranted
    var matches by remember { mutableStateOf<List<LiveMatch>>(emptyList()) }
    var selected by remember { mutableStateOf<LiveMatch?>(null) }
    var filter by remember { mutableStateOf("ALL") }
    var deviceTodayKey by remember { mutableStateOf(localDateKey()) }
    var selectedDateKey by remember { mutableStateOf(localDateKey()) }
    var calendarMonth by remember { mutableStateOf(Calendar.getInstance()) }
    var calendarMatchDates by remember { mutableStateOf<Set<String>>(emptySet()) }
    var calendarLoading by remember { mutableStateOf(false) }
    var calendarDayMatches by remember { mutableStateOf<List<LiveMatch>>(emptyList()) }
    var calendarDayLoading by remember { mutableStateOf(false) }
    var calendarDayError by remember { mutableStateOf<String?>(null) }
    var collapsedLeagues by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf("MATCHES") }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pinned by remember { mutableStateOf(context.getSharedPreferences("lousic_scores", android.content.Context.MODE_PRIVATE).getStringSet("pinned_matches", emptySet())?.toSet() ?: emptySet()) }
    var previousScores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var goalMatch by remember { mutableStateOf<String?>(null) }
    var selectedEvents by remember { mutableStateOf<List<MatchEvent>>(emptyList()) }
    var selectedLinks by remember { mutableStateOf<List<EspnLink>>(emptyList()) }
    var selectedStats by remember { mutableStateOf<List<MatchStat>>(emptyList()) }
    var matchCentreTab by remember { mutableStateOf("TIMELINE") }
    var eventsLoading by remember { mutableStateOf(false) }
    val goalScale by animateFloatAsState(if (goalMatch != null) 1.07f else 1f, spring(), label = "scoreGoal")

    suspend fun refresh() {
        if (refreshing) return
        refreshing = true
        val result = loadLiveMatches(selectedDateKey)
        if (result.isNotEmpty()) {
            // Only an increase in the combined score is a goal. Score corrections
            // must update immediately without playing a false goal animation.
            val changed = result.firstOrNull { m ->
                val old = previousScores[m.id]
                if (old == null || m.state != "in") false
                else {
                    val oldHome = old.substringBefore("-").toIntOrNull() ?: 0
                    val oldAway = old.substringAfter("-", "").toIntOrNull() ?: 0
                    m.homeScore + m.awayScore > oldHome + oldAway
                }
            }
            previousScores = result.associate { it.id to "${it.homeScore}-${it.awayScore}" }
            matches = result
            if (changed != null) {
                goalMatch = changed.id
                uiScope.launch {
                    delay(1100)
                    if (goalMatch == changed.id) goalMatch = null
                }
            }
            error = null
        } else if (matches.isEmpty()) {
            error = "Could not connect to live football data. Check your internet and try again."
        } else {
            error = "Connection interrupted • showing the last available scores"
        }
        loading = false
        refreshing = false
    }

    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(15_000)
        }
    }

    // Keep the device-local day current across midnight while the app remains open.
    // On a date rollover, follow the new day only if the user was viewing the old
    // "today"; a deliberately selected historical/future date remains selected.
    LaunchedEffect(Unit) {
        var lastLocalDay = localDateKey()
        while (true) {
            delay(30_000)
            val currentLocalDay = localDateKey()
            if (currentLocalDay != lastLocalDay) {
                deviceTodayKey = currentLocalDay
                selectedDateKey = selectedDateAfterDayChange(selectedDateKey, lastLocalDay, currentLocalDay)
                calendarMonth = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
                lastLocalDay = currentLocalDay
            }
        }
    }

    LaunchedEffect(selectedDateKey) { refresh() }

    // Re-evaluate the local calendar day and refresh live data whenever the app
    // returns to the foreground. UTC timestamps remain the source of truth.
    LaunchedEffect(resumeVersion) {
        val todayNow = localDateKey()
        selectedDateKey = selectedDateAfterDayChange(selectedDateKey, deviceTodayKey, todayNow)
        deviceTodayKey = todayNow
        refresh()
    }

    suspend fun loadCalendarDay(dateKey: String) {
        calendarDayLoading = true
        calendarDayError = null
        calendarDayMatches = emptyList()
        val result = withContext(Dispatchers.IO) {
            val executor = Executors.newFixedThreadPool(8)
            try {
                val requests = competitions.map { (code, name) ->
                    executor.submit<Pair<Boolean, List<LiveMatch>>> {
                        try {
                            val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/$code/scoreboard?dates=$dateKey&limit=100"
                            true to parseEspnMatches(fetchEspnJson(url), code, name)
                        } catch (_: Exception) { false to emptyList() }
                    }
                }
                val outcomes = requests.map { future ->
                    try { future.get(15, TimeUnit.SECONDS) } catch (_: Exception) { false to emptyList() }
                }
                Triple(outcomes.count { it.first }, outcomes.count { !it.first }, outcomes.flatMap { it.second }.distinctBy { it.id }
                    .sortedWith(compareBy<LiveMatch>({ it.league }, { it.kickoffTime })))
            } finally { executor.shutdownNow() }
        }
        calendarDayMatches = result.third
        if (result.first == 0 && result.second > 0) calendarDayError = "ESPN fixtures could not be loaded. Check your connection and retry."
        calendarDayLoading = false
    }

    suspend fun loadMonthMarkers(month: Calendar) {
        calendarLoading = true
        val start = (month.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        val end = (start.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH)) }
        val range = localDateKey(start.time) + "-" + localDateKey(end.time)
        calendarMatchDates = withContext(Dispatchers.IO) {
            val executor = Executors.newFixedThreadPool(8)
            try {
                competitions.map { (code, _) ->
                    executor.submit<Set<String>> {
                        try {
                            val root = fetchEspnJson("https://site.api.espn.com/apis/site/v2/sports/soccer/$code/scoreboard?dates=$range&limit=500")
                            val events = root.optJSONArray("events") ?: return@submit emptySet<String>()
                            buildSet {
                                for (i in 0 until events.length()) {
                                    val raw = events.optJSONObject(i)?.optString("date").orEmpty()
                                    val parsed = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mmX").firstNotNullOfOrNull { pattern ->
                                        try { SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }.parse(raw) } catch (_: Exception) { null }
                                    }
                                    if (parsed != null) add(localDateKey(parsed))
                                }
                            }
                        } catch (_: Exception) { emptySet<String>() }
                    }
                }.flatMap { try { it.get(18, TimeUnit.SECONDS) } catch (_: Exception) { emptySet() } }.toSet()
            } finally { executor.shutdownNow() }
        }
        calendarLoading = false
    }

    val visible = matches.filter { match ->
        (filter == "ALL" || when (filter) {
            "LIVE" -> match.state == "in" || match.state == "break"
            "UPCOMING" -> match.state == "pre"
            "FINISHED" -> match.state == "post"
            "POSTPONED" -> match.state == "postponed"
            "CANCELLED" -> match.state == "cancelled"
            "SUSPENDED" -> match.state == "suspended" || match.state == "abandoned"
            "DELAYED" -> match.state == "delayed"
            "OTHER" -> match.state == "unknown"
            "PINNED" -> match.id in pinned
            else -> true
        }) && (query.isBlank() || match.home.contains(query, true) || match.away.contains(query, true) || match.league.contains(query, true))
    }
    val liveCount = matches.count { it.state == "in" || it.state == "break" }

    MaterialTheme(colorScheme = darkColorScheme(primary = Electric, background = Navy, surface = Panel, onBackground = Color.White, onSurface = Color.White)) {
        Scaffold(
            containerColor = Navy,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF091A2D), contentColor = InkMuted) {
                    val destinations = listOf(
                        Triple("MATCHES", "Matches", "⚽"),
                        Triple("CALENDAR", "Calendar", "▦"),
                        Triple("LEAGUES", "Leagues", "🏆"),
                        Triple("FAVOURITES", "Favourites", "☆"),
                        Triple("SEARCH", "Search", "⌕")
                    )
                    destinations.forEach { (route, label, symbol) ->
                        NavigationBarItem(
                            selected = activeTab == route,
                            onClick = { activeTab = route },
                            icon = { Text(symbol, fontSize = 19.sp, color = if (activeTab == route) Electric else InkMuted) },
                            label = { Text(label, fontSize = 9.sp, fontWeight = FontWeight.SemiBold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Electric,
                                selectedTextColor = Color.White,
                                indicatorColor = Electric.copy(alpha = .15f),
                                unselectedTextColor = InkMuted
                            )
                        )
                    }
                }
            }
        ) { scaffoldPadding ->
            Column(Modifier.fillMaxSize().padding(scaffoldPadding).background(Navy)) {
                when (activeTab) {
                    "MATCHES" -> {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("LOUSIC FOOTBALL", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                                Text(formatLocalDate(parseLocalDateKey(selectedDateKey) ?: Date(), "EEE, d MMM"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                            Surface(color = Color(0xFF12345A), shape = RoundedCornerShape(30.dp)) {
                                Text("● $liveCount LIVE", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            Text("↻", Modifier.clickable { uiScope.launch { refresh() } }.padding(start = 14.dp, end = 3.dp), color = Electric, fontSize = 22.sp)
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                                .pointerInput(selectedDateKey) {
                                    var drag = 0f
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { _, amount -> drag += amount },
                                        onDragEnd = {
                                            if (kotlin.math.abs(drag) > 65f) {
                                                val base = parseLocalDateKey(selectedDateKey) ?: Date()
                                                val next = Calendar.getInstance().apply { time = base; add(Calendar.DAY_OF_YEAR, if (drag < 0f) 1 else -1) }
                                                selectedDateKey = localDateKey(next.time)
                                            }
                                            drag = 0f
                                        }
                                    )
                                },
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            (-3..3).forEach { offset ->
                                val base = parseLocalDateKey(selectedDateKey) ?: Date()
                                val day = Calendar.getInstance().apply { time = base; add(Calendar.DAY_OF_YEAR, offset) }
                                val key = localDateKey(day.time)
                                val label = dateStripLabel(day.time, parseLocalDateKey(deviceTodayKey) ?: Date())
                                Surface(
                                    modifier = Modifier.weight(1f).clickable { selectedDateKey = key },
                                    color = if (key == selectedDateKey) Electric.copy(alpha = .22f) else Panel,
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (key == selectedDateKey) Electric else Color.Transparent)
                                ) {
                                    Text(label, Modifier.padding(vertical = 10.dp), color = if (key == selectedDateKey) Color.White else InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (refreshing) "UPDATING ESPN…" else "MATCHES BY COMPETITION", Modifier.weight(1f), color = InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text("15 SEC", color = InkMuted, fontSize = 8.sp)
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("ALL", "LIVE", "UPCOMING", "FINISHED", "POSTPONED", "CANCELLED", "SUSPENDED", "DELAYED", "OTHER", "PINNED").forEach { option ->
                                FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option, fontSize = 9.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Electric.copy(alpha = .22f), selectedLabelColor = Color.White, labelColor = InkMuted))
                            }
                        }
                        if (!hasOverlay) {
                            Text("Enable floating score overlay", Modifier.clickable {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                            }.padding(horizontal = 16.dp, vertical = 7.dp), color = Mint, fontSize = 10.sp)
                        }
                        if (error != null) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(error.orEmpty(), Modifier.weight(1f), color = Color(0xFFFFB86B), fontSize = 10.sp)
                                Text("RETRY", Modifier.clickable { uiScope.launch { refresh() } }.padding(8.dp), color = Electric, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (loading && matches.isEmpty()) {
                                Row(Modifier.fillMaxWidth().padding(30.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(color = Electric, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Loading ESPN fixtures…", Modifier.padding(start = 10.dp), color = InkMuted, fontSize = 11.sp)
                                }
                            } else {
                                val groups = visible.groupBy { it.league }
                                groups.forEach { (league, fixtures) ->
                                    Row(Modifier.fillMaxWidth().clickable {
                                        collapsedLeagues = if (league in collapsedLeagues) collapsedLeagues - league else collapsedLeagues + league
                                    }.padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(3.dp, 15.dp).background(Electric, RoundedCornerShape(4.dp)))
                                        Text(league, Modifier.padding(start = 8.dp).weight(1f), color = InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .7.sp)
                                        Text("${fixtures.size}", color = InkMuted, fontSize = 9.sp)
                                        Text(if (league in collapsedLeagues) "＋" else "−", Modifier.padding(start = 8.dp), color = Electric, fontSize = 13.sp)
                                    }
                                    if (league !in collapsedLeagues) fixtures.forEach { match ->
                                        MatchCard(match, match.id in pinned, goalMatch == match.id, goalScale,
                                            onSelect = { selected = match },
                                            onPin = {
                                                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context)) {
                                                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                                                } else {
                                                    pinned = if (match.id in pinned) pinned - match.id else pinned + match.id
                                                    context.getSharedPreferences("lousic_scores", android.content.Context.MODE_PRIVATE).edit().putStringSet("pinned_matches", pinned).apply()
                                                    val intent = Intent(context, FloatingScoreService::class.java).apply {
                                                        putExtra("event", match.id); putExtra("league", match.leagueCode)
                                                        putExtra("home", match.home); putExtra("away", match.away)
                                                        putExtra("homeLogo", match.homeLogo); putExtra("awayLogo", match.awayLogo)
                                                        putExtra("score", "${match.homeScore} - ${match.awayScore}")
                                                        putExtra("status", match.detail); putExtra("kickoffTime", match.kickoffTime); putExtra("fake", false)
                                                    }
                                                    if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
                                                }
                                            })
                                    }
                                }
                                if (visible.isEmpty()) Text(if (matches.isEmpty()) "No ESPN matches available for this date." else "No matches in this filter.", Modifier.fillMaxWidth().padding(30.dp), color = InkMuted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    "CALENDAR" -> {
                        LaunchedEffect(activeTab) { if (activeTab == "CALENDAR") loadCalendarDay(selectedDateKey) }
                        LaunchedEffect(calendarMonth.timeInMillis) { loadMonthMarkers(calendarMonth) }
                        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("FIXTURES & RESULTS", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                                    Text("Calendar", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                                }
                                Text("TODAY", Modifier.clickable {
                                    val today = Calendar.getInstance()
                                    val key = localDateKey(today.time)
                                    calendarMonth = (today.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                                    selectedDateKey = key
                                    uiScope.launch { loadCalendarDay(key) }
                                }.background(Color(0xFF12345A), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp), color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(8.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth().pointerInput(calendarMonth.timeInMillis) {
                                    var drag = 0f
                                    detectHorizontalDragGestures(
                                        onHorizontalDrag = { _, amount -> drag += amount },
                                        onDragEnd = {
                                            if (kotlin.math.abs(drag) > 55f) calendarMonth = (calendarMonth.clone() as Calendar).apply { add(Calendar.MONTH, if (drag < 0f) 1 else -1) }
                                            drag = 0f
                                        }
                                    )
                                },
                                colors = CardDefaults.cardColors(containerColor = Panel),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("‹", Modifier.clickable { calendarMonth = (calendarMonth.clone() as Calendar).apply { add(Calendar.MONTH, -1) } }.padding(8.dp), color = Electric, fontSize = 25.sp)
                                        Text(formatLocalDate(calendarMonth.time, "MMMM yyyy"), Modifier.weight(1f), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        Text("›", Modifier.clickable { calendarMonth = (calendarMonth.clone() as Calendar).apply { add(Calendar.MONTH, 1) } }.padding(8.dp), color = Electric, fontSize = 25.sp)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        listOf("M","T","W","T","F","S","S").forEach { Text(it, Modifier.weight(1f), color = InkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                                    }
                                    val first = (calendarMonth.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                                    val offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7
                                    val total = first.getActualMaximum(Calendar.DAY_OF_MONTH)
                                    val cells = ((offset + total + 6) / 7) * 7
                                    for (week in 0 until cells / 7) {
                                        Row(Modifier.fillMaxWidth()) {
                                            for (col in 0..6) {
                                                val number = week * 7 + col - offset + 1
                                                Box(Modifier.weight(1f).height(39.dp).padding(2.dp), contentAlignment = Alignment.Center) {
                                                    if (number in 1..total) {
                                                        val day = (calendarMonth.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, number) }
                                                        val key = localDateKey(day.time)
                                                        val selectedDay = key == selectedDateKey
                                                        Column(Modifier.fillMaxSize().clickable {
                                                            selectedDateKey = key
                                                            uiScope.launch { loadCalendarDay(key) }
                                                        }.background(if (selectedDay) Electric.copy(alpha = .25f) else Color.Transparent, RoundedCornerShape(9.dp)),
                                                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                                            Text(number.toString(), color = if (selectedDay) Color.White else InkMuted, fontSize = 11.sp, fontWeight = if (selectedDay) FontWeight.Bold else FontWeight.Normal)
                                                            if (key in calendarMatchDates) Box(Modifier.size(4.dp).background(Electric, CircleShape))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Text(if (calendarLoading) "Finding ESPN match dates…" else "Blue markers indicate dates with ESPN fixtures.", color = InkMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 5.dp))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(formatLocalDate(parseLocalDateKey(selectedDateKey) ?: Date(), "EEEE, d MMMM"), Modifier.weight(1f), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("ESPN", color = InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                            when {
                                calendarDayLoading -> Row(Modifier.fillMaxWidth().padding(22.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Electric, strokeWidth = 2.dp)
                                    Text("Loading matches…", Modifier.padding(start = 10.dp), color = InkMuted, fontSize = 11.sp)
                                }
                                calendarDayError != null -> Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(calendarDayError.orEmpty(), color = Color(0xFFFF9B9B), fontSize = 11.sp)
                                    Text("RETRY", Modifier.clickable { uiScope.launch { loadCalendarDay(selectedDateKey) } }.padding(10.dp), color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                calendarDayMatches.isEmpty() -> Text("No matches on this day", Modifier.fillMaxWidth().padding(22.dp), color = InkMuted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                else -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    calendarDayMatches.forEach { match ->
                                        MatchCard(match, match.id in pinned, false, 1f, onSelect = { selected = match }, onPin = {
                                            pinned = if (match.id in pinned) pinned - match.id else pinned + match.id
                                            context.getSharedPreferences("lousic_scores", android.content.Context.MODE_PRIVATE).edit().putStringSet("pinned_matches", pinned).apply()
                                        })
                                    }
                                }
                            }
                        }
                    }
                    "SEARCH" -> {
                        Column(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("SEARCH", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text("Find teams & matches", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                placeholder = { Text("Team or competition", color = InkMuted) }, singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Electric, unfocusedBorderColor = Panel))
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                visible.forEach { match ->
                                    MatchCard(match, match.id in pinned, false, 1f, onSelect = { selected = match }, onPin = {
                                        pinned = if (match.id in pinned) pinned - match.id else pinned + match.id
                                        context.getSharedPreferences("lousic_scores", android.content.Context.MODE_PRIVATE).edit().putStringSet("pinned_matches", pinned).apply()
                                    })
                                }
                                if (visible.isEmpty()) Text("No matching ESPN fixtures found.", Modifier.fillMaxWidth().padding(24.dp), color = InkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    "LEAGUES" -> {
                        Column(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("COMPETITIONS", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text("Leagues", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Text("ESPN competitions available in Lousic Football.", color = InkMuted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                competitions.forEach { (code, name) ->
                                    Row(Modifier.fillMaxWidth().clickable {
                                        activeTab = "MATCHES"
                                        filter = "ALL"
                                        query = name
                                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(32.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) { Text("◈", color = Electric) }
                                        Text(name, Modifier.weight(1f).padding(start = 10.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text("›", color = InkMuted, fontSize = 18.sp)
                                    }
                                    HorizontalDivider(color = Panel)
                                }
                            }
                        }
                    }
                    else -> {
                        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("FAVOURITES", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text("Your followed teams & leagues", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Favourite teams, leagues and alerts will appear here as you follow them.", color = InkMuted, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
            }
        }
        selected?.let { match ->

            LaunchedEffect(match.id) {
                selectedEvents = emptyList()
                selectedStats = emptyList()
                selectedLinks = match.espnLinks
                matchCentreTab = "TIMELINE"
                var firstLoad = true
                while (true) {
                    if (firstLoad) eventsLoading = true
                    val details = fetchMatchDetails(match)
                    if (details.events.isNotEmpty()) selectedEvents = details.events
                    if (details.stats.isNotEmpty()) selectedStats = details.stats
                    if (details.links.isNotEmpty()) selectedLinks = details.links
                    eventsLoading = false
                    firstLoad = false
                    delay(15_000)
                }
            }
            Dialog(onDismissRequest = { selected = null }) {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("MATCH CENTRE", color = Electric, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            Text("×", Modifier.clickable { selected = null }.padding(6.dp), color = InkMuted, fontSize = 22.sp)
                        }
                        Text(match.league, color = InkMuted, fontSize = 10.sp)
                        Spacer(Modifier.height(18.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            TeamBadge(match.home, Color(0xFF328BFF), logoUrl = match.homeLogo)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AnimatedContent(targetState = "${match.homeScore}  –  ${match.awayScore}", label = "score") {
                                    Text(it, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                                }
                                Text(match.detail, color = if (match.state == "in") Mint else InkMuted, fontSize = 12.sp)
                            }
                            TeamBadge(match.away, Electric, logoUrl = match.awayLogo)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(when (match.state) { "in" -> "LIVE MATCH"; "break" -> "HALF-TIME"; "post" -> "FULL TIME"; else -> "FIXTURE" }, color = Electric, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        Text("Live match information and event timeline.", color = InkMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf("TIMELINE" to true, "STATS" to selectedStats.isNotEmpty()).filter { it.second }.forEach { tab ->
                                FilterChip(selected = matchCentreTab == tab.first, onClick = { matchCentreTab = tab.first },
                                    label = { Text(tab.first, fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Electric.copy(alpha = .25f), selectedLabelColor = Color.White, labelColor = InkMuted))
                            }
                        }
                        if (matchCentreTab == "TIMELINE") {
                            Text("MATCH EVENTS", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            if (eventsLoading) {
                            Text("Loading play-by-play…", color = InkMuted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
                        } else if (selectedEvents.isEmpty()) {
                            Text("No play-by-play events are available for this match yet.", color = InkMuted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
                        } else {
                            Column(Modifier.heightIn(max = 190.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                selectedEvents.take(9).forEach { event ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                        Text(event.minute.ifBlank { "•" }, color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(event.kind, color = Electric, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                            Text(event.description, color = Color.White, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                        } else if (matchCentreTab == "STATS" && selectedStats.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(match.home, Modifier.weight(1f), color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text("STATISTIC", Modifier.weight(1f), color = InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                Text(match.away, Modifier.weight(1f), color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            }
                            selectedStats.forEach { stat ->
                                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(stat.home, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(stat.label, color = InkMuted, fontSize = 10.sp)
                                        Text(stat.away, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }

                                }
                            }
                        }
                        if (selectedLinks.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            Text("ESPN LINKS", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.heightIn(max = 170.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                selectedLinks.forEach { link ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) } catch (_: Exception) { }
                                        }.padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(link.title, Modifier.weight(1f), color = Color.White, fontSize = 12.sp)
                                        Text("↗", color = Electric, fontSize = 16.sp)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            selected = null
                            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context)) {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                            } else {
                                val intent = Intent(context, FloatingScoreService::class.java).apply {
                                    putExtra("event", match.id); putExtra("league", match.leagueCode)
                                    putExtra("home", match.home); putExtra("away", match.away)
                                    putExtra("homeLogo", match.homeLogo); putExtra("awayLogo", match.awayLogo)
                                    putExtra("score", "${match.homeScore} - ${match.awayScore}")
                                    putExtra("status", match.detail); putExtra("kickoffTime", match.kickoffTime); putExtra("fake", false)
                                }
                                if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Pin floating score") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchCard(match: LiveMatch, isPinned: Boolean, goal: Boolean, scale: Float, onSelect: () -> Unit, onPin: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable { onSelect() },
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Electric.copy(alpha = if (goal) .65f else .07f))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(match.home, Electric, 21, match.homeLogo)
                    Text(match.home, Modifier.padding(start = 7.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(match.away, Mint, 21, match.awayLogo)
                    Text(match.away, Modifier.padding(start = 7.dp), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Column(Modifier.width(42.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (match.state in setOf("pre", "postponed", "cancelled", "delayed", "unknown")) {
                    Text("–", color = InkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("–", color = InkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(match.homeScore.toString(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.scale(if (goal) scale else 1f))
                    Text(match.awayScore.toString(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.scale(if (goal) scale else 1f))
                }
            }
            Column(Modifier.width(78.dp).padding(start = 5.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (match.state == "pre") match.kickoffTime.ifBlank { "SCHEDULED" } else match.detail.uppercase(),
                    color = if (match.state == "in" || match.state == "break") Mint else InkMuted,
                    fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                Text(if (isPinned) "● PINNED" else "+ PIN", Modifier.clickable { onPin() }.padding(vertical = 2.dp), color = if (isPinned) Mint else Electric, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun TeamBadge(name: String, tint: Color, size: Int = 42, logoUrl: String = "") {
    Box(Modifier.size(size.dp).background(tint.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
        if (logoUrl.isNotBlank()) {
            AsyncImage(model = logoUrl, contentDescription = "$name crest",
                modifier = Modifier.fillMaxSize().padding(2.dp), contentScale = ContentScale.Fit)
        } else {
            Text(name.take(1).uppercase(), color = tint, fontWeight = FontWeight.Black, fontSize = (size / 2.5).sp)
        }
    }
}
