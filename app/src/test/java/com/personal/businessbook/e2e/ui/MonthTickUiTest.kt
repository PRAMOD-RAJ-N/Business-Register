package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.e2e.ui.UiTestKit.button
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Robolectric's small screen puts the first table row under the bottom bar, so a touch would land on the
 * bar; trigger the tick's click action directly (same callback as a real tap).
 */
private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick)

/** Month tab: a day ticked in the table shows ticked in the cards (and back); columns can be hidden. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MonthTickUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @After fun closeOpenBusiness() = UiTestKit.closeAll()

    private val today = LocalDate.now()
    private val tick get() = hasContentDescription("Checked ${today.format(DateTimeFormatter.ofPattern("dd EEE"))}")

    private fun openMonthWithOneDay(tick: Boolean = true) {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")
        runBlocking {
            UiTestKit.container.repository.saveDay(0, today, 1000, 100, 900, emptyMap())
            if (tick) UiTestKit.container.repository.setMonthTickEnabled(true)
        }
        rule.clickTab("Month")
        rule.waitForText(if (tick) "✓ 0 of 1 days checked" else "Columns")
    }

    @Test
    fun ticksAreOffByDefault() {
        openMonthWithOneDay(tick = false)
        rule.onAllNodes(tick).assertCountEquals(0)
        rule.onAllNodesWithText("days checked", substring = true).assertCountEquals(0)
    }

    @Test
    fun tickInTable_showsInCards_andUntickInCards_showsInTable() {
        openMonthWithOneDay()
        rule.onNode(tick).assertIsOff().tap()
        rule.waitForText("✓ 1 of 1 days checked")

        rule.onNode(button("Cards")).performClick()
        rule.waitForNode(tick)
        rule.onNode(tick).assertIsOn().tap()
        rule.waitForText("✓ 0 of 1 days checked")

        rule.onNode(button("Table")).performClick()
        rule.waitForNode(tick)
        rule.onNode(tick).assertIsOff()
    }

    @Test
    fun columns_canBeHidden_andAreRemembered() {
        openMonthWithOneDay()
        rule.onNode(button("Columns")).performClick()
        rule.waitForText("Columns to show")
        rule.onNode(hasText("Cash") and isToggleable() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        rule.onNode(button("Show")).performClick()
        rule.waitForText("Columns (", substring = true)
        rule.waitUntil(UiTestKit.TIMEOUT) {
            runBlocking { UiTestKit.container.repository.monthHiddenColumns.first() } == setOf("Cash")
        }
        assertEquals(setOf("Cash"), runBlocking { UiTestKit.container.repository.monthHiddenColumns.first() })
    }
}
