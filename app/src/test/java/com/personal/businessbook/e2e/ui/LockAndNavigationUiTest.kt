package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.e2e.ui.UiTestKit.button
import com.personal.businessbook.e2e.ui.UiTestKit.field
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

/** Back from tabs returns to the business list; background > 30 s re-locks with the business password. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LockAndNavigationUiTest {
    @org.junit.After fun closeOpenBusiness() = UiTestKit.closeAll()

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun openBusiness() {
        rule.waitForText("My Business")
        rule.onNodeWithText("My Business").performClick()
        rule.waitForText("Switch business")
    }

    @Test
    fun backOnHomeTab_returnsToBusinessList() {
        openBusiness()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForText("My businesses")
        assertNull(UiTestKit.container.session)
    }

    @Test
    fun backOnOtherTab_returnsToBusinessList() {
        openBusiness()
        rule.clickTab("Month")
        rule.waitForText("Monthly report")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForText("My businesses")
        assertNull(UiTestKit.container.session)
    }

    @Test
    fun backgroundOver30s_requiresPassword_wrongShowsError_rightUnlocks() {
        // Set the password through App settings.
        rule.waitForText("My businesses")
        rule.onNode(androidx.compose.ui.test.hasContentDescription("App settings")).performClick()
        rule.waitForText("App settings")
        rule.scrollListTo(androidx.compose.ui.test.hasText("Business password"))
        rule.onAllNodes(androidx.compose.ui.test.isToggleable())[1].performClick()
        rule.waitForText("Set business password")
        rule.typeInto("New password", "secret1")
        rule.typeInto("Confirm new password", "secret1")
        rule.onNode(UiTestKit.dialogCheckbox()).performClick()
        rule.onNode(button("Save")).performClick()
        rule.waitUntil(UiTestKit.TIMEOUT) { UiTestKit.container.security.enabled.value }
        rule.waitForNoText("Set business password")

        // App goes to the background for more than 30 s, then comes back.
        val scenario = rule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        ShadowLooper.idleMainLooper(31, java.util.concurrent.TimeUnit.SECONDS)
        scenario.moveToState(Lifecycle.State.RESUMED)

        rule.waitForText("Enter password")
        assertFalse(UiTestKit.container.passwordUnlocked)

        rule.typeInto("Password", "wrongpw")
        rule.onNode(button("Unlock")).performClick()
        rule.waitForText("Wrong password. 4 tries left before a wait.")

        rule.typeInto("Password", "secret1")
        rule.onNode(button("Unlock")).performClick()
        rule.waitForText("My businesses")
    }
}

/** Cold start (new process) with a business password already set. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PasswordRelaunchUiTest {
    @org.junit.After fun closeOpenBusiness() = UiTestKit.closeAll()

    @get:Rule val rule = createEmptyComposeRule()

    @Test
    fun relaunch_requiresPassword_andFiveWrongTriesStartALockout() {
        UiTestKit.container.security.setPassword("secret1")
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitForText("Enter password")
            rule.onNodeWithText("My businesses").assertDoesNotExist()

            for (i in 1..4) {
                rule.typeInto("Password", "bad$i$i$i")
                rule.onNode(button("Unlock")).performClick()
                val left = 5 - i
                rule.waitForText("Wrong password. $left ${if (left == 1) "try" else "tries"} left before a wait.")
            }
            // The 5th wrong try starts the wait; the field is disabled.
            rule.mainClock.autoAdvance = false
            rule.typeInto("Password", "bad5555")
            rule.onNode(button("Unlock")).performClick()
            rule.waitUntil(UiTestKit.TIMEOUT) {
                rule.mainClock.advanceTimeByFrame()
                rule.onAllNodes(androidx.compose.ui.test.hasText("Too many wrong tries", substring = true))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNode(androidx.compose.ui.test.hasText("Password") and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.EditableText)).assertIsNotEnabled()
            rule.onNodeWithText("My businesses").assertDoesNotExist()
        }
    }
}
