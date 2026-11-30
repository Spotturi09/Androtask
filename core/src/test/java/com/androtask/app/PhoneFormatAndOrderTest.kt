package com.androtask.app

import com.androtask.app.model.PhoneFormat
import com.androtask.app.model.Resume
import com.androtask.app.model.SectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PhoneFormatAndOrderTest {
    @Test fun formatsLocalNumbersInternationally() {
        assertEquals("+91 98765 43210", PhoneFormat.format("9876543210", "IN"))
        assertEquals("+91 98765 43210", PhoneFormat.format("098765-43210", "in"))
        assertEquals("+44 20 7946 0958", PhoneFormat.format("020 7946 0958", "GB"))
        assertEquals("+1 415-555-2671", PhoneFormat.format("(415) 555-2671", "US"))
    }

    @Test fun keepsExplicitCountryCode() {
        // A number with its own country code is formatted for that country, whatever the phone's region.
        assertEquals("+44 20 7946 0958", PhoneFormat.format("+442079460958", "IN"))
        assertEquals("+44 20 7946 0958", PhoneFormat.format("00442079460958", "IN"))
        assertEquals("+44 20 7946 0958", PhoneFormat.format("+442079460958", ""))
    }

    @Test fun leavesAnythingElseAlone() {
        assertEquals("", PhoneFormat.format("", "IN"))
        assertEquals("call me", PhoneFormat.format("call me", "IN"))
        assertEquals("12345", PhoneFormat.format("12345", "IN"))
        // Local number but region unknown: can't tell the country, so don't guess.
        assertEquals("9876543210", PhoneFormat.format("9876543210", ""))
    }

    @Test fun dragSectionOntoAnother() {
        val r = Resume(sectionOrder = listOf(SectionType.SUMMARY, SectionType.EXPERIENCE, SectionType.EDUCATION, SectionType.SKILLS))
        val down = r.moveSectionTo(SectionType.SUMMARY, SectionType.EDUCATION).normalizedOrder
        assertEquals(listOf(SectionType.EXPERIENCE, SectionType.EDUCATION, SectionType.SUMMARY, SectionType.SKILLS), down.take(4))
        val up = r.moveSectionTo(SectionType.SKILLS, SectionType.EXPERIENCE).normalizedOrder
        assertEquals(listOf(SectionType.SUMMARY, SectionType.SKILLS, SectionType.EXPERIENCE, SectionType.EDUCATION), up.take(4))
        assertSame(r, r.moveSectionTo(SectionType.SKILLS, SectionType.SKILLS))
    }
}
