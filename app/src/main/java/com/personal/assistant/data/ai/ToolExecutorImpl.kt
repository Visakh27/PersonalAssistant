package com.personal.assistant.data.ai

import android.content.Context
import com.personal.assistant.data.ipc.BudgetIpcClient
import com.personal.assistant.data.ipc.WealthIpcClient
import com.personal.assistant.data.local.AssistantDatabase
import com.personal.assistant.data.local.ReminderEntity
import com.personal.assistant.domain.ReminderScheduler
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class ToolExecutorImpl(private val context: Context) : AssistantToolExecutor {

    private val db = AssistantDatabase.getInstance(context)
    private val budgetClient = BudgetIpcClient(context)
    private val wealthClient = WealthIpcClient(context)

    override suspend fun execute(name: String, args: JSONObject): JSONObject {
        return when (name) {
            "search_messages" -> {
                val query = args.optString("query", "").trim()
                val items = if (query.isBlank()) emptyList() else db.ingestedItemDao().searchFts(query)
                val arr = JSONArray()
                items.forEach {
                    arr.put(JSONObject().apply {
                        put("source", it.source)
                        put("sender", it.sender)
                        put("title", it.title)
                        put("body", it.body)
                        put("timestamp", it.timestamp)
                    })
                }
                JSONObject().put("results", arr)
            }
            "get_budget_summary" -> {
                val cal = Calendar.getInstance()
                val year = args.optInt("year", cal.get(Calendar.YEAR))
                val month = args.optInt("month", cal.get(Calendar.MONTH) + 1)
                val summary = budgetClient.getMonthlySummary(year, month)
                if (summary == null) {
                    JSONObject().put("error", "Budget Tracker provider unavailable")
                } else {
                    JSONObject().apply {
                        put("year", summary.year)
                        put("month", summary.month)
                        put("totalExpense", summary.totalExpense)
                        put("expenseCount", summary.expenseCount)
                    }
                }
            }
            "get_recent_expenses" -> {
                val days = args.optInt("days", 14).coerceIn(1, 90)
                val now = System.currentTimeMillis()
                val start = now - days * 86_400_000L
                val list = budgetClient.getExpensesBetween(start, now)
                val arr = JSONArray()
                list.take(30).forEach {
                    arr.put(JSONObject().apply {
                        put("title", it.title)
                        put("amount", it.amount)
                        put("isIncome", it.isIncome)
                        put("timestamp", it.timestamp)
                    })
                }
                JSONObject().put("expenses", arr)
            }
            "get_wealth_snapshot" -> {
                val summary = wealthClient.getSummary()
                if (summary == null) {
                    JSONObject().put("error", "FutureWealth provider unavailable")
                } else {
                    JSONObject().apply {
                        put("totalCurrentValue", summary.totalCurrentValue)
                        put("totalInvestedValue", summary.totalInvestedValue)
                        put("totalDebtPrincipal", summary.totalDebtPrincipal)
                        put("totalMonthlyEmi", summary.totalMonthlyEmi)
                        put("totalActiveSip", summary.totalActiveSip)
                    }
                }
            }
            "create_reminder" -> {
                val title = args.optString("title", "Reminder")
                val dueIso = args.optString("due_at_iso", "")
                val dueMs = GeminiClient.parseIsoToMillis(dueIso) ?: (System.currentTimeMillis() + 3600_000L)
                val id = db.reminderDao().insert(
                    ReminderEntity(title = title, dueAt = dueMs, status = "pending")
                )
                ReminderScheduler.schedule(context, id, title, "", dueMs)
                JSONObject().put("created", true).put("id", id)
            }
            "log_expense" -> {
                val title = args.optString("title", "Expense")
                val amount = args.optDouble("amount", 0.0)
                val category = args.optString("category", "Other")
                val remoteId = budgetClient.insertExpense(title, amount, category)
                JSONObject().put("logged", remoteId != null).put("id", remoteId ?: -1)
            }
            else -> JSONObject().put("error", "Unknown tool: $name")
        }
    }
}
