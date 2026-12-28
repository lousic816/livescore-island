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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243C)
private val Panel2 = Color(0xFF172F4C)
private val Electric = Color(0xFF328BFF)
private val Mint = Color(0xFF42D9A0)
private val InkMuted = Color(0xFF9BB0C8)

private data class DemoMatch(
    val id: String, val league: String, val home: String, val away: String,
    val homeScore: Int, val awayScore: Int, val minute: String, val state: String,
    val homeColor: Color, val awayColor: Color,
    val events: List<String> = emptyList()
)

class ComposeMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 20, 38)
        window.navigationBarColor = android.graphics.Color.rgb(7, 20, 38)
        setContent { LousicScoreApp() }
    }
}

@Composable
private fun LousicScoreApp() {
    val context = LocalContext.current
    var hasOverlay by remember { mutableStateOf(Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)) }
    var selected by remember { mutableStateOf("m1") }
    var expanded by remember { mutableStateOf(false) }
    var goalFlash by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(setOf<String>()) }
    var filter by remember { mutableStateOf("ALL") }
    var matches by remember {
        mutableStateOf(
            listOf(
                DemoMatch("m1", "ENGLISH PREMIER LEAGUE", "Arsenal", "Chelsea", 2, 1, "67′", "LIVE", Color(0xFFE53935), Color(0xFF1565C0), listOf("Saka 14′", "Palmer 38′", "Havertz 61′")),
                DemoMatch("m2", "ENGLISH PREMIER LEAGUE", "Liverpool", "Tottenham", 1, 1, "52′", "LIVE", Color(0xFFC62828), Color(0xFFFFFFFF), listOf("Salah 22′", "Son 44′")),
                DemoMatch("m3", "SPANISH LALIGA", "Real Madrid", "Barcelona", 0, 0, "20:00", "UPCOMING", Color(0xFFFFFFFF), Color(0xFFB71C1C)),
                DemoMatch("m4", "GERMAN BUNDESLIGA", "Dortmund", "Bayern", 2, 3, "FT", "FINISHED", Color(0xFFFDD835), Color(0xFFC62828))
            )
        )
    }
    val active = matches.firstOrNull { it.id == selected } ?: matches.first()
    val scale by animateFloatAsState(if (goalFlash) 1.08f else 1f, spring(), label = "goalScale")

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Electric, background = Navy, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Box(Modifier.fillMaxSize().background(Navy)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("LOUSIC  /  FOOTBALL", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("Livescore", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    }
                    Surface(color = Color(0xFF123B38), shape = RoundedCornerShape(50)) {
                        Text("●  DEMO MODE", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (!hasOverlay) {
                    Card(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF18385B)),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Floating score permission", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("Allow Lousic Livescore to display your pinned match over other apps. You choose when a match appears.", color = InkMuted, fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                context.startActivity(intent)
                            }) { Text("Grant overlay permission") }
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("MATCH CENTRE", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("TODAY · DEMO FIXTURES", color = InkMuted, fontSize = 10.sp)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "LIVE", "UPCOMING", "FINISHED").forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(option, fontSize = 9.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Electric.copy(alpha = 0.22f),
                                selectedLabelColor = Color.White,
                                labelColor = InkMuted
                            )
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val visibleMatches = matches.filter { filter == "ALL" || it.state == filter }
                    val groups = visibleMatches.groupBy { it.league }
                    groups.forEach { (league, fixtures) ->
                        item(key = "league_$league") {
                            Row(Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(5.dp, 18.dp).background(Electric, RoundedCornerShape(4.dp)))
                                Text(league, Modifier.padding(start = 9.dp), color = InkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            }
                        }
                        items(fixtures, key = { it.id }) { match ->
                            MatchCard(
                                match = match, isPinned = match.id in pinned,
                                onSelect = { selected = match.id; expanded = true },
                                onPin = {
                                    selected = match.id
                                    if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context)) {
                                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                                        hasOverlay = false
                                    } else {
                                        pinned = pinned + match.id
                                        val intent = Intent(context, FloatingScoreService::class.java).apply {
                                            putExtra("event", match.id); putExtra("league", match.league)
                                            putExtra("home", match.home); putExtra("away", match.away)
                                            putExtra("score", "${match.homeScore} - ${match.awayScore}")
                                            putExtra("status", if (match.state == "LIVE") match.minute else match.state)
                                            putExtra("fake", true)
                                        }
                                        if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
                                    }
                                }
                            )
                        }
                    }
                }
                Surface(color = Color(0xFF0B1C30)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("MATCHES", color = Electric, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("PINNED ${pinned.size}", color = InkMuted, fontSize = 11.sp)
                        Spacer(Modifier.width(12.dp))
                        Text("FLOATING SCORES", color = InkMuted, fontSize = 11.sp)
                    }
                }
            }

            if (expanded) {
                Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { expanded = false }, contentAlignment = Alignment.BottomCenter) {
                    Card(
                        Modifier.fillMaxWidth().clickable(enabled = false) {}.padding(top = 80.dp),
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("MATCH CENTRE", color = Electric, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("✕", color = InkMuted, modifier = Modifier.clickable { expanded = false }.padding(8.dp))
                            }
                            Text(active.league, color = InkMuted, fontSize = 10.sp)
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                TeamBadge(active.home, active.homeColor)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    AnimatedContent(targetState = "${active.homeScore}  –  ${active.awayScore}", label = "score") {
                                        Text(it, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.scale(scale))
                                    }
                                    Text(active.minute, color = if (active.state == "LIVE") Mint else InkMuted, fontSize = 12.sp)
                                }
                                TeamBadge(active.away, active.awayColor)
                            }
                            Spacer(Modifier.height(18.dp))
                            Text("MATCH EVENTS", color = InkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            active.events.forEach { Text("•  $it", Modifier.padding(top = 7.dp), color = Color.White, fontSize = 13.sp) }
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        matches = matches.map { m ->
                                            if (m.id == active.id) m.copy(
                                                homeScore = m.homeScore + if (m.homeScore <= m.awayScore) 1 else 0,
                                                awayScore = m.awayScore + if (m.homeScore > m.awayScore) 1 else 0,
                                                minute = "68′",
                                                events = m.events + "GOAL! Demo scorer 68′"
                                            ) else m
                                        }
                                        goalFlash = true
                                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ goalFlash = false }, 900)
                                        if (active.id in pinned) {
                                            val updated = matches.first { it.id == active.id }
                                            val i = Intent(context, FloatingScoreService::class.java).apply {
                                                putExtra("event", updated.id); putExtra("league", updated.league)
                                                putExtra("home", updated.home); putExtra("away", updated.away)
                                                putExtra("score", "${updated.homeScore} - ${updated.awayScore}")
                                                putExtra("status", "GOAL! Demo scorer 68′")
                                                putExtra("fake", true); putExtra("simulate_goal", true)
                                            }
                                            if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(context, i) else context.startService(i)
                                        }
                                    }
                                ) { Text("⚽  Simulate goal") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchCard(match: DemoMatch, isPinned: Boolean, onSelect: () -> Unit, onPin: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable { onSelect() },
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(17.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(match.home, match.homeColor, 27)
                    Text(match.home, Modifier.padding(start = 9.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(match.homeScore.toString(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamBadge(match.away, match.awayColor, 27)
                    Text(match.away, Modifier.padding(start = 9.dp), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(match.awayScore.toString(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.padding(start = 14.dp), horizontalAlignment = Alignment.End) {
                Text(match.minute, color = if (match.state == "LIVE") Mint else InkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Button(onClick = onPin, contentPadding = PaddingValues(horizontal = 13.dp, vertical = 5.dp)) {
                    Text(if (isPinned) "Pinned" else "Pin", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TeamBadge(name: String, tint: Color, size: Int = 42) {
    Box(Modifier.size(size.dp).background(tint.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = if (tint == Color.White) Color(0xFF8CBFFF) else tint, fontWeight = FontWeight.Black, fontSize = (size / 2.5).sp)
    }
}
