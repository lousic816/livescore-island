package com.livescoreisland.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class LocalDateBehaviourTest {
    private fun instant(value: String): Date =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }.parse(value)!!

    private fun withTimeZone(id: String, block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(id))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun dateStripUsesDeviceLocalDayAcrossMidnight() = withTimeZone("Africa/Blantyre") {
        val beforeMidnight = instant("2026-12-29T21:59:59Z") // 23:59:59 CAT
        val afterMidnight = instant("2026-12-29T22:00:00Z")  // 00:00:00 CAT

        assertEquals("20261229", localDateKey(beforeMidnight))
        assertEquals("20261230", localDateKey(afterMidnight))
        assertEquals("Yesterday", dateStripLabel(beforeMidnight, afterMidnight))
        assertEquals("Today", dateStripLabel(afterMidnight, afterMidnight))
    }

    @Test
    fun dateStripRollsOverNewYearInDeviceTimeZone() = withTimeZone("Africa/Blantyre") {
        val beforeNewYear = instant("2026-12-31T21:59:59Z") // 31 Dec, 23:59:59 CAT
        val newYear = instant("2026-12-31T22:00:00Z")       // 1 Jan, 00:00:00 CAT

        assertEquals("20261231", localDateKey(beforeNewYear))
        assertEquals("20270101", localDateKey(newYear))
        assertEquals("Yesterday", dateStripLabel(beforeNewYear, newYear))
        assertEquals("Today", dateStripLabel(newYear, newYear))
    }

    @Test
    fun changingDeviceTimeZoneChangesDisplayedCalendarDateNotUtcInstant() =
        withTimeZone("America/Los_Angeles") {
            val kickoffUtc = instant("2026-12-30T01:00:00Z")
            assertEquals("20261229", localDateKey(kickoffUtc))
        }

    @Test
    fun midnightRefreshMovesTodaySelectionButPreservesManuallySelectedDate() {
        assertEquals(
            "20261230",
            selectedDateAfterDayChange("20261229", "20261229", "20261230")
        )
        assertEquals(
            "20261215",
            selectedDateAfterDayChange("20261215", "20261229", "20261230")
        )
    }

    @Test
    fun allKnownEspnMatchStatesRemainDistinct() {
        assertEquals("pre", normalizeEspnMatchState("pre", "Scheduled", "STATUS_SCHEDULED"))
        assertEquals("in", normalizeEspnMatchState("in", "1st Half", "STATUS_IN_PROGRESS"))
        assertEquals("break", normalizeEspnMatchState("in", "Half-Time", "STATUS_HALFTIME"))
        assertEquals("post", normalizeEspnMatchState("post", "FT", "STATUS_FINAL", true))
        assertEquals("postponed", normalizeEspnMatchState("pre", "Postponed", "STATUS_POSTPONED"))
        assertEquals("cancelled", normalizeEspnMatchState("pre", "Cancelled", "STATUS_CANCELED"))
        assertEquals("suspended", normalizeEspnMatchState("in", "Suspended", "STATUS_SUSPENDED"))
        assertEquals("abandoned", normalizeEspnMatchState("post", "Abandoned", "STATUS_ABANDONED"))
        assertEquals("delayed", normalizeEspnMatchState("pre", "Delayed", "STATUS_DELAYED"))
        assertEquals("unknown", normalizeEspnMatchState("", "", ""))
    }

    @Test
    fun terminalEspnStatusOverridesStaleLiveClock() {
        assertEquals("post", normalizeEspnMatchState("in", "90+16'", "STATUS_FINAL", true))
        assertEquals("post", normalizeEspnMatchState("in", "90+16'", "STATUS_FINAL"))
        assertEquals("post", normalizeEspnMatchState("in", "Full Time", "STATUS_IN_PROGRESS"))
    }

    @Test
    fun providerFinishedVariantsOverrideLiveState() {
        listOf("finished", "completed", "ended", "closed", "after_extra_time", "after_penalties", "final")
            .forEach { status ->
                assertEquals("post", normalizeProviderMatchState(status, "90+16'"))
            }
        assertEquals("post", normalizeProviderMatchState("in_progress", "90+16'", true))
        assertEquals("in", normalizeProviderMatchState("in_progress", "90+16'"))
        assertEquals("break", normalizeProviderMatchState("halftime", "HALF-TIME"))
    }

    @Test
    fun futureKickoffCannotBeClassifiedAsLive() {
        val now = java.time.Instant.parse("2026-12-30T05:55:00Z").toEpochMilli()
        assertEquals(
            "pre",
            normalizeProviderMatchState(
                "in_progress", "5'", false,
                "2026-12-30T08:40:00Z", now
            )
        )
        assertEquals(
            "in",
            normalizeProviderMatchState(
                "in_progress", "5'", false,
                "2026-12-30T05:40:00Z", now
            )
        )
        assertEquals(
            "post",
            normalizeProviderMatchState(
                "finished", "FT", true,
                "2026-12-30T08:40:00Z", now
            )
        )
    }

    @Test
    fun dateKeyParsingRoundTripsAtLocalMidnight() = withTimeZone("Africa/Blantyre") {
        val parsed = parseLocalDateKey("20270101")!!
        assertEquals("20270101", localDateKey(parsed))
    }
}
