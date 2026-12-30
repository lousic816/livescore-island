package com.livescoreisland.app

import org.json.JSONObject

internal data class EspnClockSnapshot(
    val state: String,
    val label: String,
    val minute: String?,
    val completed: Boolean,
    val stale: Boolean = false
)

/**
 * Converts ESPN's status object only. Kickoff time and device wall clock are
 * deliberately not inputs to match-minute calculation.
 */
internal object EspnMatchClock {
    private val validDetail = Regex("^(\\d{1,3})(?:\\+(\\d{1,2}))?['′]?$")
    private val addedDisplayClock = Regex("^(\\d{1,3})['′]\\s*\\+\\s*(\\d{1,2})['′]?$")
    private val displayClock = Regex("^(\\d{1,3}):(\\d{2})$")

    fun parse(status: JSONObject, eventCompleted: Boolean = false, nowMillis: Long = System.currentTimeMillis()): EspnClockSnapshot {
        val type = status.optJSONObject("type") ?: JSONObject()
        val rawState = type.optString("state", status.optString("status_state"))
            .trim().lowercase()
        val name = type.optString("name", status.optString("status_name")).trim().lowercase()
        val detail = type.optString("shortDetail").ifBlank {
            type.optString("detail").ifBlank {
                status.optString("short_detail").ifBlank { status.optString("detail") }
            }
        }.trim()
        val completed = eventCompleted || type.optBoolean("completed", false) ||
            status.optBoolean("completed", false) || status.optBoolean("is_completed", false) ||
            rawState == "post" || name.contains("final") || name.contains("after_extra_time") ||
            name.contains("after_penalties")

        // ESPN can use a terminal machine state for non-play outcomes too.
        val nonPlay = when {
            name.contains("postpon") || detail.contains("postpon", true) || rawState.contains("postpon") -> "postponed"
            name.contains("cancel") || detail.contains("cancel", true) || rawState.contains("cancel") -> "cancelled"
            name.contains("suspend") || detail.contains("suspend", true) || rawState.contains("suspend") -> "suspended"
            name.contains("abandon") || detail.contains("abandon", true) || rawState.contains("abandon") -> "abandoned"
            name.contains("delay") || detail.contains("delay", true) || rawState.contains("delay") -> "delayed"
            else -> null
        }
        if (nonPlay != null) return EspnClockSnapshot(nonPlay, nonPlay.uppercase(), null, false)
        if (completed) return EspnClockSnapshot("post", "FT", null, true)

        // A provider LIVE flag cannot start a match before its ESPN kickoff timestamp.
        val startTime = status.optString("start_time").ifBlank { status.optString("date") }
        val kickoffMillis = try { java.time.Instant.parse(startTime).toEpochMilli() } catch (_: Exception) { Long.MAX_VALUE }
        if (kickoffMillis != Long.MAX_VALUE && kickoffMillis > nowMillis) {
            return EspnClockSnapshot("pre", "SCHEDULED", null, false)
        }

        if (rawState in setOf("halftime", "half_time", "break") ||
            name.contains("halftime") || name.contains("half-time") || detail.equals("HT", true)) {
            return EspnClockSnapshot("break", "HALF-TIME", null, false)
        }
        if (rawState in setOf("pre", "scheduled", "not_started")) {
            return EspnClockSnapshot("pre", "SCHEDULED", null, false)
        }
        if (rawState !in setOf("in", "live", "in_progress")) {
            return EspnClockSnapshot("unknown", "STATUS UNAVAILABLE", null, false)
        }

        val minute = minuteFromProvider(detail, status.optString("displayClock")
            .ifBlank { status.optString("display_clock") })
        val label = when {
            name.contains("penalt") || detail.contains("penalt", true) -> "PENALTIES"
            minute != null -> minute
            else -> "LIVE"
        }
        return EspnClockSnapshot("in", label, minute, false)
    }

    fun failed(lastUpdatedTime: String): EspnClockSnapshot =
        EspnClockSnapshot("unknown", "Last updated $lastUpdatedTime", null, false, stale = true)

    private fun minuteFromProvider(detail: String, clock: String): String? {
        val candidate = detail.trim().removeSuffix("’")
        val valid = validDetail.matchEntire(candidate)
        if (valid != null) {
            val base = valid.groupValues[1]
            val added = valid.groupValues[2]
            return if (added.isNotEmpty()) "$base+$added′" else "$base′"
        }
        // ESPN displayClock is the provider's match clock, not elapsed time since kickoff.
        val addedClock = addedDisplayClock.matchEntire(clock.trim())
        if (addedClock != null) return "${addedClock.groupValues[1]}+${addedClock.groupValues[2]}′"
        val parsed = displayClock.matchEntire(clock.trim()) ?: return null
        val inPeriod = parsed.groupValues[1].toIntOrNull() ?: return null
        val seconds = parsed.groupValues[2].toIntOrNull() ?: return null
        if (seconds !in 0..59) return null
        // ESPN's displayClock is already the match clock (e.g. 90:00),
        // not a per-half clock. Never add kickoff/period offsets to it.
        return "${inPeriod}′"
    }
}
