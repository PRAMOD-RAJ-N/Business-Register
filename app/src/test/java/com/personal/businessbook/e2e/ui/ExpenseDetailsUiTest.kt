package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasContentDescription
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
        rule.onNodeWithText("Today", useUnmergedTree = true).performClick()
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
        rule.waitForText("Ration")
        rule.onNodeWithText("Water").performScrollTo().assertExists()
        rule.onNodeWithText("Total of details").assertExists()
        rule.onNodeWithText("ADVANCE").assertExists()
        rule.onNodeWithText("Advance total").assertExists()
        rule.onNodeWithText("No payments on this day.").performScrollTo().assertExists()
        rule.onNodeWithText("No Expense Register entries on this day.").performScrollTo().assertExists()
    }
}
