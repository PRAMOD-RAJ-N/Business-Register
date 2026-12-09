package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.e2e.ui.UiTestKit.button
import com.personal.businessbook.e2e.ui.UiTestKit.tab
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * First run: no phone lock and no business password are on by default, so the app opens straight
 * on the business list with the default "My Business". The business password is created from
 * App settings (the only place the app offers it).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FirstRunUiTest {
    @org.junit.After fun closeOpenBusiness() = UiTestKit.closeAll()

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun firstRun_showsBusinessList_withDefaultBusiness_andNoLocks() {
        assertFalse(UiTestKit.container.settings.appLock.value)
        assertFalse(UiTestKit.container.security.enabled.value)
        rule.waitForText("My businesses")
        rule.onNodeWithText("My Business").assertExists()
        rule.onNodeWithText("Add business", useUnmergedTree = true).assertExists()
    }

    @Test
    fun openBusiness_showsFiveTabs_andEachTabIsNavigable() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")

        listOf("Home", "Month", "Payments", "Expenses", "Settings").forEach {
            rule.onNode(tab(it)).assertExists()
        }
        rule.onNode(tab("Home")).assertIsSelected()

        rule.clickTab("Month")
        rule.waitForText("Monthly report")
        rule.onNode(tab("Month")).assertIsSelected()

        rule.clickTab("Payments")
        rule.waitForText("Add payment", unmerged = true)
        rule.onNode(tab("Payments")).assertIsSelected()

        rule.clickTab("Expenses")
        rule.waitForText("Expense register")
        rule.onNode(tab("Expenses")).assertIsSelected()

        rule.clickTab("Settings")
        rule.waitForText("Business name")
        rule.onNode(tab("Settings")).assertIsSelected()

        rule.clickTab("Home")
        rule.waitForText("Switch business")
        rule.onNode(tab("Home")).assertIsSelected()
    }

    @Test
    fun createBusinessPassword_rejectsShortAndMismatched_thenSaves() {
        rule.waitForText("My businesses")
        rule.onNodeWithContentDescription("App settings").performClick()
        rule.waitForText("Business password")

        // Turn the business password switch on -> "Set business password" dialog.
        // Two switches (App lock, Business password); the second one is the password.
        rule.onAllNodes(androidx.compose.ui.test.isToggleable())[1].performClick()
        rule.waitForText("Set business password")

        // Too short.
        rule.typeInto("New password", "abc")
        rule.typeInto("Confirm new password", "abc")
        rule.onNode(UiTestKit.dialogCheckbox()).performClick()
        rule.waitForText("Use at least 6 characters")
        rule.onNode(button("Save")).assertIsNotEnabled()

        // Long enough but mismatched.
        rule.typeInto("New password", "secret1")
        rule.typeInto("Confirm new password", "secret2")
        rule.waitForText("Passwords do not match")
        rule.onNode(button("Save")).assertIsNotEnabled()

        // Matching.
        rule.typeInto("Confirm new password", "secret1")
        rule.waitForNoText("Passwords do not match")
        rule.onNode(button("Save")).performClick()
        rule.waitUntil(UiTestKit.TIMEOUT) { UiTestKit.container.security.enabled.value }
        rule.waitForNoText("Set business password")
        assertTrue(UiTestKit.container.passwordUnlocked)
        rule.waitForText("Change password")
    }
}
