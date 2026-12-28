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
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.TimeUnit

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243C)
private val Electric = Color(0xFF328BFF)
private val Mint = Color(0xFF42D9A0)
private val InkMuted = Color(0xFF9BB0C8)

private data class LiveMatch(
    val id: String, val leagueCode: String, val league: String,
    val home: String, val away: String, val homeScore: Int, val awayScore: Int,
    val detail: String, val state: String, val homeLogo: String, val awayLogo: String, val kickoffTime: String
)

private data class MatchEvent(
    val id: String, val minute: String, val description: String, val kind: String
)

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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 20, 38)
        window.navigationBarColor = android.graphics.Color.rgb(7, 20, 38)
        overlayPermissionGranted = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
        setContent { LousicScoreApp(overlayPermissionGranted) }
    }
    override fun onResume() {
        super.onResume()
        overlayPermissionGranted = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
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
            return SimpleDateFormat("h:mm a z", Locale.getDefault()).format(instant)
        } catch (_: Exception) {
            // Try the next valid ISO-8601 timestamp shape.
        }
    }
    return ""
}
private fun fetchScoreboard(code: String, title: String): List<LiveMatch> {
    var connection: HttpURLConnection? = null
    return try {
        val url = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/$code/scoreboard?limit=100")
        connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 10000
        connection.setRequestProperty("User-Agent", "LousicLivescore/2.1 Android")
        connection.setRequestProperty("Cache-Control", "no-cache")
        val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val events = root.optJSONArray("events") ?: return emptyList()
        buildList {
            for (i in 0 until events.length()) {
                val event = events.optJSONObject(i) ?: continue
                val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                val teams = competition.optJSONArray("competitors") ?: continue
                var home: JSONObject? = null
                var away: JSONObject? = null
                for (j in 0 until teams.length()) {
                    val team = teams.optJSONObject(j) ?: continue
                    if (team.optString("homeAway") == "home") home = team else if (team.optString("homeAway") == "away") away = team
                }
                val h = home ?: continue
                val a = away ?: continue
                val statusType = competition.optJSONObject("status")?.optJSONObject("type")
                val state = statusType?.optString("state", "pre") ?: "pre"
                val sourceDetail = statusType?.optString("shortDetail")?.takeIf { it.isNotBlank() }
                    ?: statusType?.optString("detail")?.takeIf { it.isNotBlank() }
                    ?: if (state == "post") "FT" else "Scheduled"
                val kickoffTime = formatKickoffForDevice(event.optString("date"))
                // ESPN's pre-match detail can contain a fixed EST/ET label. Never show
                // that source string: the separate kickoffTime is formatted in the device zone.
                val detail = if (state == "pre") "Scheduled" else sourceDetail
                add(
                    LiveMatch(
                        event.optString("id"), code, title,
                        h.optJSONObject("team")?.optString("displayName") ?: h.optString("team"),
                        a.optJSONObject("team")?.optString("displayName") ?: a.optString("team"),
                        h.optString("score", "0").toIntOrNull() ?: 0,
                        a.optString("score", "0").toIntOrNull() ?: 0,
                        detail, state,
                        h.optJSONObject("team")?.optString("logo").orEmpty(),
                        a.optJSONObject("team")?.optString("logo").orEmpty(),
                        kickoffTime
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    } finally {
        connection?.disconnect()
    }
}

private suspend fun fetchMatchEvents(match: LiveMatch): List<MatchEvent> = withContext(Dispatchers.IO) {
    var connection: HttpURLConnection? = null
    try {
        val url = URL("https://site.api.espn.com/apis/site/v2/sports/soccer/${match.leagueCode}/summary?event=${match.id}")
        connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 7000
        connection.readTimeout = 9000
        connection.setRequestProperty("User-Agent", "LousicLivescore/2.2 Android")
        connection.setRequestProperty("Cache-Control", "no-cache")
        val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val plays = root.optJSONArray("plays") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until plays.length()) {
                val play = plays.optJSONObject(i) ?: continue
                val description = play.optString("text").ifBlank {
                    play.optJSONObject("type")?.optString("text").orEmpty()
                }
                if (description.isBlank()) continue
                val clock = play.optJSONObject("clock")?.optString("displayValue").orEmpty()
                val id = play.optString("id").ifBlank { (clock + "_" + description).hashCode().toString() }
                val lower = description.lowercase()
                val kind = when {
                    lower.contains("red card") || lower.contains("sent off") || lower.contains("second yellow") -> "RED CARD"
                    lower.contains("yellow card") || lower.contains("booked") -> "YELLOW CARD"
                    lower.contains("var") || lower.contains("video assistant referee") -> "VAR"
                    lower.contains("penalty") -> "PENALTY"
                    play.optBoolean("scoringPlay", false) -> "GOAL"
                    else -> "EVENT"
                }
                add(MatchEvent(id, clock, description, kind))
            }
        }.takeLast(30).reversed()
    } catch (_: Exception) {
        emptyList()
    } finally {
        connection?.disconnect()
    }
}

private suspend fun loadLiveMatches(): List<LiveMatch> = withContext(Dispatchers.IO) {
    // Query competitions concurrently and use one overall deadline. A slow league
    // must not delay reading every other completed scoreboard response.
    val pool = Executors.newFixedThreadPool(competitions.size)
    try {
        val completed = ExecutorCompletionService<List<LiveMatch>>(pool)
        competitions.forEach { (code, title) ->
            completed.submit(java.util.concurrent.Callable { fetchScoreboard(code, title) })
        }
        val collected = mutableListOf<LiveMatch>()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
        repeat(competitions.size) {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0L) return@repeat
            val task = completed.poll(remaining, TimeUnit.NANOSECONDS) ?: return@repeat
            try {
                collected.addAll(task.get())
            } catch (_: Exception) {
                // Keep successful competitions even if one feed fails.
            }
        }
        collected.distinctBy { it.id }
            .sortedWith(compareBy<LiveMatch>({ when (it.state) { "in" -> 0; "pre" -> 1; else -> 2 } }, { it.league }, { it.detail }))
    } finally {
        pool.shutdownNow()
    }
}

@Composable
private fun LousicScoreApp(permissionGranted: Boolean) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val hasOverlay = permissionGranted
    var matches by remember { mutableStateOf<List<LiveMatch>>(emptyList()) }
    var selected by remember { mutableStateOf<LiveMatch?>(null) }
    var filter by remember { mutableStateOf("ALL") }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pinned by remember { mutableStateOf(context.getSharedPreferences("lousic_scores", android.content.Context.MODE_PRIVATE).getStringSet("pinned_matches", emptySet())?.toSet() ?: emptySet()) }
    var previousScores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var goalMatch by remember { mutableStateOf<String?>(null) }
    var selectedEvents by remember { mutableStateOf<List<MatchEvent>>(emptyList()) }
    var eventsLoading by remember { mutableStateOf(false) }
    val goalScale by animateFloatAsState(if (goalMatch != null) 1.07f else 1f, spring(), label = "scoreGoal")

    suspend fun refresh() {
        if (refreshing) return
        refreshing = true
        val result = loadLiveMatches()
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
            delay(5_000)
        }
    }

    val visible = matches.filter { match ->
        (filter == "ALL" || when (filter) {
            "LIVE" -> match.state == "in"
            "UPCOMING" -> match.state == "pre"
            "FINISHED" -> match.state == "post"
            "PINNED" -> match.id in pinned
            else -> true
        }) && (query.isBlank() || match.home.contains(query, true) || match.away.contains(query, true) || match.league.contains(query, true))
    }
    val liveCount = matches.count { it.state == "in" }

    MaterialTheme(colorScheme = darkColorScheme(primary = Electric, background = Navy, surface = Panel, onBackground = Color.White, onSurface = Color.White)) {
        Column(Modifier.fillMaxSize().background(Navy)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("LOUSIC  /  FOOTBALL", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("Livescore", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                }
                Surface(color = Color(0xFF123B38), shape = RoundedCornerShape(50)) {
                    Text("●  $liveCount LIVE", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                Text("↻", Modifier.clickable { uiScope.launch { refresh() } }.padding(8.dp), color = Color.White, fontSize = 22.sp)
            }
            if (!hasOverlay) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF18385B)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Floating score permission", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Allow Lousic Livescore to show a pinned match over other apps.", color = InkMuted, fontSize = 12.sp)
                        Button(onClick = {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                        }) { Text("Grant permission") }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("MATCH CENTRE", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (refreshing) "UPDATING…" else "SCORES UPDATE EVERY 5s", color = InkMuted, fontSize = 9.sp)
            }
            var showAnimationLab by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
                Text("POP-UP ANIMATION LAB", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.clickable { showAnimationLab = !showAnimationLab }.padding(vertical = 7.dp))
                if (showAnimationLab) {
                    Text("Fake match • no live data changes", color = InkMuted, fontSize = 10.sp)
                    val demoEvents = listOf("goal" to "GOAL", "goal-away" to "AWAY GOAL",
                        "yellow" to "YELLOW", "red" to "RED", "penalty_goal" to "PENALTY GOAL",
                        "penalty_saved" to "SAVED", "penalty_missed" to "MISSED",
                        "var_confirmed" to "VAR OK", "var_overturned" to "VAR OVERTURN",
                        "kickoff" to "KICK-OFF", "halftime" to "HALF-TIME", "fulltime" to "FULL-TIME")
                    demoEvents.chunked(4).forEach { group ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            group.forEach { (eventType, title) ->
                                OutlinedButton(onClick = {
                                    if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context)) {
                                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                                    } else {
                                        val demo = Intent(context, FloatingScoreService::class.java).apply {
                                            putExtra("event", "animation-lab-demo")
                                            putExtra("league", "demo")
                                            putExtra("home", "Blue City"); putExtra("away", "Red United")
                                            putExtra("score", if (eventType == "goal-away") "2 - 2" else "2 - 1")
                                            putExtra("status", "67′")
                                            putExtra("fake", true)
                                            putExtra("simulate_event", true)
                                            putExtra("event_team", if (eventType == "goal-away") "away" else "home")
                                            putExtra("event_type", if (eventType == "goal-away") "goal" else eventType)
                                            putExtra("event_detail", "Demo Player • 67′")
                                        }
                                        if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(context, demo) else context.startService(demo)
                                    }
                                }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 3.dp, vertical = 2.dp)) {
                                    Text(title, fontSize = 9.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Search teams or competitions", color = InkMuted) }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Electric, unfocusedBorderColor = Panel)
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("ALL", "LIVE", "UPCOMING", "FINISHED", "PINNED").forEach { option ->
                    FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option, fontSize = 9.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Electric.copy(alpha = .25f), selectedLabelColor = Color.White, labelColor = InkMuted))
                }
            }
            if (error != null) {
                Text(error!!, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp), color = if (matches.isEmpty()) Color(0xFFFFB86B) else InkMuted, fontSize = 11.sp)
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (loading && matches.isEmpty()) item { Text("Loading live fixtures from football data…", Modifier.padding(22.dp), color = InkMuted) }
                val groups = visible.groupBy { it.league }
                groups.forEach { (league, fixtures) ->
                    item(key = "league_$league") {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(5.dp, 17.dp).background(Electric, RoundedCornerShape(4.dp)))
                            Text(league, Modifier.padding(start = 9.dp), color = InkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                    }
                    items(fixtures, key = { it.id }) { match ->
                        val changed = goalMatch == match.id
                        MatchCard(match, match.id in pinned, changed, goalScale,
                            onSelect = { selected = match },
                            onPin = {
                                if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context)) {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                                } else {
                                    pinned = if (match.id in pinned) pinned - match.id else pinned + match.id
                                    context.getSharedPreferences("lousic_scores", android.content.Context.MODE_PRIVATE).edit()
                                        .putStringSet("pinned_matches", pinned).apply()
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
                if (!loading && visible.isEmpty()) item {
                    Text(if (matches.isEmpty()) "No match data available right now." else "No matches in this filter.", Modifier.fillMaxWidth().padding(28.dp), color = InkMuted)
                }
            }
            Surface(color = Color(0xFF0B1C30)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("LIVE MATCHES", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${matches.size} MATCHES  •  ${pinned.size} PINNED", color = InkMuted, fontSize = 10.sp)
                }
            }
        }
        selected?.let { match ->
            LaunchedEffect(match.id) {
                var firstLoad = true
                while (true) {
                    if (firstLoad) eventsLoading = true
                    val latestEvents = fetchMatchEvents(match)
                    if (latestEvents.isNotEmpty()) selectedEvents = latestEvents
                    eventsLoading = false
                    firstLoad = false
                    delay(5000)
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
                            TeamBadge(match.away, Color(0xFF42D9A0), logoUrl = match.awayLogo)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(when (match.state) { "in" -> "LIVE MATCH"; "post" -> "FULL TIME"; else -> "FIXTURE" }, color = Electric, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        Text("Live match information and event timeline.", color = InkMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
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
    Card(Modifier.fillMaxWidth().clickable { onSelect() }, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(match.home, Color(0xFF328BFF), 27, match.homeLogo)
                    Text(match.home, Modifier.padding(start = 9.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(match.homeScore.toString(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.scale(if (goal) scale else 1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(match.away, Color(0xFF42D9A0), 27, match.awayLogo)
                    Text(match.away, Modifier.padding(start = 9.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(match.awayScore.toString(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.scale(if (goal) scale else 1f))
                }
            }
            Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                Text(match.detail, color = if (match.state == "in") Mint else InkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                if (match.state == "pre" && match.kickoffTime.isNotBlank()) {
                    Text(match.kickoffTime, color = Color(0xFFB9CBE0), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(7.dp))
                Button(onClick = onPin, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    Text(if (isPinned) "Pinned" else "Pin", fontSize = 10.sp)
                }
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
