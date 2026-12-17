package com.personal.assistant.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class ExtractedTransaction(
    val title: String,
    val amount: Double,
    val category: String,
    val isIncome: Boolean,
    val confidence: Double
)

data class ExtractedReminder(
    val title: String,
    val dueAtMs: Long,
    val priority: String,
    val notes: String
)

data class ExtractionResult(
    val classification: String, // "transaction" | "reminder" | "both" | "ignore"
    val transaction: ExtractedTransaction? = null,
    val reminder: ExtractedReminder? = null
)

interface AssistantToolExecutor {
    suspend fun execute(name: String, args: JSONObject): JSONObject
}

class GeminiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val MODEL = "gemini-2.5-flash"
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun parseIsoToMillis(iso: String): Long? {
            if (iso.isBlank()) return null
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd"
            )
            for (p in patterns) {
                runCatching {
                    val sdf = SimpleDateFormat(p, Locale.US)
                    if (p.endsWith("'Z'")) sdf.timeZone = TimeZone.getTimeZone("UTC")
                    return sdf.parse(iso.trim())?.time
                }
            }
            return null
        }
    }

    suspend fun extractStructured(
        apiKey: String,
        source: String,
        sender: String,
        scrubbedText: String,
        categories: List<String>
    ): ExtractionResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext ExtractionResult("ignore")

        val nowIso = formatIsoNow()
        val catList = if (categories.isEmpty()) "Food, Transport, Bills, Shopping, Other" else categories.joinToString(", ")

        val prompt = """
            You are a personal finance and life assistant. Analyze this $source message from "$sender" (current time: $nowIso).
            Available budget categories: [$catList].
            Message: "$scrubbedText"

            Return ONLY valid JSON with this exact schema:
            {
              "classification": "transaction" | "reminder" | "both" | "ignore",
              "transaction": {
                "title": "short merchant or description",
                "amount": 0.0,
                "category": "one of the available categories",
                "isIncome": false,
                "confidence": 0.0
              } | null,
              "reminder": {
                "title": "short action item",
                "due_at_iso": "YYYY-MM-DDTHH:mm:ssZ",
                "priority": "low" | "normal" | "high",
                "notes": "optional context"
              } | null
            }
            Rules:
            - Ignore promotional offers, spam, or pure OTPs.
            - Set confidence between 0.0 and 1.0 based on how clear the amount & merchant are.
            - If a bill/renewal has a future due date, include a reminder.
        """.trimIndent()

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.1)
                put("responseMimeType", "application/json")
            })
        }

        val responseText = callGenerateContent(apiKey, body) ?: return@withContext ExtractionResult("ignore")
        parseExtractionJson(responseText)
    }

    suspend fun generateHabitBriefing(apiKey: String, statsSummary: String): String? =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) return@withContext null
            val prompt = """
                You are a concise personal finance coach. Based on these aggregated metrics, write a 3-bullet daily briefing (max 80 words total) with actionable nudges:
                $statsSummary
            """.trimIndent()

            val body = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }))
                put("generationConfig", JSONObject().put("temperature", 0.3))
            }
            callGenerateContent(apiKey, body)
        }

    suspend fun chatWithTools(
        apiKey: String,
        userMessage: String,
        toolExecutor: AssistantToolExecutor
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext "Gemini API key is missing. Add GEMINI_API_KEY to local.properties and rebuild."
        }

        val contents = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
            })
        }

        val tools = buildToolDeclarations()

        for (step in 0 until 4) {
            val requestBody = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put(
                        "text",
                        "You are a helpful personal finance & life assistant on the user's Android phone. Current time: ${formatIsoNow()}. Use the provided tools to answer questions accurately from the user's Budget Tracker, FutureWealth, and local message memory. Be concise."
                    )))
                })
                put("contents", contents)
                put("tools", tools)
            }

            val rawJson = callRaw(apiKey, requestBody)
                ?: return@withContext "Could not reach Gemini API. Check your internet connection and API key."

            val candidate = rawJson.optJSONArray("candidates")?.optJSONObject(0)
                ?: return@withContext "No response from Gemini."
            val content = candidate.optJSONObject("content") ?: break
            val parts = content.optJSONArray("parts") ?: break

            contents.put(content)

            val functionCalls = mutableListOf<JSONObject>()
            val textParts = mutableListOf<String>()

            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("functionCall")) {
                    functionCalls.add(p.getJSONObject("functionCall"))
                } else if (p.has("text")) {
                    textParts.add(p.getString("text"))
                }
            }

            if (functionCalls.isEmpty()) {
                return@withContext textParts.joinToString("\n").ifBlank { "Done." }
            }

            val responseParts = JSONArray()
            for (fc in functionCalls) {
                val fnName = fc.getString("name")
                val fnArgs = fc.optJSONObject("args") ?: JSONObject()
                val result = toolExecutor.execute(fnName, fnArgs)
                responseParts.put(JSONObject().apply {
                    put("functionResponse", JSONObject().apply {
                        put("name", fnName)
                        put("response", result)
                    })
                })
            }

            contents.put(JSONObject().apply {
                put("role", "user")
                put("parts", responseParts)
            })
        }

        "I completed the tool calls but didn't receive a final summary."
    }

    private fun buildToolDeclarations(): JSONArray {
        val declarations = JSONArray()
            .put(fnDecl("search_messages", "Search ingested SMS, notifications, and emails by keyword.", mapOf("query" to "string")))
            .put(fnDecl("get_budget_summary", "Get total expenses for a given year and month.", mapOf("year" to "integer", "month" to "integer")))
            .put(fnDecl("get_recent_expenses", "Get recent expenses from Budget Tracker for the last N days.", mapOf("days" to "integer")))
            .put(fnDecl("get_wealth_snapshot", "Get net worth, investments, debts, and active SIPs from FutureWealth.", emptyMap()))
            .put(fnDecl("create_reminder", "Create a scheduled reminder notification.", mapOf("title" to "string", "due_at_iso" to "string")))
            .put(fnDecl("log_expense", "Log a new expense into Budget Tracker.", mapOf("title" to "string", "amount" to "number", "category" to "string")))

        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    private fun fnDecl(name: String, description: String, params: Map<String, String>): JSONObject {
        val props = JSONObject()
        val required = JSONArray()
        params.forEach { (k, type) ->
            props.put(k, JSONObject().put("type", type.uppercase()))
            required.put(k)
        }
        return JSONObject().apply {
            put("name", name)
            put("description", description)
            if (params.isNotEmpty()) {
                put("parameters", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", props)
                    put("required", required)
                })
            }
        }
    }

    private fun callGenerateContent(apiKey: String, body: JSONObject): String? {
        val json = callRaw(apiKey, body) ?: return null
        return json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
    }

    private fun callRaw(apiKey: String, body: JSONObject): JSONObject? {
        val url = "$BASE_URL/$MODEL:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                JSONObject(raw)
            }
        }.getOrNull()
    }

    private fun parseExtractionJson(rawText: String): ExtractionResult {
        return runCatching {
            val cleaned = rawText.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val obj = JSONObject(cleaned)
            val classification = obj.optString("classification", "ignore")

            val txObj = obj.optJSONObject("transaction")
            val tx = if (txObj != null && txObj.optDouble("amount", 0.0) > 0.0) {
                ExtractedTransaction(
                    title = txObj.optString("title", "Expense").take(80),
                    amount = txObj.optDouble("amount", 0.0),
                    category = txObj.optString("category", "Other"),
                    isIncome = txObj.optBoolean("isIncome", false),
                    confidence = txObj.optDouble("confidence", 0.5)
                )
            } else null

            val remObj = obj.optJSONObject("reminder")
            val rem = if (remObj != null && remObj.optString("title").isNotBlank()) {
                val dueMs = parseIsoToMillis(remObj.optString("due_at_iso"))
                    ?: (System.currentTimeMillis() + 3600_000L)
                ExtractedReminder(
                    title = remObj.optString("title").take(100),
                    dueAtMs = dueMs,
                    priority = remObj.optString("priority", "normal"),
                    notes = remObj.optString("notes", "")
                )
            } else null

            ExtractionResult(classification, tx, rem)
        }.getOrDefault(ExtractionResult("ignore"))
    }

    private fun formatIsoNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

}
