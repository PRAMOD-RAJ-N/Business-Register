package com.personal.businessbook.e2e.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.MainActivity
import com.personal.businessbook.e2e.ui.UiTestKit.button
import com.personal.businessbook.e2e.ui.UiTestKit.field
import com.personal.license.License
import com.personal.license.LicenseCheck
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate

/**
 * Activation gate: the app shows the Device ID and only opens with a code made for this phone.
 * Uses a test key pair (the real private key never leaves the seller's Licence Maker).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ActivationUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val license get() = UiTestKit.container.license

    /** A new key: the code the test app saved no longer checks out, as on a phone with a copied APK. */
    private fun lockWithTestKey() = rule.runOnUiThread {
        license.publicKey = keys.public
        license.refresh()
    }

    @After fun closeOpenBusiness() = UiTestKit.closeAll()

    @Test
    fun noCode_showsDeviceId_rejectsWrongCodes_thenActivatesWithRightCode() {
        lockWithTestKey()
        assertEquals(LicenseCheck.Invalid, license.status)
        rule.waitForText("Activate Daily Notes")
        val shownId = License.formatDeviceId(license.deviceId)
        rule.onNodeWithText(shownId).assertExists()

        // Code made for another phone.
        val otherPhone = License.createCode(License.deviceIdFor("someone-else"), null, keys.private)
        rule.onNode(field("Activation code")).performTextReplacement(otherPhone)
        rule.onNode(button("Activate")).performScrollTo().performClick()
        rule.waitForText("not valid for this phone", substring = true, unmerged = true)

        // Code for this phone that has already ended.
        val today = LocalDate.now().toEpochDay()
        val ended = License.createCode(license.deviceId, today - 1, keys.private)
        rule.onNode(field("Activation code")).performTextReplacement(ended)
        rule.onNode(button("Activate")).performScrollTo().performClick()
        rule.waitForText("Ask for a new one", substring = true, unmerged = true)
        assertTrue(!license.status.isValid)

        // Right code, pasted as the whole shared message -> app opens on the business list.
        val good = License.createCode(license.deviceId, today + 365, keys.private)
        rule.onNode(field("Activation code")).performTextReplacement("Daily Notes activation code\n\n$good\n")
        rule.onNode(button("Activate")).performScrollTo().performClick()
        rule.waitForText("My businesses")
        assertEquals(LicenseCheck.Valid(today + 365), license.status)

        // Saved: checked again on the next start and still valid.
        rule.runOnUiThread { license.refresh() }
        assertEquals(LicenseCheck.Valid(today + 365), license.status)
    }

    @Test
    fun savedCode_endsAfterItsLastDay() {
        lockWithTestKey()
        val today = LocalDate.now()
        val code = License.createCode(license.deviceId, today.toEpochDay() + 10, keys.private)
        rule.runOnUiThread {
            assertTrue(license.activate(code).isValid)
            license.refresh(today.plusDays(11))
        }
        assertEquals(LicenseCheck.Expired(today.toEpochDay() + 10), license.status)
        rule.waitForText("Your licence ended on", substring = true)
    }
}
