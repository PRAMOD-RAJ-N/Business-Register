package com.personal.businessbook.e2e.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.e2e.ui.UiTestKit.button
import com.personal.businessbook.e2e.ui.UiTestKit.field
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Daily entry: auto cash, matching, calculator field, saving, Month tab, and the date-change regression. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DailyEntryUiTest {
    @org.junit.After fun closeOpenBusiness() = UiTestKit.closeAll()

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun editable(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))

    private fun openBusinessAndNewEntry() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")
        rule.openTodayFromHome()
        rule.waitForText("New entry")
        rule.waitForNode(field("Business"))
    }

    private fun enterStandardDay() {
        rule.typeInto("Business", "70000")
        rule.typeInto("Expenses", "20000")
        rule.typeInto("Online Account 1", "10000")
        rule.typeInto("Online Account 2", "5000")
    }

    @Test
    fun entry_autoCash_onlineTotal_matched_save_andMonthTabShowsDay() {
        openBusinessAndNewEntry()
        enterStandardDay()

        // Cash follows Balance − Online automatically: 70000 − 20000 − 15000 = 35000 (shown grouped).
        rule.onNode(field("Cash (auto-filled)")).performScrollTo().assert(editable("35,000"))
        rule.onNodeWithText("Online total").performScrollTo().assertExists()
        rule.onNodeWithText("₹15,000").assertExists()
        rule.onNodeWithText("Balance (Business − Expenses)").assertExists()
        rule.onNodeWithText("Balance ₹50,000").assertExists() // totals bar
        rule.onNodeWithText("✓ Matched").assertExists()

        rule.onNode(button("Save")).performClick()
        // Back on Home with the saved day.
        rule.waitForText("Switch business")
        rule.waitUntil(UiTestKit.TIMEOUT) { runCatching { rule.scrollListTo(hasText("Biz ₹70,000   Exp ₹20,000")) }.isSuccess }

        rule.clickTab("Month")
        rule.waitForText("Monthly report")
        val today = LocalDate.now()
        rule.waitForText(today.format(DateTimeFormatter.ofPattern("dd EEE")))
        rule.onNodeWithText("TOTAL").assertExists()
        // Business column: the day's row and the TOTAL row.
        rule.onAllNodesWithText("70,000").assertCountEquals(2)
        rule.onAllNodesWithText("35,000").assertCountEquals(2) // Cash
        rule.onAllNodesWithText("15,000").assertCountEquals(2) // Online total
        rule.onNodeWithText("₹70,000").assertExists() // Business stat card
    }

    @Test
    fun calculatorField_sumAndPlusMinusButtons() {
        openBusinessAndNewEntry()
        val biz = rule.onNode(field("Business"))
        biz.performClick()
        rule.appendInto("Business", "500")
        rule.onNode(button("+")).performClick()
        rule.appendInto("Business", "200")
        biz.assert(editable("500+200"))
        rule.waitForText("= ₹700")

        rule.onNode(button("−")).performClick()
        rule.appendInto("Business", "100")
        biz.assert(editable("500+200-100"))
        rule.waitForText("= ₹600")
        // Balance and auto cash use the evaluated value.
        rule.onNode(field("Cash (auto-filled)")).performScrollTo().assert(editable("600"))
    }

    @Test
    fun negativeAutoCash_minus5_isMatched() {
        openBusinessAndNewEntry()
        rule.typeInto("Business", "10")
        rule.typeInto("Online Account 1", "15")
        rule.onNode(field("Cash (auto-filled)")).performScrollTo().assert(editable("-5"))
        rule.onNodeWithText("-₹5").assertExists() // Cash should be (Balance − Online)
        rule.onNodeWithText("✓ Matched").assertExists()
        rule.onNode(button("Save")).assert(androidx.compose.ui.test.isEnabled())
    }

    @Test
    fun dateChange_fromSavedDayToEmptyDay_showsBlankForm() {
        openBusinessAndNewEntry()
        enterStandardDay()
        rule.onNode(button("Save")).performClick()
        rule.waitForText("Switch business")
        rule.waitUntil(UiTestKit.TIMEOUT) { runCatching { rule.scrollListTo(hasText("Biz ₹70,000   Exp ₹20,000")) }.isSuccess }

        // Re-open the saved day, then pick another date that has no entry.
        rule.scrollListTo(hasText("Biz ₹70,000   Exp ₹20,000")).performClick()
        rule.waitForText("Edit entry")
        rule.onNode(field("Business")).assert(editable("70,000"))

        val today = LocalDate.now()
        val other = today.minusDays(1)
        rule.onNodeWithText("Change").performClick()
        rule.waitForText("OK")
        // The calendar marks the saved day with a dot ("entry saved"); the other day has none.
        val cellName = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
        rule.onNode(androidx.compose.ui.test.hasContentDescription(today.format(cellName) + ", today, entry saved")).assertExists()
        rule.onNodeWithText("Entry saved · 1 day this month").assertExists()
        if (other.month != today.month) {
            rule.onNode(androidx.compose.ui.test.hasContentDescription("Previous month")).performClick()
        }
        rule.onNode(androidx.compose.ui.test.hasContentDescription(other.format(cellName))).performClick()
        rule.onNode(button("OK")).performClick()

        rule.waitForText("New entry")
        rule.waitForText(other.format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")))
        rule.onNode(field("Business")).assert(editable(""))
        rule.onNode(field("Expenses")).assert(editable(""))
        rule.onNode(field("Online Account 1")).assert(editable(""))
        rule.onNode(field("Cash (auto-filled)")).performScrollTo().assert(editable(""))
    }
}
