package com.livescoreisland.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ScoreAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("lousic_scores", Context.MODE_PRIVATE)
        val followed = prefs.getStringSet("followed_teams", emptySet())?.toSet().orEmpty()
        if (followed.isEmpty() || !NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return Result.success()
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard").openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 9000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "LousicLivescore/1.3")
            }
            val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val events = root.optJSONArray("events") ?: JSONArray()
            val old = JSONArray(prefs.getString("cached_matches", "[]") ?: "[]")
            val oldScores = HashMap<String, String>()
            val oldItems = HashMap<String, JSONObject>()
            for (i in 0 until old.length()) {
                val item = old.optJSONObject(i) ?: continue
                oldScores[item.optString("id")] = item.optString("homeScore") + "-" + item.optString("awayScore")
                oldItems[item.optString("id")] = item
            }
            val fresh = JSONArray()
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Followed team score alerts", NotificationManager.IMPORTANCE_DEFAULT)
            )
            for (i in 0 until events.length()) {
                val event = events.optJSONObject(i) ?: continue
                val id = event.optString("id")
                val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                val competitors = competition.optJSONArray("competitors") ?: continue
                var home = ""; var away = ""; var homeScore = ""; var awayScore = ""
                for (j in 0 until competitors.length()) {
                    val teamItem = competitors.optJSONObject(j) ?: continue
                    val name = teamItem.optJSONObject("team")?.optString("displayName").orEmpty()
                    if (teamItem.optString("homeAway") == "home") {
                        home = name; homeScore = teamItem.optString("score")
                    } else {
                        away = name; awayScore = teamItem.optString("score")
                    }
                }
                if (home.isBlank() || away.isBlank()) continue
                val status = competition.optJSONObject("status")?.optJSONObject("type")
                val scoreKey = "$homeScore-$awayScore"
                fresh.put(JSONObject().apply {
                    put("id", id); put("league", "all"); put("home", home); put("away", away)
                    put("homeLogo", oldItems[id]?.optString("homeLogo").orEmpty()); put("awayLogo", oldItems[id]?.optString("awayLogo").orEmpty()); put("homeScore", homeScore)
                    put("awayScore", awayScore); put("detail", status?.optString("shortDetail").orEmpty())
                    put("state", status?.optString("state").orEmpty())
                })
                val isFollowed = followed.any { it.equals(home, true) || it.equals(away, true) }
                val previous = oldScores[id]
                if (isFollowed && previous != null && previous != scoreKey) {
                    val score = "$home $homeScore - $awayScore $away"
                    val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_media_play)
                        .setContentTitle("Followed team score update")
                        .setContentText(score)
                        .setStyle(NotificationCompat.BigTextStyle().bigText("$score • ${status?.optString("shortDetail").orEmpty()}"))
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .setAutoCancel(true)
                        .build()
                    manager.notify(id.hashCode(), notification)
                }
            }
            if (fresh.length() > 0) prefs.edit().putString("cached_matches", fresh.toString()).apply()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        } finally {
            connection?.disconnect()
        }
    }

    companion object { const val CHANNEL = "lousic_followed_team_scores" }
}
