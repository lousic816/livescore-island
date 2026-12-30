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
import coil.ImageLoader
import coil.decode.SvgDecoder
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
    val id: String, val leagueCode: String, val league: String, val leagueLogo: String,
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
        // Explicit non-play outcomes take priority over the generic ESPN "post" state.
        labels.contains("postpon") -> "postponed"
        labels.contains("cancel") -> "cancelled"
        labels.contains("suspend") -> "suspended"
        labels.contains("abandon") -> "abandoned"
        labels.contains("delay") -> "delayed"
        // Confirmed full-time signals override stale live states and clocks.
        completed || state in setOf("post", "finished", "complete", "completed", "ended", "final") ||
            labels.contains("full time") || labels.contains("full-time") || labels.contains("fulltime") ||
            labels.contains("status_final") || labels == "ft" || labels.contains("after extra time") ||
            labels.contains("after penalties") || labels == "aet" || labels == "a.p." -> "post"
        labels.contains("half-time") || labels.contains("halftime") || labels == "ht" ||
            state in setOf("halftime", "half_time", "break") -> "break"
        state == "in" || labels.contains("in progress") || labels.contains("live") -> "in"
        state == "pre" || labels.contains("scheduled") || labels.contains("not started") -> "pre"
        else -> "unknown"
    }
}

internal fun normalizeProviderMatchState(rawStatus: String, detail: String, completed: Boolean = false, startTime: String = "", nowMillis: Long = System.currentTimeMillis()): String {
    val raw = rawStatus.trim().lowercase().replace('-', '_').replace(' ', '_')
    val labels = detail.trim().lowercase()
    return when {
        // Non-play outcomes must win even when ESPN reports terminal state=post.
        raw.contains("postpon") || labels.contains("postpon") -> "postponed"
        raw.contains("cancel") || labels.contains("cancel") -> "cancelled"
        raw.contains("suspend") || labels.contains("suspend") -> "suspended"
        raw.contains("abandon") || labels.contains("abandon") -> "abandoned"
        raw.contains("delay") || labels.contains("delay") -> "delayed"
        completed || raw in setOf("finished", "finish", "complete", "completed", "ended", "closed",
            "post", "full_time", "fulltime", "final", "after_extra_time", "after_penalties", "aet", "ap") ||
            labels.contains("full time") || labels.contains("full-time") || labels.contains("fulltime") ||
            labels == "ft" || labels.contains("match finished") || labels.contains("after extra time") ||
            labels.contains("after penalties") -> "post"
        // A future scheduled kickoff must override a stale/misreported ESPN live flag.
        kickoffEpoch(startTime).let { it != Long.MAX_VALUE && it > nowMillis } -> "pre"
        raw in setOf("in_progress", "live", "in") -> "in"
        raw in setOf("not_started", "scheduled", "pre") -> "pre"
        raw in setOf("halftime", "half_time", "break") -> "break"
        labels == "live" || labels.contains("in progress") -> "in"
        labels.contains("scheduled") || labels.contains("not started") -> "pre"
        labels.contains("half-time") || labels.contains("halftime") || labels == "ht" -> "break"
        else -> "unknown"
    }
}

private fun kickoffEpoch(utcDate: String): Long {
    if (utcDate.isBlank()) return Long.MAX_VALUE
    return try { java.time.Instant.parse(utcDate).toEpochMilli() }
    catch (_: Exception) {
        try {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            parser.parse(utcDate)?.time ?: Long.MAX_VALUE
        } catch (_: Exception) { Long.MAX_VALUE }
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
private fun fetchLousicFeed(feed: String, params: Map<String, String> = emptyMap()): JSONObject {
    var connection: HttpURLConnection? = null
    try {
        val query = (mapOf("feed" to feed) + params).entries.joinToString("&") {
            val encodedValue = if (it.key == "matchId" && it.value.startsWith("sr:")) it.value
                else java.net.URLEncoder.encode(it.value, "UTF-8")
            java.net.URLEncoder.encode(it.key, "UTF-8") + "=" + encodedValue
        }
        val execution = JSONObject()
            .put("body", "")
            .put("async", false)
            .put("path", "/?$query")
            .put("method", "GET")
            .put("headers", JSONObject().put("content-type", "application/json"))
        connection = (URL("https://cloud.appwrite.io/v1/functions/lousic-live-scores/executions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 9000
            readTimeout = 22000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-Appwrite-Project", "6b327cb4003d4b559d21")
        }
        connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(execution.toString()) }
        val status = connection.responseCode
        val body = (if (status in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status !in 200..299) throw IllegalStateException("Football service HTTP $status")
        val executionResult = JSONObject(body)
        val functionStatus = executionResult.optInt("responseStatusCode", 200)
        val responseBody = executionResult.optString("responseBody")
        if (functionStatus !in 200..299 || responseBody.isBlank()) throw IllegalStateException("Football feed unavailable (HTTP $functionStatus)")
        return JSONObject(responseBody)
    } finally { connection?.disconnect() }
}

private fun normalizeLogoLookup(value: String): String =
    value.lowercase().filter { it.isLetterOrDigit() }

private const val LOGO_CDN = "https://raw.githubusercontent.com/JoseArroyave/football-logos/main/logos"

private fun staticTeamLogo(name: String, context: android.content.Context? = null): String {
    val rawKey = normalizeLogoLookup(name)
    val key = rawKey.removePrefix("afc").removeSuffix("footballclub").removeSuffix("fc").removeSuffix("cf")
    val known = mapOf(
        // England
        "arsenal" to "england/Arsenal.svg", "astonvilla" to "england/Aston_Villa.svg",
        "bournemouth" to "england/Bournemouth.svg", "brentford" to "england/Brentford.svg",
        "brighton" to "england/Brighton.svg", "brightonandhovealbion" to "england/Brighton.svg",
        "burnley" to "england/Burnley.svg", "chelsea" to "england/Chelsea.svg",
        "crystalpalace" to "england/Crystal_Palace.svg", "everton" to "england/Everton.svg",
        "fulham" to "england/Fulham.svg", "ipswichtown" to "england/Ipswich.svg",
        "leicester" to "england/Leicester.svg", "leicestercity" to "england/Leicester.svg",
        "liverpool" to "england/Liverpool_FC.svg", "liverpoolfc" to "england/Liverpool_FC.svg",
        "manchestercity" to "england/Manchester_City.svg", "mancity" to "england/Manchester_City.svg",
        "manchesterunited" to "england/Manchester_United.svg", "manutd" to "england/Manchester_United.svg",
        "newcastle" to "england/Newcastle_United.svg", "newcastleunited" to "england/Newcastle_United.svg",
        "nottinghamforest" to "england/Nottingham_Forest.svg", "sunderland" to "england/Sunderland.svg",
        "tottenham" to "england/Tottenham.svg", "tottenhamhotspur" to "england/Tottenham.svg",
        "westham" to "england/West_Ham.svg", "westhamunited" to "england/West_Ham.svg",
        "wolverhampton" to "england/Wolverhampton_Wanderers.svg", "wolves" to "england/Wolverhampton_Wanderers.svg",
        // Spain
        "barcelona" to "spain/Barcelona.svg", "fcbarcelona" to "spain/Barcelona.svg",
        "realmadrid" to "spain/Real_Madrid.svg", "atleticomadrid" to "spain/Atletico_Madrid.svg",
        "atleticodemadrid" to "spain/Atletico_Madrid.svg", "sevilla" to "spain/Sevilla.svg",
        // Germany
        "bayernmunich" to "germany/Bayern_Munich.svg", "bayernmunchen" to "germany/Bayern_München.svg",
        "borussiadortmund" to "germany/Borussia_Dortmund.svg", "bayerleverkusen" to "germany/Bayer_Leverkusen.svg",
        // Italy
        "juventus" to "italy/Juventus.svg", "acmilan" to "italy/Milan.svg", "milan" to "italy/Milan.svg",
        "inter" to "italy/Inter.svg", "intermilan" to "italy/Inter.svg", "napoli" to "italy/Napoli.svg",
        "asroma" to "italy/AS_Roma.svg", "roma" to "italy/Roma.svg",
        // France
        "psg" to "france/PSG.svg", "parissaintgermain" to "france/Paris_Saint-Germain_(PSG).svg",
        "marseille" to "france/Marseille.svg",
        // Netherlands / Portugal
        "ajax" to "netherlands/Ajax.svg", "psv" to "netherlands/PSV_Eindhoven.svg",
        "psveindhoven" to "netherlands/PSV_Eindhoven.svg", "benfica" to "portugal/Benfica.svg",
        "fcporto" to "portugal/FC_Porto.svg", "porto" to "portugal/FC_Porto.svg",
        "sportingcp" to "portugal/Sporting_CP.svg",
        // Saudi Arabia / South Africa / Americas
        "alhilal" to "saudi-arabia/Al_Hilal.svg", "alnassr" to "saudi-arabia/Al_Nassr.svg",
        "mamelodisundowns" to "south-africa/Mamelodi_Sundowns.svg",
        "orlandopirates" to "south-africa/Orlando_Pirates.svg",
        "intermiami" to "usa/Inter_Miami_CF.svg", "intermiamicf" to "usa/Inter_Miami_CF.svg",
        "flamengo" to "brazil/Flamengo.svg", "palmeiras" to "brazil/Palmeiras.svg",
        "bocajuniors" to "argentina/Boca_Juniors.svg", "riverplate" to "argentina/River_Plate.svg"
    )
    val path = known[key]
    if (path != null) return "$LOGO_CDN/$path"
    return context?.let { TeamLogoCatalog.resolve(it, name) }.orEmpty()
}

private fun staticLeagueLogo(name: String, competitionCode: String = ""): String {
    val key = normalizeLogoLookup(name)
    val code = competitionCode.lowercase()
    val tournament = when {
        "championsleague" in key && ("afc" in key || code.startsWith("afc.")) -> "AFC_Champions_League_Elite.svg"
        "championsleague" in key && ("caf" in key || code.startsWith("caf.")) -> "CAF_Champions_League.svg"
        "championsleague" in key -> "UEFA_Champions_League.svg"
        "europaleague" in key -> "UEFA_Europa_League.svg"
        "conferenceleague" in key -> "UEFA_Conference_League.svg"
        "nationsleague" in key && ("concacaf" in key || code.startsWith("concacaf.")) -> "CONCACAF_Nations_League.svg"
        "nationsleague" in key -> "UEFA_Nations_League.svg"
        "africacupofnations" in key || code == "caf.africa.cup" -> "Africa_Cup_of_Nations_2025.svg"
        "copaamerica" in key -> "CONMEBOL_Copa_América_2024.svg"
        "libertadores" in key -> "Copa_Libertadores.svg"
        "sudamericana" in key -> "Copa_Sudamericana.svg"
        "clubworldcup" in key -> "FIFA_Club_World_Cup.svg"
        "worldcup" in key -> "FIFA_World_Cup_2026.svg"
        "asian cup" in name.lowercase() || "asiancup" in key -> "AFC_Asian_Cup.svg"
        "goldcup" in key -> "CONCACAF_Gold_Cup.svg"
        "euro" in key && "women" !in key -> "UEFA_Euro_2024.svg"
        else -> null
    }
    if (tournament != null) return "$LOGO_CDN/tournaments/$tournament"

    val domestic = when {
        code == "eng.1" || "premierleague" in key && "scottish" !in key -> "england/English_Premier_League.svg"
        code == "eng.2" || "championship" in key -> "england/English_Football_League.svg"
        code == "eng.3" || "leagueone" in key -> "england/EFL_League_One.svg"
        code == "eng.4" || "leaguetwo" in key -> "england/EFL_League_Two.svg"
        code == "esp.1" || "laliga" in key -> "spain/La_Liga.svg"
        code == "esp.2" || "segunda" in key -> "spain/La_Liga_2.svg"
        code == "esp.3" || "tercera" in key -> "spain/Tercera_Federación.svg"
        code == "ita.1" || "seriea" in key -> "italy/Serie_A.svg"
        code == "ita.2" || "serieb" in key -> "italy/Serie_B.svg"
        code == "ita.3" || "seriec" in key -> "italy/Serie_C.svg"
        code == "ger.1" || "bundesliga" in key && "2" !in key -> "germany/Bundesliga.svg"
        code == "ger.2" || "2bundesliga" in key -> "germany/2._Bundesliga.svg"
        code == "fra.1" || "ligue1" in key -> "france/Ligue_1.svg"
        code == "fra.2" || "ligue2" in key -> "france/Ligue_2.svg"
        code == "ned.1" || "eredivisie" in key -> "netherlands/Eredivisie.svg"
        code == "por.1" || "primeira" in key -> "portugal/Primeira_Liga.svg"
        code == "sco.1" || "scottishpremiership" in key -> "scotland/Scottish_Premiership.svg"
        code == "tur.1" || "superlig" in key -> "turkey/Super_Lig.svg"
        code == "aus.1" || "aleague" in key -> "australia/A-League.svg"
        code == "jpn.1" || "j1league" in key -> "japan/J1_League.svg"
        code == "jpn.2" || "j2league" in key -> "japan/J2_League.svg"
        code == "bra.1" || "brasileirao" in key || "seriea" in key && "brazil" in key -> "brazil/Brazilian_Serie_A.svg"
        code == "bra.2" || "serieb" in key && "brazil" in key -> "brazil/Brazilian_Serie_B.svg"
        code == "arg.1" || "argentinaprimer" in key -> "argentina/Argentina_Primera_Division.svg"
        code == "usa.1" || key == "mls" -> "usa/MLS_-_Major_League_Soccer.svg"
        code == "rsa.1" || "southafricanpremier" in key -> "south-africa/Premier_Soccer_League.svg"
        code == "sa.1" || "saudiproleague" in key -> "saudi-arabia/Saudi_Professional_League.svg"
        else -> null
    }
    if (domestic != null) return "$LOGO_CDN/$domestic"

    val federation = when {
        code.startsWith("uefa.") -> "UEFA.svg"
        code.startsWith("conmebol.") -> "CONMEBOL.svg"
        code.startsWith("caf.") -> "CAF.svg"
        code.startsWith("afc.") -> "AFC.svg"
        code.startsWith("concacaf.") -> "Concacaf.svg"
        code.startsWith("ofc.") -> "OFC.svg"
        else -> null
    }
    if (federation != null) return "$LOGO_CDN/tournaments/$federation"

    // Country flag fallback ensures lesser-known domestic competitions still
    // have a real visual badge when the provider has no competition crest.
    val flag = when {
        code.startsWith("eng.") -> "gb-eng"
        code.startsWith("sco.") -> "gb-sct"
        code.startsWith("esp.") -> "es"
        code.startsWith("ita.") -> "it"
        code.startsWith("ger.") -> "de"
        code.startsWith("fra.") -> "fr"
        code.startsWith("ned.") -> "nl"
        code.startsWith("por.") -> "pt"
        code.startsWith("tur.") -> "tr"
        code.startsWith("aus.") -> "au"
        code.startsWith("jpn.") -> "jp"
        code.startsWith("bra.") -> "br"
        code.startsWith("arg.") -> "ar"
        code.startsWith("usa.") -> "us"
        code.startsWith("rsa.") -> "za"
        code.startsWith("sa.") -> "sa"
        code.startsWith("mex.") -> "mx"
        else -> null
    }
    return flag?.let { "https://flagcdn.com/w80/$it.png" }.orEmpty()
}

private fun logoImageLoader(context: android.content.Context): ImageLoader =
    ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()

private fun parseEspnMatches(root: JSONObject): List<LiveMatch> {
    val summaries = root.optJSONObject("data")?.optJSONArray("summaries") ?: return emptyList()
    val result = mutableListOf<LiveMatch>()
    for (i in 0 until summaries.length()) {
        val item = summaries.optJSONObject(i) ?: continue
        // ESPN is the sole match-data source. Ignore any legacy cached/provider rows.
        if (!item.optString("provider").equals("ESPN", ignoreCase = true)) continue
        val event = item.optJSONObject("sport_event") ?: continue
        val competitors = event.optJSONArray("competitors") ?: continue
        var home: JSONObject? = null
        var away: JSONObject? = null
        for (j in 0 until competitors.length()) {
            val team = competitors.optJSONObject(j) ?: continue
            when (team.optString("qualifier")) { "home" -> home = team; "away" -> away = team }
        }
        val h = home ?: continue
        val a = away ?: continue
        val status = item.optJSONObject("sport_event_status") ?: JSONObject()
        val raw = status.optString("status", status.optString("match_status", "not_started")).lowercase()
        val providerDetail = status.optString("detail")
        val completed = status.optBoolean("completed", false) || status.optBoolean("is_completed", false)
        val startTime = event.optString("start_time")
        val normalizedState = normalizeProviderMatchState(raw, providerDetail, completed, startTime)
        // The backend has already normalized ESPN's machine state and period.
        // Do not independently reinterpret or override it in the Android client.
        val state = normalizedState
        // Never leave a finished match displaying an old 90+N clock or stale half-time text.
        val detail = if (state == "in" &&
            (providerDetail.contains("half-time", true) || providerDetail.contains("halftime", true) || providerDetail.equals("HT", true))) {
            "LIVE"
        } else if (state == "post") {
            if (providerDetail.contains("full", true) || providerDetail.equals("FT", true) ||
                providerDetail.contains("final", true) || providerDetail.contains("extra time", true) ||
                providerDetail.contains("penalt", true)) providerDetail else "FULL TIME"
        } else providerDetail.ifBlank {
            when (state) { "in" -> "LIVE"; "break" -> "HALF-TIME"; "postponed" -> "POSTPONED";
                "cancelled" -> "CANCELLED"; "suspended" -> "SUSPENDED"; "delayed" -> "DELAYED";
                "pre" -> "SCHEDULED"; else -> "SCHEDULED" }
        }
        val context = event.optJSONObject("sport_event_context") ?: JSONObject()
        val competition = context.optJSONObject("competition") ?: JSONObject()
        val id = event.optString("id")
        if (!id.startsWith("espn:")) continue
        val competitionId = competition.optString("id").removePrefix("espn:").ifBlank { "all" }
        val competitionLogo = competition.optString("logo").ifBlank { competition.optString("logo_url") }
        val links = emptyList<EspnLink>()
        result.add(LiveMatch(
            id, competitionId, competition.optString("name").ifBlank { "FOOTBALL" }, competitionLogo,
            h.optString("name", "Home"), a.optString("name", "Away"),
            status.optInt("home_score", 0), status.optInt("away_score", 0),
            detail, state, h.optString("logo"), a.optString("logo"),
            startTime, formatKickoffForDevice(startTime), links
        ))
    }
    return result.distinctBy { it.id }.sortedWith(compareBy<LiveMatch>(
        { when (it.state) { "in", "break" -> 0; "pre" -> 1; else -> 2 } },
        { if (it.state == "pre") kickoffEpoch(it.kickoffUtc) else Long.MAX_VALUE },
        { it.league }
    ))
}

private suspend fun loadLiveMatches(dateKey: String): List<LiveMatch> = withContext(Dispatchers.IO) {
    val date = if (dateKey.length == 8) "${dateKey.substring(0,4)}-${dateKey.substring(4,6)}-${dateKey.substring(6,8)}" else dateKey
    parseEspnMatches(fetchLousicFeed("daily", mapOf("date" to date)))
}

private suspend fun fetchMatchDetails(match: LiveMatch): MatchDetails = withContext(Dispatchers.IO) {
    try {
        // Match centre requests are ESPN-only; reject legacy Goal/Sportradar IDs.
        if (!match.id.startsWith("espn:")) return@withContext MatchDetails(emptyList(), match.espnLinks, emptyList())
        val params = mapOf("matchId" to match.id, "league" to match.leagueCode)
        val root = fetchLousicFeed("match", params)
        val data = root.optJSONObject("data") ?: JSONObject()
        val timeline = data.optJSONArray("timeline") ?: data.optJSONArray("events") ?: org.json.JSONArray()
        val events = buildList {
            for (i in 0 until timeline.length()) {
                val row = timeline.optJSONObject(i) ?: continue
                val type = row.optString("type", "EVENT")
                val description = row.optString("comment").ifBlank { row.optString("description") }
                if (description.isBlank()) continue
                add(MatchEvent(row.optString("id", i.toString()), row.optString("match_time"), description, type.uppercase()))
            }
        }
        MatchDetails(events, match.espnLinks, emptyList())
    } catch (_: Exception) { MatchDetails(emptyList(), match.espnLinks, emptyList()) }
}
@Composable
private fun LousicScoreApp(permissionGranted: Boolean, resumeVersion: Int) {
    val context = LocalContext.current
    val logoLoader = remember(context) { logoImageLoader(context) }
    val uiScope = rememberCoroutineScope()
    val hasOverlay = permissionGranted
    var matches by remember { mutableStateOf<List<LiveMatch>>(emptyList()) }
    var providerCompetitions by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var providerCompetitionLogos by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var competitionsLoading by remember { mutableStateOf(false) }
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
    var lastSuccessfulRefreshAt by remember { mutableStateOf(0L) }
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
        val result = try { loadLiveMatches(selectedDateKey) } catch (_: Exception) { null }
        if (result != null) {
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
            lastSuccessfulRefreshAt = System.currentTimeMillis()
            // Resolve missing crests from the free, cached logo feed. This request goes
            // through Appwrite only; the Android app never calls third-party logo APIs.
            // Static SVG catalogue fallback: no additional API request, no API key,
            // and no dependency on the failing Appwrite/ESPN logo lookup.
            val logoEnriched = result.map { match ->
                match.copy(
                    homeLogo = match.homeLogo.ifBlank { staticTeamLogo(match.home, context) },
                    awayLogo = match.awayLogo.ifBlank { staticTeamLogo(match.away, context) },
                    leagueLogo = match.leagueLogo.ifBlank { staticLeagueLogo(match.league) }
                )
            }
            matches = logoEnriched
            val discoveredLogos = logoEnriched.filter { it.leagueLogo.startsWith("https://") || it.leagueLogo.startsWith("http://") }.associate { it.league to it.leagueLogo }
            if (discoveredLogos.isNotEmpty()) providerCompetitionLogos = providerCompetitionLogos + discoveredLogos
            if (changed != null) {
                goalMatch = changed.id
                uiScope.launch {
                    delay(1100)
                    if (goalMatch == changed.id) goalMatch = null
                }
            }
            error = null
        } else {
            // Never keep stale matches marked LIVE when ESPN cannot refresh.
            // Preserve scores, but remove the live state/clock until ESPN confirms it again.
            val lastUpdated = if (lastSuccessfulRefreshAt > 0L)
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSuccessfulRefreshAt))
            else "—"
            matches = matches.map { match ->
                if (match.state == "in" || match.state == "break") match.copy(
                    detail = "Last updated $lastUpdated",
                    state = "unknown"
                ) else match
            }
            error = if (matches.isEmpty())
                "Could not connect to ESPN. Check your internet and try again."
            else "ESPN connection interrupted • live status paused until the next update"
        }
        loading = false
        refreshing = false
    }

    LaunchedEffect(Unit) {
        competitionsLoading = true
        providerCompetitions = withContext(Dispatchers.IO) { try { val root = fetchLousicFeed("competitions"); val rows = root.optJSONObject("data")?.optJSONArray("competitions") ?: org.json.JSONArray(); (0 until rows.length()).mapNotNull { i -> rows.optJSONObject(i)?.let { row -> val id = row.optString("id"); val name = row.optString("name"); val logo = row.optString("logo").ifBlank { row.optString("logo_url").ifBlank { row.optString("icon").ifBlank { staticLeagueLogo(name, id) } } }; if (id.isNotBlank() && name.isNotBlank()) { if (logo.startsWith("https://") || logo.startsWith("http://")) providerCompetitionLogos = providerCompetitionLogos + (name to logo); id to name } else null } }.sortedBy { it.second } } catch (_: Exception) { emptyList() } }
        competitionsLoading = false
        while (true) {
            refresh()
            delay(7_000)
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
        try {
            calendarDayMatches = loadLiveMatches(dateKey)
        } catch (_: Exception) {
            calendarDayError = "Football fixtures could not be loaded. Check your connection and retry."
        }
        calendarDayLoading = false
    }

    suspend fun loadMonthMarkers(month: Calendar) {
        // The current backend exposes daily feeds, not a month-range endpoint.
        // Avoid dozens of upstream calls just to draw calendar markers.
        calendarLoading = false
        calendarMatchDates = emptySet()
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
            "HOT" -> match.state in setOf("in", "break", "pre", "post")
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
                            Text(if (refreshing) "UPDATING SCORES…" else "MATCHES BY COMPETITION", Modifier.weight(1f), color = InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text("15 SEC", color = InkMuted, fontSize = 8.sp)
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("ALL", "HOT", "LIVE", "UPCOMING", "FINISHED", "POSTPONED", "CANCELLED", "SUSPENDED", "DELAYED", "OTHER", "PINNED").forEach { option ->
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
                                    Text("Loading football fixtures…", Modifier.padding(start = 10.dp), color = InkMuted, fontSize = 11.sp)
                                }
                            } else {
                                val sections = listOf(
                                    "LIVE NOW" to visible.filter { it.state == "in" || it.state == "break" }
                                        .sortedWith(compareBy<LiveMatch>({ if (it.state == "in") 0 else 1 }, { it.league }, { it.home })),
                                    "UPCOMING" to visible.filter { it.state == "pre" }
                                        .sortedWith(compareBy<LiveMatch>({ kickoffEpoch(it.kickoffUtc) }, { it.league }, { it.home })),
                                    "FINISHED" to visible.filter { it.state == "post" }
                                        .sortedWith(compareBy<LiveMatch>({ kickoffEpoch(it.kickoffUtc) }, { it.league }, { it.home })),
                                    "OTHER FIXTURES" to visible.filter { it.state !in setOf("in", "break", "pre", "post") }
                                        .sortedWith(compareBy<LiveMatch>({ kickoffEpoch(it.kickoffUtc) }, { it.league }, { it.home }))
                                )
                                sections.forEach { (sectionTitle, fixtures) ->
                                    if (fixtures.isNotEmpty()) {
                                        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(sectionTitle, Modifier.weight(1f), color = if (sectionTitle == "LIVE NOW") Mint else Electric,
                                                fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .9.sp)
                                            Text("${fixtures.size}", color = InkMuted, fontSize = 9.sp)
                                        }
                                        fixtures.forEach { match ->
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
                                }
                                if (visible.isEmpty()) Text(if (matches.isEmpty()) "No matches available for this date." else "No matches in this filter.", Modifier.fillMaxWidth().padding(30.dp), color = InkMuted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
                                    Text(if (calendarLoading) "Finding match dates…" else "Blue markers indicate available match dates.", color = InkMuted, fontSize = 9.sp, modifier = Modifier.padding(top = 5.dp))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(formatLocalDate(parseLocalDateKey(selectedDateKey) ?: Date(), "EEEE, d MMMM"), Modifier.weight(1f), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("LIVE DATA", color = InkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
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
                                if (visible.isEmpty()) Text("No matching fixtures found.", Modifier.fillMaxWidth().padding(24.dp), color = InkMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    "LEAGUES" -> {
                        Column(Modifier.fillMaxSize().padding(16.dp)) {
                            Text("COMPETITIONS", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Text("Leagues", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Text(if (competitionsLoading) "Loading ESPN competitions…" else "Competitions supplied by ESPN.", color = InkMuted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                (providerCompetitions.ifEmpty { competitions }).forEach { (code, name) ->
                                    Row(Modifier.fillMaxWidth().clickable {
                                        activeTab = "MATCHES"
                                        filter = "ALL"
                                        query = name
                                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        val logo = providerCompetitionLogos[name].orEmpty().ifBlank { staticLeagueLogo(name, code) }
                                        if (logo.isNotBlank()) {
                                            AsyncImage(model = logo, imageLoader = logoLoader, contentDescription = "$name logo",
                                                modifier = Modifier.size(32.dp), contentScale = ContentScale.Fit)
                                        } else {
                                            Box(Modifier.size(32.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) { Text("◈", color = Electric) }
                                        }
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
                    delay(7_000)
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
                            Text("PROVIDER LINKS", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
    val context = LocalContext.current
    val loader = remember(context) { logoImageLoader(context) }
    val resolvedLogo = logoUrl.ifBlank { staticTeamLogo(name, context) }
    Box(Modifier.size(size.dp).background(tint.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
        if (resolvedLogo.isNotBlank()) {
            AsyncImage(model = resolvedLogo, imageLoader = loader, contentDescription = "$name crest",
                modifier = Modifier.fillMaxSize().padding(2.dp), contentScale = ContentScale.Fit)
        } else {
            Text(name.take(1).uppercase(), color = tint, fontWeight = FontWeight.Black, fontSize = (size / 2.5).sp)
        }
    }
}
