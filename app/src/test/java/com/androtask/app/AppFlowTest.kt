package com.androtask.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasContentDescription
import com.androtask.app.model.SectionType
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollAction
import androidx.test.core.app.ApplicationProvider
import com.androtask.app.data.ResumeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Drives the real Compose UI on the JVM. One test per class: each class runs in its own JVM. */
abstract class FlowTestBase {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    protected fun repo() = ResumeRepository(File(ApplicationProvider.getApplicationContext<android.app.Application>().filesDir, "resumes"))

    /** Sends the app to the background, which must write any pending edits to disk. */
    protected fun backgroundApp() {
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class CreateEditFlowTest : FlowTestBase() {
    @Test fun createEditAndAutosaveResume() {
        rule.onNodeWithText("Build a professional resume in minutes").assertIsDisplayed()
        rule.onNodeWithText("New resume", useUnmergedTree = true).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("Nursing 2026")
        rule.onNodeWithText("Create", useUnmergedTree = true).performClick()

        // Editor opens with personal details expanded.
        rule.onNodeWithText("Resume strength: 0%").assertIsDisplayed()
        val list = rule.onNode(hasScrollAction())
        list.performScrollToNode(hasSetTextAction() and hasText("Full name"))
        rule.onNode(hasSetTextAction() and hasText("Full name")).performTextInput("Alex Rivera")
        list.performScrollToNode(hasSetTextAction() and hasText("Email"))
        rule.onNode(hasSetTextAction() and hasText("Email")).performTextInput("alex@example.com")

        // Leaving the app right after typing must not lose the edits.
        backgroundApp()
        val saved = repo().all().single()
        assertEquals("Nursing 2026", saved.title)
        assertEquals("alex@example.com", saved.personal.email)
        assertEquals(20, saved.completeness())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class ReorderHideFlowTest : FlowTestBase() {
    @Test fun reorderAndHideSections() {
        rule.onNodeWithText("New resume", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Create", useUnmergedTree = true).performClick()
        val list = rule.onNode(hasScrollAction())
        list.performScrollToNode(hasText("Personal details"))
        rule.onNodeWithText("Personal details").performClick() // collapse
        // Sections are dragged by a handle; screen readers get "Move up/down" actions on it.
        list.performScrollToNode(hasContentDescription("Reorder Skills"))
        val handle = rule.onNodeWithContentDescription("Reorder Skills").fetchSemanticsNode()
        rule.runOnUiThread {
            handle.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
                .first { it.label == "Move Skills up" }.action()
        }
        list.performScrollToNode(hasContentDescription("Hide References from resume"))
        rule.onNodeWithContentDescription("Hide References from resume").performClick()
        backgroundApp()
        val r = repo().all().single()
        assertEquals(
            listOf(SectionType.SUMMARY, SectionType.EXPERIENCE, SectionType.SKILLS, SectionType.EDUCATION),
            r.normalizedOrder.take(4),
        )
        assertEquals(setOf(SectionType.REFERENCES), r.hidden)
    }
}

/** Same as the real app but without ad SDK initialisation. */
class TestApp : android.app.Application()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class AiSettingsFlowTest : FlowTestBase() {
    @Test fun importAsksForKeyFirstAndSavesIt() {
        val settings = com.androtask.app.ai.AiSettings(ApplicationProvider.getApplicationContext())
        assertTrue(!settings.configured)
        rule.onNodeWithText("Import existing resume", useUnmergedTree = true).performClick()
        rule.onNodeWithText("AI settings").assertIsDisplayed()
        // Two options; "own key" is preselected and AI Pro says it isn't set up in this (test) build.
        rule.onNodeWithText("Use my own Gemini key").assertIsDisplayed()
        rule.onNodeWithText("AI Pro: no key needed").performScrollTo().performClick()
        rule.onNodeWithText("AI Pro isn't available in this version of the app yet. Use your own key for now.")
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Use my own Gemini key").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Gemini API key")).performTextInput("test-key-123")
        rule.onNodeWithText("Save", useUnmergedTree = true).performClick()
        assertEquals("test-key-123", settings.apiKey)
        assertEquals(com.androtask.app.ai.AiMode.OWN_KEY, settings.mode)
        assertEquals(com.androtask.app.ai.GeminiClient.DEFAULT_MODEL, settings.model)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class ShareJobFlowTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    @Test fun sharedJobOpensTailorScreenWithResumeChoice() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        ResumeRepository(File(ctx.filesDir, "resumes")).save(
            com.androtask.app.model.Resume(title = "My CV", personal = com.androtask.app.model.PersonalInfo(fullName = "Alex Rivera")),
        )
        val intent = android.content.Intent(ctx, MainActivity::class.java).apply {
            action = android.content.Intent.ACTION_SEND
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, "Senior Nurse at Mayo https://example.com/jobs/1")
        }
        androidx.test.core.app.ActivityScenario.launch<MainActivity>(intent).use {
            rule.onNodeWithText("Tailor to this job").assertIsDisplayed()
            rule.onNode(hasText("Senior Nurse at Mayo https://example.com/jobs/1")).assertExists()
            rule.waitUntil(5000) { rule.onAllNodesWithText("My CV").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Tailor selected resume", useUnmergedTree = true).assertExists()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class AiToolsCardFlowTest : FlowTestBase() {
    @Test fun editorShowsAiToolsAndAsksForKey() {
        rule.onNodeWithText("New resume", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Create", useUnmergedTree = true).performClick()
        rule.onNodeWithText("AI tools (Gemini)").assertIsDisplayed()
        rule.onNodeWithText("Career level", useUnmergedTree = true).performClick()
        rule.onNodeWithText("AI settings").assertIsDisplayed() // no key yet
    }
}
