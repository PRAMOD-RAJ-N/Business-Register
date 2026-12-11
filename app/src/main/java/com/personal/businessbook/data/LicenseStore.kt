package com.personal.businessbook.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personal.businessbook.R
import com.personal.license.License
import com.personal.license.LicenseCheck
import java.security.PublicKey
import java.time.LocalDate

/**
 * Activation of this copy of the app. The code is locked to this phone's Device ID and is checked
 * again on every start, so copying the APK (or the app's files) to another phone does not unlock it.
 */
class LicenseStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("licence", Context.MODE_PRIVATE)

    /** Public key the codes are checked with (built in from keystore/license-key.properties). */
    internal var publicKey: PublicKey = License.publicKeyFrom(context.getString(R.string.licence_public_key))

    /** This phone's Device ID, without the dash. Changes only after a factory reset. */
    @SuppressLint("HardwareIds")
    val deviceId: String = License.deviceIdFor(
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "no-android-id",
    )

    var status: LicenseCheck by mutableStateOf(LicenseCheck.Missing)
        internal set

    init {
        refresh()
    }

    /** Re-checks the saved code (e.g. when the app comes back, in case it expired meanwhile). */
    fun refresh(today: LocalDate = LocalDate.now()) {
        status = License.check(prefs.getString(KEY_CODE, null), deviceId, publicKey, today.toEpochDay())
    }

    /** Saves [input] only when it is valid for this phone today. Returns the result to show. */
    fun activate(input: String, today: LocalDate = LocalDate.now()): LicenseCheck {
        val result = License.check(input, deviceId, publicKey, today.toEpochDay())
        if (result.isValid) {
            prefs.edit().putString(KEY_CODE, License.extractCode(input)).apply()
            status = result
        }
        return result
    }

    private companion object {
        const val KEY_CODE = "code"
    }
}
