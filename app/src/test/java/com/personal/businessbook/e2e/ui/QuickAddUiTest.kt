package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Home "+ Add" menu: every kind of record can be started from Home. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class QuickAddUiTest {
    @org.junit.After fun closeOpenBusiness() = UiTestKit.closeAll()

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun openMenu() {
        rule.onNodeWithText("Add", useUnmergedTree = true).performClick()
        rule.waitForText("Entry for another day")
    }

    @Test
    fun addMenu_payment_expenseNames_otherExpense_anotherDay() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")

        openMenu()
        rule.onNodeWithText("Today's entry").assertExists()
        rule.onNodeWithText("Payment").assertExists()
        rule.onNodeWithText("Expense").assertExists()

        // Payment form opens directly.
        rule.tapInSheet("Payment")
        rule.waitForText("Add payment")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForText("Switch business")

        // Expense: pick a name first, then the form for that name opens.
        openMenu()
        rule.tapInSheet("Expense")
        rule.waitForText("Which expense?")
        rule.waitForText("Vegetable")
        rule.onNodeWithText("Gas").assertExists()
        rule.onNodeWithText("Other expense").assertExists()
        rule.tapInSheet("Gas")
        rule.waitForText("Add expense")
        rule.onNodeWithText("Gas", substring = true).assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForText("Switch business")

        // Entry for another day: a date picker appears; Cancel returns to Home.
        openMenu()
        rule.tapInSheet("Entry for another day")
        rule.waitForText("Open")
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForNoText("Open")
        rule.onNodeWithText("Switch business").assertExists()

        // Today's entry still works through the menu.
        rule.openTodayFromHome()
        rule.waitForText("New entry")
    }
}
