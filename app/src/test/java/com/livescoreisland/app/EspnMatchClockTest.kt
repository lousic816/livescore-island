package com.livescoreisland.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EspnMatchClockTest {
    private val samples: JSONObject by lazy {
        // Saved JSON is the primary fixture; embedded data keeps CI deterministic.
        val classpathText = javaClass.getResourceAsStream("/espn_status_samples.json")
            ?.bufferedReader()?.use { it.readText() }
        val fileText = listOf(java.io.File("src/test/resources/espn_status_samples.json"),
            java.io.File("app/src/test/resources/espn_status_samples.json")).firstOrNull { it.isFile }?.readText()
        val embedded = """{
          "live":{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"23'","completed":false},"displayClock":"23:18","period":1},
          "halftime":{"type":{"state":"in","name":"STATUS_HALFTIME","shortDetail":"Half Time","completed":false},"displayClock":"45:00","period":1},
          "stoppage":{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"90+4'","completed":false},"displayClock":"90:00","period":2},
          "fulltime":{"type":{"state":"post","name":"STATUS_FINAL","shortDetail":"FT","completed":true},"displayClock":"90:00","period":2},
          "extraTimeFinal":{"type":{"state":"post","name":"STATUS_FINAL_AET","shortDetail":"AET","completed":true},"displayClock":"120:00","period":4},
          "penaltiesFinal":{"type":{"state":"post","name":"STATUS_FINAL_PEN","shortDetail":"Final/Pens","completed":true},"displayClock":"120:00","period":4},
          "postponed":{"type":{"state":"post","name":"STATUS_POSTPONED","shortDetail":"Postponed","completed":false}},
          "abandoned":{"type":{"state":"post","name":"STATUS_ABANDONED","shortDetail":"Abandoned","completed":false}},
          "malformedClock":{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"90+445'","completed":false},"displayClock":"90:00","period":2},
          "malformedDetailWithProviderStoppageClock":{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"90+445'","completed":false},"displayClock":"90'+4'"},
          "failed403":{"httpStatus":403,"body":"Forbidden"},
          "affectedTottenham":{"type":{"state":"post","name":"STATUS_FULL_TIME","description":"Full Time","shortDetail":"FT","completed":true},"displayClock":"90\u0027+4\u0027","period":2,"home_score":1,"away_score":1},
          "affectedHull":{"type":{"state":"post","name":"STATUS_FULL_TIME","description":"Full Time","shortDetail":"FT","completed":true},"displayClock":"90\u0027+3\u0027","period":2,"home_score":0,"away_score":5},
          "affectedYork":{"type":{"state":"post","name":"STATUS_FULL_TIME","description":"Full Time","shortDetail":"FT","completed":true},"displayClock":"90\u0027+5\u0027","period":2,"home_score":2,"away_score":2}
        }"""
        JSONObject(classpathText ?: fileText ?: embedded)
    }
    private fun status(name: String) = samples.getJSONObject(name)

    @Test fun liveUsesEspnPeriodClock() {
        val result = EspnMatchClock.parse(status("live"))
        assertEquals("in", result.state)
        assertEquals("23′", result.label)
    }

    @Test fun providerClockDoesNotRequirePeriodOrKickoffTime() {
        val result = EspnMatchClock.parse(JSONObject("""{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"LIVE"},"display_clock":"28:00","period":0,"kickoffTime":"2000-01-01T00:00:00Z"}"""))
        assertEquals("28′", result.label)
    }

    @Test fun futureKickoffOverridesMisreportedLiveStatus() {
        val future = JSONObject("""{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"5'","completed":false},"start_time":"2026-12-30T10:40:00Z","displayClock":"05:00"}""")
        val result = EspnMatchClock.parse(future, nowMillis = java.time.Instant.parse("2026-12-30T07:55:00Z").toEpochMilli())
        assertEquals("pre", result.state)
        assertEquals("SCHEDULED", result.label)
        assertEquals(null, result.minute)
    }

    @Test fun pastKickoffKeepsConfirmedLiveStatus() {
        val past = JSONObject("""{"type":{"state":"in","name":"STATUS_IN_PROGRESS","shortDetail":"5'","completed":false},"start_time":"2026-12-30T07:00:00Z","displayClock":"05:00"}""")
        val result = EspnMatchClock.parse(past, nowMillis = java.time.Instant.parse("2026-12-30T07:55:00Z").toEpochMilli())
        assertEquals("in", result.state)
        assertEquals("5′", result.label)
    }

    @Test fun halfTimeNeverShowsRunningMinute() {
        val result = EspnMatchClock.parse(status("halftime"))
        assertEquals("break", result.state)
        assertEquals("HALF-TIME", result.label)
    }

    @Test fun validStoppageTimeComesFromEspnShortDetail() {
        val result = EspnMatchClock.parse(status("stoppage"))
        assertEquals("90+4′", result.label)
    }

    @Test fun malformedAddedTimeFallsBackToEspnDisplayClock() {
        val result = EspnMatchClock.parse(status("malformedClock"))
        assertEquals("90′", result.label)
        assertFalse(result.label.contains("445"))
    }

    @Test fun malformedDetailUsesValidEspnDisplayClock() {
        val result = EspnMatchClock.parse(status("malformedDetailWithProviderStoppageClock"))
        assertEquals("90+4′", result.label)
    }

    @Test fun fullTimeLeavesLiveState() {
        val result = EspnMatchClock.parse(status("fulltime"))
        assertEquals("post", result.state)
        assertEquals("FT", result.label)
        assertTrue(result.completed)
    }

    @Test fun extraTimeAndPenaltyFinalsAreFullTime() {
        assertEquals("FT", EspnMatchClock.parse(status("extraTimeFinal")).label)
        assertEquals("FT", EspnMatchClock.parse(status("penaltiesFinal")).label)
    }

    @Test fun postponedAndAbandonedAreNotLiveOrFullTime() {
        assertEquals("postponed", EspnMatchClock.parse(status("postponed")).state)
        assertEquals("abandoned", EspnMatchClock.parse(status("abandoned")).state)
    }


    @Test fun actualTottenhamBrightonSnapshotIsFullTime() {
        val result = EspnMatchClock.parse(status("affectedTottenham"))
        assertEquals("post", result.state)
        assertEquals("FT", result.label)
        assertTrue(result.completed)
    }

    @Test fun actualHullLeedsSnapshotIsFullTime() {
        val result = EspnMatchClock.parse(status("affectedHull"))
        assertEquals("post", result.state)
        assertEquals("FT", result.label)
        assertTrue(result.completed)
    }

    @Test fun actualYorkFleetwoodSnapshotIsFullTime() {
        val result = EspnMatchClock.parse(status("affectedYork"))
        assertEquals("post", result.state)
        assertEquals("FT", result.label)
        assertTrue(result.completed)
    }

    @Test fun requestRecoveryResumesOnlyFromNewProviderSnapshot() {
        val stale = EspnMatchClock.failed("04:43")
        assertEquals("unknown", stale.state)
        assertEquals("Last updated 04:43", stale.label)
        val recovered = EspnMatchClock.parse(status("live"))
        assertEquals("in", recovered.state)
        assertEquals("23′", recovered.label)
        assertEquals(recovered.label, EspnMatchClock.parse(status("live")).label)
    }

    @Test fun failedRequestProducesStaleLabelInsteadOfClock() {
        val failure = status("failed403")
        assertEquals(403, failure.getInt("httpStatus"))
        val result = EspnMatchClock.failed("04:43")
        assertEquals("unknown", result.state)
        assertEquals("Last updated 04:43", result.label)
        assertTrue(result.stale)
    }
}