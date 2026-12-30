package com.livescoreisland.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EspnMatchClockTest {
    private val samples: JSONObject by lazy {
        val classpathText = javaClass.getResourceAsStream("/espn_status_samples.json")
            ?.bufferedReader()?.use { it.readText() }
        val fileText = listOf(
            java.io.File("src/test/resources/espn_status_samples.json"),
            java.io.File("app/src/test/resources/espn_status_samples.json")
        ).firstOrNull { it.isFile }?.readText()
        JSONObject(classpathText ?: fileText
            ?: throw IllegalStateException("Saved ESPN sample responses were not found"))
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

    @Test fun failedRequestProducesStaleLabelInsteadOfClock() {
        val failure = status("failed403")
        assertEquals(403, failure.getInt("httpStatus"))
        val result = EspnMatchClock.failed("04:43")
        assertEquals("unknown", result.state)
        assertEquals("Last updated 04:43", result.label)
        assertTrue(result.stale)
    }
}