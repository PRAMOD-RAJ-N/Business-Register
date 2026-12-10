package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.personal.businessbook.AppContainer
import com.personal.businessbook.BusinessBookApp

/** Shared helpers for the full-app Compose UI tests (Robolectric). */
object UiTestKit {
    const val TIMEOUT = 10_000L

    val container: AppContainer
        get() = ApplicationProvider.getApplicationContext<BusinessBookApp>().container

    /** Closes the open business database so no Room work leaks into the next test. */
    fun closeAll() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync { container.closeBusiness() }
        Thread.sleep(300)
    }

    fun isRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    /** A bottom navigation tab (NavigationBarItem has Role.Tab). */
    fun tab(label: String) = hasText(label) and isRole(Role.Tab)

    /** A text field found by its label. */
    fun field(label: String) = hasText(label) and hasSetTextAction()

    /** A clickable node with exactly this text (buttons). */
    fun button(text: String) = hasText(text) and hasClickAction()

    /** The checkbox inside the open dialog. */
    fun dialogCheckbox() = androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())
}

fun ComposeTestRule.waitForText(
    text: String,
    substring: Boolean = false,
    timeout: Long = UiTestKit.TIMEOUT,
    unmerged: Boolean = false,
) {
    try {
        waitUntil(timeout) {
            onAllNodesWithText(text, substring = substring, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()
        }
    } catch (e: Throwable) {
        // Print what is on screen to make failures easy to read.
        runCatching { println("SCREEN while waiting for '$text':\n" + onAllNodes(androidx.compose.ui.test.isRoot()).let { roots -> (0 until roots.fetchSemanticsNodes().size).joinToString("\n") { roots[it].printToString() } }) }
        throw e
    }
}

fun ComposeTestRule.waitForNode(matcher: SemanticsMatcher, timeout: Long = UiTestKit.TIMEOUT) {
    waitUntil(timeout) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
}

fun ComposeTestRule.waitForNoText(text: String, timeout: Long = UiTestKit.TIMEOUT) {
    waitUntil(timeout) { onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
}

fun ComposeTestRule.exists(matcher: SemanticsMatcher): Boolean = onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

fun SemanticsNodeInteractionsProvider.clickTab(label: String) =
    onNode(UiTestKit.tab(label)).performClick()

/** Replaces the text of a field found by its label (scrolls it into view first). */
fun SemanticsNodeInteractionsProvider.typeInto(label: String, text: String): SemanticsNodeInteraction =
    onNode(UiTestKit.field(label)).also { node ->
        // Fields inside a scrolling form are scrolled into view first; dialogs/lock screen have no scroll parent.
        runCatching { node.performScrollTo() }
        node.performTextReplacement(text)
    }

fun SemanticsNodeInteractionsProvider.appendInto(label: String, text: String): SemanticsNodeInteraction =
    onNode(UiTestKit.field(label)).also { it.performTextInput(text) }

fun SemanticsNodeInteractionsProvider.clickText(text: String) =
    onNodeWithText(text).performScrollTo().performClick()

/** Scrolls the (only) lazy list on screen until [matcher] is composed, then returns it. */
fun SemanticsNodeInteractionsProvider.scrollListTo(matcher: SemanticsMatcher): SemanticsNodeInteraction {
    onNode(hasScrollAction()).performScrollToNode(matcher)
    return onNode(matcher)
}

/** Home → "+ Add" → "Today's entry". */
fun ComposeTestRule.openTodayFromHome() {
    onNodeWithText("Add", useUnmergedTree = true).performClick()
    waitForText("Today's entry")
    tapInSheet("Today's entry")
}

/**
 * Taps a row inside a ModalBottomSheet. Robolectric does not route simulated touches into the
 * sheet's own window, so the row's click action is invoked directly (real devices tap normally).
 */
fun ComposeTestRule.tapInSheet(text: String) {
    onNodeWithText(text).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    waitForIdle()
}
