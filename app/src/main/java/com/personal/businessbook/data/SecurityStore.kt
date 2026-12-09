package com.personal.businessbook.data

import android.content.Context
import com.personal.businessbook.domain.LockoutPolicy
import com.personal.businessbook.domain.PasswordHasher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface PasswordCheck {
    data object Correct : PasswordCheck
    /** Wrong; [attemptsLeft] more tries before a wait starts (0 = a wait has started). */
    data class Wrong(val attemptsLeft: Int, val waitSeconds: Long) : PasswordCheck
    /** Too many wrong tries; try again after [seconds]. */
    data class Locked(val seconds: Long) : PasswordCheck
}

/**
 * Business password: only a salted hash is stored, on this phone only (backup is disabled app-wide).
 * Wrong-attempt counter and lockout survive app restarts.
 */
class SecurityStore(context: Context) {
    private val prefs = context.getSharedPreferences("security", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getString(KEY_HASH, null) != null)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setPassword(password: String) {
        prefs.edit()
            .putString(KEY_HASH, PasswordHasher.hash(password))
            .putInt(KEY_FAILED, 0)
            .putLong(KEY_LOCK_UNTIL, 0L)
            .apply()
        _enabled.value = true
    }

    fun disable() {
        prefs.edit().remove(KEY_HASH).putInt(KEY_FAILED, 0).putLong(KEY_LOCK_UNTIL, 0L).apply()
        _enabled.value = false
    }

    /** Seconds left in the current wait, or 0. */
    fun lockedSecondsLeft(now: Long = System.currentTimeMillis()): Long {
        val until = prefs.getLong(KEY_LOCK_UNTIL, 0L)
        if (until <= now) return 0L
        // If the phone clock was moved back, never wait longer than the policy allows.
        val maxMs = LockoutPolicy.waitSeconds(prefs.getInt(KEY_FAILED, 0)) * 1000
        if (until - now > maxMs) {
            // Re-anchor the wait to the current clock, otherwise it would last until the old time comes back.
            prefs.edit().putLong(KEY_LOCK_UNTIL, now + maxMs).apply()
            return (maxMs + 999) / 1000
        }
        return (until - now + 999) / 1000
    }

    /** Checks a password (heavy hashing: call off the main thread). */
    fun check(password: String, now: Long = System.currentTimeMillis()): PasswordCheck {
        lockedSecondsLeft(now).takeIf { it > 0 }?.let { return PasswordCheck.Locked(it) }
        val stored = prefs.getString(KEY_HASH, null) ?: return PasswordCheck.Correct
        if (PasswordHasher.verify(password, stored)) {
            prefs.edit().putInt(KEY_FAILED, 0).putLong(KEY_LOCK_UNTIL, 0L).apply()
            return PasswordCheck.Correct
        }
        val failed = prefs.getInt(KEY_FAILED, 0) + 1
        val wait = LockoutPolicy.waitSeconds(failed)
        prefs.edit()
            .putInt(KEY_FAILED, failed)
            .putLong(KEY_LOCK_UNTIL, if (wait > 0) now + wait * 1000 else 0L)
            .apply()
        return PasswordCheck.Wrong(LockoutPolicy.attemptsLeftBeforeWait(failed), wait)
    }

    private companion object {
        const val KEY_HASH = "business_password_hash"
        const val KEY_FAILED = "failed_attempts"
        const val KEY_LOCK_UNTIL = "lock_until"
    }
}
