package com.androtask.app

import com.androtask.app.model.Experience
import com.androtask.app.model.PersonalInfo
import com.androtask.app.model.Resume
import com.androtask.app.model.Validation
import com.androtask.app.model.placeholders
import com.androtask.app.model.problems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationTest {
    @Test fun emails() {
        assertTrue(Validation.isValidEmail("jane.doe@example.com"))
        assertTrue(Validation.isValidEmail(" a+b@sub.example.co.uk "))
        assertFalse(Validation.isValidEmail("not-an-email"))
        assertFalse(Validation.isValidEmail("jane@example"))
        assertFalse(Validation.isValidEmail("jane doe@example.com"))
        assertNull(Validation.emailError(""))
    }

    @Test fun phones() {
        assertTrue(Validation.isValidPhone("5551234567"))
        assertTrue(Validation.isValidPhone("+1 (555) 123-4567"))
        assertTrue(Validation.isValidPhone("+44 20 7946 0958"))
        assertFalse(Validation.isValidPhone("abc"))
        assertFalse(Validation.isValidPhone("12345"))
        assertFalse(Validation.isValidPhone("555-CALL-NOW"))
    }

    @Test fun urls() {
        assertTrue(Validation.isValidUrl("linkedin.com/in/janedoe"))
        assertTrue(Validation.isValidUrl("https://janedoe.dev"))
        assertTrue(Validation.isValidUrl("github.com/jane/tracker"))
        assertFalse(Validation.isValidUrl("hello"))
        assertFalse(Validation.isValidUrl("my website"))
    }

    @Test fun dates() {
        assertEquals(2020 * 12, Validation.parseMonthYear("2020"))
        assertEquals(2022 * 12, Validation.parseMonthYear("Jan 2022"))
        assertEquals(2022 * 12 + 2, Validation.parseMonthYear("March 2022"))
        assertEquals(2022 * 12 + 2, Validation.parseMonthYear("03/2022"))
        assertEquals(2022 * 12 + 2, Validation.parseMonthYear("2022-03"))
        assertNull(Validation.parseMonthYear("Present"))

        assertNotNull(Validation.dateRangeError("2020", "2016"))
        assertNotNull(Validation.dateRangeError("Jun 2022", "Jan 2022"))
        assertNull(Validation.dateRangeError("2020", "2024"))
        assertNull(Validation.dateRangeError("Mar 2020", "2020")) // year-only end covers the year
        assertNull(Validation.dateRangeError("2020", "Present"))
        assertNull(Validation.dateRangeError("", "2016"))
    }

    @Test fun pickerFormatRoundTrips() {
        assertEquals("Mar 2024", Validation.formatMonthYear(2024, 2))
        for (m in 0..11) assertEquals(2024 * 12 + m, Validation.parseMonthYear(Validation.formatMonthYear(2024, m)))
    }

    @Test fun placeholdersAreFound() {
        val r = Resume(summary = "Developer with [X] years. Skilled in [languages] and [X].")
        assertEquals(listOf("[X]", "[languages]"), r.placeholders())
        assertTrue(Resume(summary = "No placeholders here.").placeholders().isEmpty())
    }

    @Test fun invalidContactDoesNotScoreAndIsReported() {
        val good = Resume(personal = PersonalInfo(email = "a@b.com", phone = "5551234567"))
        val bad = Resume(personal = PersonalInfo(email = "not-an-email", phone = "abc"))
        assertEquals(15, good.completeness())
        assertEquals(0, bad.completeness())
        assertTrue("Check your email address" in bad.suggestions())
        assertTrue("Check your phone number" in bad.suggestions())
    }

    @Test fun badDatesAreReported() {
        val r = Resume(experience = listOf(Experience(role = "Dev", startDate = "2020", endDate = "2016")))
        assertEquals(listOf("Fix the dates for Dev"), r.problems())
        val current = Resume(experience = listOf(Experience(role = "Dev", startDate = "2020", endDate = "2016", current = true)))
        assertTrue(current.problems().isEmpty())
    }

    @Test fun everyMissingScoreHasATip() {
        // Same shape as the resume that showed 95% with no tip during QA.
        val r = SampleData.resume().copy(projects = emptyList(), certifications = emptyList(), languages = emptyList())
        if (r.completeness() < 100) assertTrue(r.suggestions().isNotEmpty())
    }
}
