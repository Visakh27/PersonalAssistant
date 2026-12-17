package com.personal.assistant.ingestion

import java.security.MessageDigest

object PreFilter {

    private val RELEVANT_KEYWORDS = listOf(
        "rs.", "rs ", "inr", "₹", "$", "usd", "debited", "credited", "spent",
        "paid", "payment", "upi", "vpa", "emi", "invoice", "bill", "due",
        "renew", "renewal", "subscription", "autopay", "appointment",
        "delivery", "arriving", "shipped", "remind", "statement", "card"
    )

    private val OTP_PATTERN = Regex(
        """\b(otp|one[- ]time[- ]password|verification code|auth code|login code)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ACCOUNT_OR_CARD_DIGITS = Regex("""\b\d{9,18}\b""")
    private val OTP_DIGITS = Regex("""\b(\d{4,8})\b(?=.*?(otp|code|verify|pin))""", RegexOption.IGNORE_CASE)
    private val AMOUNT_PATTERN = Regex("""(?:rs\.?|inr|₹|\$)\s*([0-9,]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)

    fun isRelevant(text: String): Boolean {
        val normalized = text.trim().lowercase()
        if (normalized.length < 8) return false
        if (OTP_PATTERN.containsMatchIn(normalized) &&
            !normalized.contains("debited") &&
            !normalized.contains("credited") &&
            !normalized.contains("spent") &&
            !normalized.contains("paid")
        ) {
            return false
        }
        return RELEVANT_KEYWORDS.any { normalized.contains(it) }
    }

    fun scrubPii(text: String): String {
        var scrubbed = ACCOUNT_OR_CARD_DIGITS.replace(text) { match ->
            val v = match.value
            if (v.length > 4) "XXXX${v.takeLast(4)}" else "XXXX"
        }
        scrubbed = OTP_DIGITS.replace(scrubbed, "[REDACTED_CODE]")
        return scrubbed.trim()
    }

    fun computeContentHash(
        sender: String,
        text: String,
        timestampMs: Long
    ): String {
        val fiveMinBucket = timestampMs / (5L * 60L * 1000L)
        val amountMatch = AMOUNT_PATTERN.find(text)?.groupValues?.getOrNull(1)?.replace(",", "")
        val key = if (amountMatch != null) {
            "amt:$amountMatch|bucket:$fiveMinBucket"
        } else {
            val normalizedText = text.lowercase().replace(Regex("\\s+"), " ").trim().take(160)
            "sender:${sender.lowercase().trim()}|text:$normalizedText|bucket:$fiveMinBucket"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
