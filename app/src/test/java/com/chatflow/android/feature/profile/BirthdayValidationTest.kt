package com.chatflow.android.feature.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class BirthdayValidationTest {
    @Test fun permitsTodayAndPastDatesButRejectsFutureDates() {
        val zone = TimeZone.getTimeZone("UTC")
        val today = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.OCTOBER, 31) }.timeInMillis
        val yesterday = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.OCTOBER, 30) }.timeInMillis
        val tomorrow = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.NOVEMBER, 1) }.timeInMillis
        assertTrue(isBirthdaySelectable(today, today + 12 * 60 * 60 * 1000))
        assertTrue(isBirthdaySelectable(yesterday, today))
        assertFalse(isBirthdaySelectable(tomorrow, today))
    }
}
