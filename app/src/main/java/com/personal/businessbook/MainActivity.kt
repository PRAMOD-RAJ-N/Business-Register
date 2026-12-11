package com.personal.businessbook

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.businessbook.data.ThemeMode
import com.personal.businessbook.ui.AppNav
import com.personal.businessbook.ui.LocalBusinessName
import com.personal.businessbook.ui.LocalKeepMonths
import com.personal.businessbook.ui.businesses.BusinessListScreen
import com.personal.businessbook.ui.settings.AppSettingsScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.personal.businessbook.ui.ActivationScreen
import com.personal.businessbook.ui.LockScreen
import com.personal.businessbook.ui.PasswordLockScreen
import com.personal.businessbook.ui.theme.BusinessBookTheme

class MainActivity : FragmentActivity() {

    private val container get() = (application as BusinessBookApp).container
    private var authInProgress = false
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Privacy: blank preview in Recent apps, and no screenshots / screen recording of amounts.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            val themeMode by container.settings.theme.collectAsStateWithLifecycle()
            val lockEnabled by container.settings.appLock.collectAsStateWithLifecycle()
            val passwordEnabled by container.security.enabled.collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            BusinessBookTheme(darkTheme = dark) {
                // 0) activation code, 1) phone fingerprint/PIN (if on), 2) business password (if on), then the app.
                when {
                    !container.license.status.isValid -> ActivationScreen(container.license)
                    lockEnabled && !container.unlocked -> LockScreen(onUnlock = ::authenticate)
                    passwordEnabled && !container.passwordUnlocked ->
                        PasswordLockScreen(container.security, onUnlocked = { container.passwordUnlocked = true })
                    else -> {
                        val session = container.session
                        if (session == null) {
                            // Business list (always shown first), or App settings opened from it.
                            var showAppSettings by rememberSaveable { mutableStateOf(false) }
                            if (showAppSettings) AppSettingsScreen(onBack = { showAppSettings = false })
                            else BusinessListScreen(onOpenAppSettings = { showAppSettings = true })
                        } else {
                            // Screens of one business. Their ViewModels live in the business session
                            // and are discarded when switching business.
                            key(session) {
                                val keepMonths by container.keepMonths.collectAsStateWithLifecycle()
                                CompositionLocalProvider(
                                    LocalViewModelStoreOwner provides session,
                                    LocalBusinessName provides session.business.name,
                                    LocalKeepMonths provides keepMonths,
                                ) {
                                    AppNav(onSwitchBusiness = container::closeBusiness)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Re-lock if the app was in the background for more than 30 seconds.
        if (stoppedAt > 0 && !authInProgress && SystemClock.elapsedRealtime() - stoppedAt > RELOCK_AFTER_MS) {
            container.unlocked = false
            container.passwordUnlocked = false
            container.closeBusiness() // back to the business list after the locks
        }
        stoppedAt = 0L
        container.license.refresh() // a timed licence may have ended while the app was in the background
        container.ensureValidMonth()
    }

    override fun onResume() {
        super.onResume()
        if (container.settings.appLock.value && !container.unlocked && !authInProgress) authenticate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) stoppedAt = SystemClock.elapsedRealtime()
    }

    private fun authenticate() {
        val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            // Phone has no screen lock any more: never lock the owner out of their own data.
            container.unlocked = true
            return
        }
        authInProgress = true
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    authInProgress = false
                    container.unlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    authInProgress = false
                }
            })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Daily Notes")
                .setSubtitle("Use fingerprint or phone screen lock")
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }

    private companion object {
        const val RELOCK_AFTER_MS = 30_000L
    }
}
