package com.personal.businessbook.e2e.vm

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.ui.backup.BackupViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupViewModelTest : VmTestBase() {

    @Test
    fun backupThenWrongPasswordThenRestore() {
        val today = LocalDate.now()
        runBlocking { c.repository.saveDay(0, today, 4321, 0, 4321, emptyMap()) }
        val v = BackupViewModel(c)
        val file = File(app.cacheDir, "test.bbk")
        val uri = Uri.fromFile(file)

        v.holdBackupPassword("secret1")
        v.writeBackup(app.contentResolver, uri)
        assertEquals("Backup saved", v.message.await(10_000) { it != null })
        v.messageShown()

        // Change data after the backup.
        c.registry.add("Later Shop")
        runBlocking { c.repository.deleteDay(c.repository.getDay(today)!!.entry.id) }

        v.restoreFilePicked(uri)
        v.readBackup(app.contentResolver, "wrong-pass")
        v.restoreError.await(10_000) { it != null }
        v.restoreFilePicked(uri)
        v.readBackup(app.contentResolver, "secret1")
        v.pendingContents.await(10_000) { it != null }
        v.confirmRestore()
        assertEquals("Backup restored", v.message.await(10_000) { it != null })

        assertNull("restore closes the open business", c.session)
        assertEquals(listOf("My Business"), c.registry.businesses.value.map { it.name })
        c.openBusiness(c.registry.businesses.value.first())
        assertEquals(4321, runBlocking { c.repository.getDay(today) }!!.entry.business)
    }
}
