package com.hba.crt

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.hba.crt.data.SharedPrefsDomainHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DomainHistoryStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SharedPrefsDomainHistoryStore(context).clearHistory()
    }

    @Test
    fun `history keeps newest first deduplicates case-insensitively and caps at 10`() {
        val store = SharedPrefsDomainHistoryStore(context)
        for (i in 1..12) {
            store.recordDomain("domain$i.example.com", timestampMillis = i.toLong())
        }

        val afterTwelve = store.loadHistory()
        assertEquals(10, afterTwelve.size)
        assertEquals("domain12.example.com", afterTwelve.first().domain)
        assertEquals("domain3.example.com", afterTwelve.last().domain)

        // Re-analyzing an existing domain (with different casing) moves it to top without duplicating
        val afterDedup = store.recordDomain("DOMAIN5.EXAMPLE.COM", timestampMillis = 99L)
        assertEquals(10, afterDedup.size)
        assertEquals("DOMAIN5.EXAMPLE.COM", afterDedup.first().domain)
        assertEquals(1, afterDedup.count { it.domain.equals("domain5.example.com", ignoreCase = true) })
    }

    @Test
    fun `history persists across store instances offline and clears cleanly`() {
        val writer = SharedPrefsDomainHistoryStore(context)
        writer.recordDomain("alpha.example.com", 100L)
        writer.recordDomain("beta.example.com", 200L)

        // New instance simulating app restart without network
        val reader = SharedPrefsDomainHistoryStore(context)
        val loaded = reader.loadHistory()
        assertEquals(listOf("beta.example.com", "alpha.example.com"), loaded.map { it.domain })

        val cleared = reader.clearHistory()
        assertTrue(cleared.isEmpty())
        assertTrue(SharedPrefsDomainHistoryStore(context).loadHistory().isEmpty())
    }
}
