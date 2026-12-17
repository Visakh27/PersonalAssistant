package com.personal.assistant.workers

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.personal.assistant.AssistantApplication
import com.personal.assistant.BuildConfig
import com.personal.assistant.data.ai.GeminiClient
import com.personal.assistant.data.ipc.BudgetIpcClient
import com.personal.assistant.data.ipc.WealthIpcClient
import com.personal.assistant.data.local.AssistantDatabase
import com.personal.assistant.data.local.HabitInsightEntity
import com.personal.assistant.data.local.SecurePrefs
import org.json.JSONArray
import java.util.Calendar

class HabitAnalysisWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val now = System.currentTimeMillis()
        val thirtyDaysAgo = now - 30L * 24L * 60L * 60L * 1000L

        val budgetClient = BudgetIpcClient(ctx)
        val wealthClient = WealthIpcClient(ctx)

        val cal = Calendar.getInstance()
        val monthly = budgetClient.getMonthlySummary(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
        val expenses = budgetClient.getExpensesBetween(thirtyDaysAgo, now).filter { !it.isIncome }
        val categories = budgetClient.getCategories()
        val wealthSummary = wealthClient.getSummary()

        val sevenDaysAgo = now - 7L * 24L * 60L * 60L * 1000L
        val last7dSpend = expenses.filter { it.timestamp >= sevenDaysAgo }.sumOf { it.amount }
        val prev7dSpend = expenses.filter { it.timestamp in (sevenDaysAgo - 7L * 86400_000L) until sevenDaysAgo }.sumOf { it.amount }

        val alerts = mutableListOf<String>()
        if (prev7dSpend > 0 && last7dSpend > prev7dSpend * 1.25) {
            val pct = ((last7dSpend - prev7dSpend) / prev7dSpend * 100).toInt()
            alerts.add("7-day spending is up $pct% vs prior week.")
        }

        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(28)
        val totalCategoryLimit = categories.sumOf { it.maxLimit }
        if (monthly != null && totalCategoryLimit > 0) {
            val projected = (monthly.totalExpense / dayOfMonth) * daysInMonth
            if (projected > totalCategoryLimit) {
                alerts.add("Projected monthly spend (₹${projected.toInt()}) exceeds total budget (₹${totalCategoryLimit.toInt()}).")
            }
        }

        val statsText = buildString {
            appendLine("Month spend so far: ₹${monthly?.totalExpense?.toInt() ?: 0} (${monthly?.expenseCount ?: 0} txns)")
            appendLine("Last 7d spend: ₹${last7dSpend.toInt()} | Prior 7d: ₹${prev7dSpend.toInt()}")
            appendLine("Total category budget limits: ₹${totalCategoryLimit.toInt()}")
            if (wealthSummary != null) {
                appendLine("Wealth: Current ₹${wealthSummary.totalCurrentValue.toInt()}, Debt ₹${wealthSummary.totalDebtPrincipal.toInt()}, Monthly SIP ₹${wealthSummary.totalActiveSip.toInt()}")
            }
            if (alerts.isNotEmpty()) {
                appendLine("Alerts: ${alerts.joinToString("; ")}")
            }
        }

        val aiSummary = GeminiClient().generateHabitBriefing(BuildConfig.GEMINI_API_KEY, statsText)
            ?: statsText.trim()

        AssistantDatabase.getInstance(ctx).habitInsightDao().insert(
            HabitInsightEntity(
                periodStart = thirtyDaysAgo,
                periodEnd = now,
                summary = aiSummary,
                alertsJson = JSONArray(alerts).toString(),
                createdAt = now
            )
        )

        postInsightNotification(ctx, aiSummary)
        return Result.success()
    }

    private fun postInsightNotification(context: Context, summary: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(context, AssistantApplication.CHANNEL_INSIGHTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Daily Spending Briefing")
            .setContentText(summary.lines().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setAutoCancel(true)
            .build()
        nm.notify(30_001, notif)
    }

    companion object {
        const val WORK_NAME = "habit_analysis_work"
    }
}
