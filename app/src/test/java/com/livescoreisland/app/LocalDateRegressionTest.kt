package com.livescoreisland.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class LocalDateRegressionTest {
    @Test
    fun labelsUseBlantyreLocalDayAcrossUtcMidnight() {
        val previousZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Blantyre"))
            val utc = TimeZone.getTimeZone("UTC")
            fun instant(value: String) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX", Locale.US)
                .apply { timeZone = utc }.parse(value)!!

            val localToday = instant("2026-12-29T22:30:00Z")
            val localYesterday = instant("2026-12-29T21:30:00Z")
            val localTomorrow = instant("2026-12-30T22:30:00Z")

            assertEquals("20261230", localDateKey(localToday))
            assertEquals("Today", dateStripLabel(localToday, localToday))
            assertEquals("Yesterday", dateStripLabel(localYesterday, localToday))
            assertEquals("Tomorrow", dateStripLabel(localTomorrow, localToday))
        } finally {
            TimeZone.setDefault(previousZone)
        }
    }

    @Test
    fun parsingDateKeyKeepsTheDeviceLocalCalendarDay() {
        val previousZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Blantyre"))
            val parsed = parseLocalDateKey("20261229")!!
            assertEquals("20261229", localDateKey(parsed))
        } finally {
            TimeZone.setDefault(previousZone)
        }
    }
}
