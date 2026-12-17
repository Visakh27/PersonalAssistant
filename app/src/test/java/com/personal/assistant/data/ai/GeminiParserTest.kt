package com.personal.assistant.data.ai

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiParserTest {

    @Test
    fun `parseIsoToMillis handles standard ISO formats`() {
        assertNotNull(GeminiClient.parseIsoToMillis("2026-12-20T09:30:00Z"))
        assertNotNull(GeminiClient.parseIsoToMillis("2026-12-20"))
        assertNull(GeminiClient.parseIsoToMillis(""))
    }
}
