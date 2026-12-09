package com.personal.businessbook.ui.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.businessbook.AppContainer
import com.personal.businessbook.data.PasswordCheck
import com.personal.businessbook.data.backup.BackupContents
import com.personal.businessbook.data.backup.BackupException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupViewModel(private val container: AppContainer) : ViewModel() {
    private val backup = container.backup
    private val settings = container.settings
    private val security = container.security

    val passwordEnabled: StateFlow<Boolean> = security.enabled
    val lastBackupAt: StateFlow<Long> = settings.lastBackupAt

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** One-shot message for a Toast; the screen calls [messageShown] after showing it. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Backup file picked for restore, waiting for its password. */
    private val _restoreUri = MutableStateFlow<Uri?>(null)
    val restoreUri: StateFlow<Uri?> = _restoreUri.asStateFlow()

    /** Backup read and decrypted, waiting for the user to confirm "Replace". */
    private val _pendingContents = MutableStateFlow<BackupContents?>(null)
    val pendingContents: StateFlow<BackupContents?> = _pendingContents.asStateFlow()

    /** Verified password, kept only in memory between the dialog and the file picker / confirmation. */
    private var pendingPassword: String? = null

    fun messageShown() {
        _message.value = null
    }

    /** Checks the business password (counts toward the wrong-attempt wait). */
    suspend fun checkPassword(password: String): PasswordCheck =
        withContext(Dispatchers.Default) { security.check(password) }

    /** Remembers the verified password until the "Save as" picker returns. */
    fun holdBackupPassword(password: String) {
        pendingPassword = password
    }

    fun clearPending() {
        pendingPassword = null
        _restoreUri.value = null
        _pendingContents.value = null
        _restoreError.value = null
    }

    /** Writes the backup to [uri] (picker result). A null uri means the user cancelled. */
    fun writeBackup(resolver: ContentResolver, uri: Uri?) {
        val password = pendingPassword
        pendingPassword = null
        if (uri == null || password == null) return
        _busy.value = true
        viewModelScope.launch {
            val ok = try {
                withContext(Dispatchers.IO) {
                    val out = resolver.openOutputStream(uri) ?: throw BackupException("Could not open the file")
                    out.use { backup.writeBackup(it, password) }
                }
                settings.markBackedUp()
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                false
            } finally {
                _busy.value = false
            }
            _message.value = if (ok) "Backup saved" else "Could not save backup"
        }
    }

    fun restoreFilePicked(uri: Uri?) {
        if (uri == null) return
        _pendingContents.value = null
        pendingPassword = null
        _restoreError.value = null
        _restoreUri.value = uri
    }

    /** Error from the last restore-password attempt, shown in the password dialog. */
    private val _restoreError = MutableStateFlow<String?>(null)
    val restoreError: StateFlow<String?> = _restoreError.asStateFlow()

    fun clearRestoreError() {
        _restoreError.value = null
    }

    /** Reads and decrypts the picked backup with [password]. On success [pendingContents] is set. */
    fun readBackup(resolver: ContentResolver, password: String) {
        val uri = _restoreUri.value ?: return
        _busy.value = true
        _restoreError.value = null
        viewModelScope.launch {
            try {
                val contents = withContext(Dispatchers.IO) {
                    val input = resolver.openInputStream(uri) ?: throw BackupException("Could not open the backup file")
                    input.use { backup.readBackup(it, password) }
                }
                pendingPassword = password
                _restoreUri.value = null
                _pendingContents.value = contents
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                _restoreError.value = e.message ?: "Could not read the backup"
            } catch (e: Exception) {
                _restoreError.value = "Could not read the backup file"
            } finally {
                _busy.value = false
            }
        }
    }

    /** Replaces all data on this phone with the confirmed backup. */
    fun confirmRestore() {
        val contents = _pendingContents.value ?: return
        val password = pendingPassword ?: return
        _busy.value = true
        viewModelScope.launch {
            val ok = try {
                container.closeBusiness()
                withContext(Dispatchers.IO) { backup.restore(contents) }
                withContext(Dispatchers.Default) { security.setPassword(password) }
                container.passwordUnlocked = true
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                false
            } finally {
                _busy.value = false
                clearPending()
            }
            _message.value = if (ok) "Backup restored" else "Could not restore backup"
        }
    }

    override fun onCleared() {
        pendingPassword = null
    }
}
