package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.domain.Retention
import com.personal.businessbook.e2e.ui.UiTestKit.button
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/** Settings → Keep data for: minimum 2 months, no maximum, and "Keep all data". */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class KeepDataUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun closeOpenBusiness() = UiTestKit.closeAll()

    private fun openSettings() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")
        rule.clickTab("Settings")
        rule.waitForText("Business name")
    }

    private fun apply() {
        rule.scrollListTo(button("Apply")).performClick()
    }

    @Test
    fun minimumIsTwo_plusHasNoLimit() {
        openSettings()
        rule.scrollListTo(hasText("2 months"))
        rule.onNode(button("−")).assertIsNotEnabled()
        repeat(30) { rule.onNode(button("+")).performClick() }
        rule.onNodeWithText("32 months").assertExists()
        rule.onNode(button("+")).assertIsEnabled()
        apply()
        rule.waitUntil(UiTestKit.TIMEOUT) { UiTestKit.container.keepMonths.value == 32 }
    }

    @Test
    fun keepAll_on_showsOldMonths_offAgain_warnsBeforeDeleting() {
        openSettings()
        rule.scrollListTo(hasText("Keep all data")).performClick()
        apply()
        rule.waitUntil(UiTestKit.TIMEOUT) { UiTestKit.container.keepMonths.value == Retention.KEEP_ALL }

        // Keep all lets an old date be saved; the month list then reaches back to it.
        val old = LocalDate.now().minusMonths(14).withDayOfMonth(5)
        runBlocking { UiTestKit.container.repository.saveDay(0, old, 500, 0, 500, emptyMap()) }
        rule.waitUntil(UiTestKit.TIMEOUT) { UiTestKit.container.availableMonths().last() == YearMonth.from(old) }
        assertEquals(15, UiTestKit.container.availableMonths().size)

        // Turning it off would delete that old day: the warning comes first, and Cancel keeps everything.
        rule.scrollListTo(hasText("Keep all data")).performClick()
        rule.waitForText("2 months")
        apply()
        rule.waitForText("Delete older data?")
        rule.onNode(button("Cancel") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        rule.waitForNoText("Delete older data?")
        assertEquals(Retention.KEEP_ALL, UiTestKit.container.keepMonths.value)
        runBlocking { assertEquals(old, UiTestKit.container.repository.getDay(old)?.entry?.date?.let(LocalDate::ofEpochDay)) }
    }
}
