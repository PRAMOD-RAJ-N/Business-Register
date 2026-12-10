package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.e2e.ui.UiTestKit.button
import com.personal.businessbook.e2e.ui.UiTestKit.field
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Expense details on the entry screen, then the Day-wise report opened from the Month tab. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExpenseDetailsUiTest {
    @org.junit.After fun closeOpenBusiness() = UiTestKit.closeAll()

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun addDetails_save_thenDayReportShowsThem() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")
        rule.openTodayFromHome()
        rule.waitForNode(field("Business"))

        rule.typeInto("Business", "70000")
        rule.typeInto("Expenses", "5125")
        rule.onNode(button("Add in detail")).performScrollTo().performClick()
        rule.onNode(hasContentDescription("Expense 1 name")).performScrollTo().performTextReplacement("Ration")
        rule.onNode(hasContentDescription("Expense 1 amount")).performScrollTo().performTextReplacement("5000")
        rule.onNode(button("Add another expense")).performScrollTo().performClick()
        rule.onNode(hasContentDescription("Expense 2 name")).performScrollTo().performTextReplacement("Water")
        rule.onNodeWithText("You had typed ₹5,125", substring = true).performScrollTo().assertExists()
        rule.onNodeWithText("Complete or remove the empty expense detail.").assertExists() // water has no amount yet
        rule.onNode(hasContentDescription("Expense 2 amount")).performScrollTo().performTextReplacement("125")
        rule.onNodeWithText("2 items · ₹5,125").assertExists()
        rule.onNode(hasContentDescription("Expense 1 advance")).performScrollTo().performClick()
        rule.onNodeWithText(" · Adv ₹5,000").assertExists()
        // Each detail starts as Cash; change Water to Online transfer.
        rule.onNode(hasContentDescription("Expense 1 paid by")).performScrollTo().assertExists()
        rule.onNode(hasContentDescription("Expense 1 paid by") and androidx.compose.ui.test.hasText("Paid by Cash ▾")).assertExists()
        rule.onNode(hasContentDescription("Expense 2 paid by")).performScrollTo().performClick()
        rule.waitForText("Online transfer")
        rule.onNodeWithText("Online transfer").performClick()
        rule.waitForText("Paid by Online transfer ▾")
        // Accordion: closing hides the lines, opening shows them again.
        rule.onNode(hasContentDescription("Close expense details")).performScrollTo().performClick()
        rule.waitUntil(UiTestKit.TIMEOUT) { !rule.exists(hasContentDescription("Expense 1 name")) }
        rule.onNodeWithText("2 items · ₹5,125").assertExists()
        rule.onNode(hasContentDescription("Open expense details")).performClick()
        rule.waitForNode(hasContentDescription("Expense 2 amount"))
        rule.onNodeWithText("Expenses (total of details)").performScrollTo().assertExists()
        rule.onNodeWithText("✓ Matched").assertExists()
        rule.onNode(button("Save")).performClick()
        rule.waitForText("Switch business")

        rule.clickTab("Month")
        rule.waitForText("Monthly report")
        rule.onNode(button("Day-wise report")).performClick()
        rule.waitForText("Day-wise report")
        rule.waitForText("Ration · Cash")
        // Calendar dot: today has something recorded.
        rule.onNode(hasContentDescription("today, something recorded", substring = true)).assertExists()
        rule.onNodeWithText("Water · Online transfer").performScrollTo().assertExists()
        rule.onNodeWithText("Total of details").assertExists()
        rule.onNodeWithText("ADVANCE").assertExists()
        rule.onNodeWithText("Advance total").assertExists()
        rule.onNodeWithText("No payments on this day.").performScrollTo().assertExists()
        rule.onNodeWithText("No Expense Register entries on this day.").performScrollTo().assertExists()
    }

    @Test
    fun monthPdf_columnPicker_allTickedByDefault_needsOneColumn() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")
        rule.openTodayFromHome()
        rule.waitForNode(field("Business"))
        rule.typeInto("Business", "1000")
        rule.onNode(button("Save")).performClick()
        rule.waitForText("Switch business")

        rule.clickTab("Month")
        rule.waitForText("Monthly report")
        rule.waitUntil(UiTestKit.TIMEOUT) {
            runCatching { rule.onNode(hasContentDescription("Share PDF")).assertIsEnabled() }.isSuccess
        }
        rule.onNode(hasContentDescription("Share PDF")).performClick()
        rule.waitForText("Columns in PDF")
        rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasText("Online + Cash")).assertIsOn()
        rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasText("Select all")).assertIsOn()
        rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasText("Business")).assertIsOn()
        // Untick all: Share is disabled until a column is ticked again.
        rule.onNodeWithText("Select all").performClick()
        rule.onNodeWithText("Tick at least one column.").assertExists()
        rule.onNode(button("Share")).assertIsNotEnabled()
        rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasText("Business")).performScrollTo().performClick()
        rule.onNode(button("Share")).assertIsEnabled()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForNoText("Columns in PDF")
    }
}
