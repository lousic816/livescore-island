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
            val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val query = "feed=daily&date=" + java.net.URLEncoder.encode(date, "UTF-8")
            val execution = JSONObject()
                .put("body", "")
                .put("async", false)
                .put("path", "/?$query")
                .put("method", "GET")
                .put("headers", JSONObject().put("content-type", "application/json"))
            connection = (URL("https://cloud.appwrite.io/v1/functions/lousic-live-scores/executions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 7000
                readTimeout = 16000
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("X-Appwrite-Project", "6b327cb4003d4b559d21")
            }
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(execution.toString()) }
            val httpStatus = connection.responseCode
            val envelopeText = (if (httpStatus in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (httpStatus !in 200..299) throw IllegalStateException("Football backend HTTP $httpStatus")
            val envelope = JSONObject(envelopeText)
            val providerStatus = envelope.optInt("responseStatusCode", 200)
            val responseBody = envelope.optString("responseBody")
            if (providerStatus !in 200..299 || responseBody.isBlank()) throw IllegalStateException("Football feed HTTP $providerStatus")
            val root = JSONObject(responseBody)
            val summaries = root.optJSONObject("data")?.optJSONArray("summaries") ?: JSONArray()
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
            for (i in 0 until summaries.length()) {
                val summary = summaries.optJSONObject(i) ?: continue
                val event = summary.optJSONObject("sport_event") ?: continue
                val id = event.optString("id")
                val competitors = event.optJSONArray("competitors") ?: continue
                val status = summary.optJSONObject("sport_event_status") ?: JSONObject()
                var home = ""; var away = ""
                for (j in 0 until competitors.length()) {
                    val team = competitors.optJSONObject(j) ?: continue
                    when (team.optString("qualifier")) {
                        "home" -> home = team.optString("name")
                        "away" -> away = team.optString("name")
                    }
                }
                if (id.isBlank() || home.isBlank() || away.isBlank()) continue
                val homeScore = status.optInt("home_score", 0).toString()
                val awayScore = status.optInt("away_score", 0).toString()
                val detail = status.optString("detail").ifBlank { status.optString("status") }
                val state = status.optString("status")
                val scoreKey = "$homeScore-$awayScore"
                fresh.put(JSONObject().apply {
                    put("id", id); put("league", "all"); put("home", home); put("away", away)
                    put("homeLogo", oldItems[id]?.optString("homeLogo").orEmpty())
                    put("awayLogo", oldItems[id]?.optString("awayLogo").orEmpty())
                    put("homeScore", homeScore); put("awayScore", awayScore)
                    put("detail", detail); put("state", state)
                })
                val isFollowed = followed.any { it.equals(home, true) || it.equals(away, true) }
                val previous = oldScores[id]
                if (isFollowed && previous != null && previous != scoreKey) {
                    val score = "$home $homeScore - $awayScore $away"
                    val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_media_play)
                        .setContentTitle("Followed team score update")
                        .setContentText(score)
                        .setStyle(NotificationCompat.BigTextStyle().bigText("$score • $detail"))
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
