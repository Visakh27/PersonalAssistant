package com.personal.assistant.ingestion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreFilterTest {

    @Test
    fun `isRelevant accepts financial SMS and rejects pure OTP`() {
        assertTrue(PreFilter.isRelevant("Rs. 450.00 debited from A/c XX1234 at Swiggy"))
        assertTrue(PreFilter.isRelevant("Your electricity bill of INR 1,240 is due on 20 Dec"))
        assertFalse(PreFilter.isRelevant("Your OTP for login is 482910. Do not share."))
        assertFalse(PreFilter.isRelevant("Hey, are we meeting at 5?"))
    }

    @Test
    fun `scrubPii masks long account numbers and OTP digits`() {
        val raw = "A/c 123456789012 debited for Rs 500. Use OTP 918273 to verify."
        val scrubbed = PreFilter.scrubPii(raw)
        assertFalse(scrubbed.contains("123456789012"))
        assertTrue(scrubbed.contains("XXXX9012"))
        assertFalse(scrubbed.contains("918273"))
    }

    @Test
    fun `computeContentHash deduplicates same amount within 5 minute bucket`() {
        val t1 = 1_700_000_100_000L
        val t2 = t1 + 60_000L
        val h1 = PreFilter.computeContentHash("HDFCBK", "Rs. 450.00 debited at Swiggy", t1)
        val h2 = PreFilter.computeContentHash("com.google.android.apps.nbu.paisa.user", "Paid ₹450.00 to Swiggy", t2)
        assertEquals(h1, h2)
    }
}
