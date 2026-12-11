package com.personal.businessbook

import com.personal.license.License
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

/**
 * Robolectric uses this instead of [BusinessBookApp] (it picks "Test" + the app class name).
 * Every test starts on an activated phone: a lifetime code made with a test key pair is saved the
 * normal way. [com.personal.businessbook.e2e.ui.ActivationUiTest] covers the activation screen.
 */
class TestBusinessBookApp : BusinessBookApp() {
    override fun onCreate() {
        super.onCreate()
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val license = container.license
        license.publicKey = keys.public
        check(license.activate(License.createCode(license.deviceId, null, keys.private)).isValid)
    }
}
