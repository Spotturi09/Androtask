package com.androtask.app

import com.androtask.app.model.PersonalInfo
import com.androtask.app.model.Resume
import com.androtask.app.ui.pdfFileName
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfFileNameTest {
    @Test fun usesNameAndAddsResume() {
        assertEquals("Jane_Doe_Resume.pdf", pdfFileName(Resume(personal = PersonalInfo(fullName = "Jane Doe"))))
    }

    @Test fun doesNotDoubleResume() {
        // QA BUG-11: an untitled resume used to export as "My_Resume_Resume.pdf".
        assertEquals("My_Resume.pdf", pdfFileName(Resume(title = "My Resume")))
        assertEquals("Marketing_CV.pdf", pdfFileName(Resume(title = "Marketing CV")))
    }

    @Test fun stripsUnsafeCharacters() {
        assertEquals("RD_2026_Resume.pdf", pdfFileName(Resume(title = "R&D / 2026")))
        assertEquals("Resume.pdf", pdfFileName(Resume(title = "***")))
    }
}
