package com.personal.businessbook.e2e

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.personal.businessbook.BusinessBookApp
import com.personal.businessbook.data.AccountKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SmokeTest {
    @Test
    fun appStartsWithOneBusinessAndSeededAccounts() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<BusinessBookApp>()
        val c = app.container
        val businesses = c.registry.businesses.value
        assertEquals(1, businesses.size)
        c.openBusiness(businesses.first())
        val accounts = c.repository.allAccounts()
        assertEquals(3, accounts.count { it.kind == AccountKind.UPI })
        c.closeBusiness()
    }
}
