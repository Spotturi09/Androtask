package com.androtask.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.androtask.app.model.Experience
import com.androtask.app.model.FontChoice
import com.androtask.app.model.PersonalInfo
import com.androtask.app.model.Resume
import com.androtask.app.model.Skill
import com.androtask.app.model.TemplateId
import com.androtask.app.pdf.PdfExporter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Exports real PDFs with Android's PDF writer and reads the text back the way an ATS would.
 * Guards BUG-02: with the Serif font, word gaps were too small and extractors ran words together
 * ("Unit testing" → "Unittesting"). This can only be checked on a device; the JVM tests use a
 * different renderer.
 */
@RunWith(AndroidJUnit4::class)
class PdfTextExtractionTest {
    private val phrases = listOf(
        "Jane Doe", "Android Developer", "Acme Corp", "Unit testing", "Kotlin Coroutines",
        "Shipped the offline mode",
    )

    private val resume = Resume(
        personal = PersonalInfo(fullName = "Jane Doe", jobTitle = "Android Developer", email = "jane@example.com"),
        summary = "Android developer who ships reliable apps.",
        experience = listOf(
            Experience(role = "Android Developer", company = "Acme Corp", startDate = "Jan 2021", current = true,
                description = "Shipped the offline mode\nCut crash rate by half"),
        ),
        skills = listOf(Skill(name = "Unit testing"), Skill(name = "Kotlin Coroutines")),
    )

    @Test
    fun everyTemplateAndFontKeepsWordsApart() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        // PDFBox's font and glyph files are packaged in the test APK, not the app. PDFBox reads
        // assets via getApplicationContext(), which is null for the test APK's context.
        val testCtx = InstrumentationRegistry.getInstrumentation().context
        PDFBoxResourceLoader.init(object : android.content.ContextWrapper(testCtx) {
            override fun getApplicationContext() = testCtx
        })
        val failures = mutableListOf<String>()
        for (font in FontChoice.entries) for (template in TemplateId.entries) {
            val r = resume.copy(style = resume.style.copy(template = template, font = font))
            val file = File(ctx.cacheDir, "pdftest/${template}_$font.pdf")
            PdfExporter.export(r, file)
            val text = PDDocument.load(file).use { PDFTextStripper().getText(it) }.replace(Regex("\\s+"), " ")
            phrases.filterNot { it in text }.forEach { failures += "$template/$font: \"$it\" not found in: $text" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
