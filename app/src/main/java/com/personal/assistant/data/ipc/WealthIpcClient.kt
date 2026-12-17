package com.personal.assistant.data.ipc

import android.content.Context
import android.net.Uri

data class WealthHoldingItem(
    val id: String,
    val name: String,
    val category: String,
    val role: String,
    val status: String,
    val currentValue: Double,
    val investedValue: Double,
    val platform: String
)

data class WealthGoalItem(
    val id: String,
    val targetDate: String,
    val category: String,
    val title: String,
    val targetMetric: String,
    val status: String
)

data class WealthDebtItem(
    val id: String,
    val name: String,
    val type: String,
    val monthlyEmi: Double,
    val interestRate: Double,
    val principalBalance: Double,
    val status: String
)

data class WealthSummary(
    val totalCurrentValue: Double,
    val totalInvestedValue: Double,
    val totalDebtPrincipal: Double,
    val totalMonthlyEmi: Double,
    val totalActiveSip: Double
)

class WealthIpcClient(private val context: Context) {

    companion object {
        private const val AUTHORITY = "com.futurewealth.provider"
        private val BASE_URI = Uri.parse("content://$AUTHORITY")
    }

    fun isProviderAvailable(): Boolean {
        return getSummary() != null
    }

    fun getSummary(): WealthSummary? {
        val uri = BASE_URI.buildUpon().appendPath("summary").build()
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    WealthSummary(
                        totalCurrentValue = c.getDouble(c.getColumnIndexOrThrow("total_current_value")),
                        totalInvestedValue = c.getDouble(c.getColumnIndexOrThrow("total_invested_value")),
                        totalDebtPrincipal = c.getDouble(c.getColumnIndexOrThrow("total_debt_principal")),
                        totalMonthlyEmi = c.getDouble(c.getColumnIndexOrThrow("total_monthly_emi")),
                        totalActiveSip = c.getDouble(c.getColumnIndexOrThrow("total_active_sip"))
                    )
                } else null
            }
        }.getOrNull()
    }

    fun getHoldings(): List<WealthHoldingItem> {
        val uri = BASE_URI.buildUpon().appendPath("holdings").build()
        val list = mutableListOf<WealthHoldingItem>()
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    list.add(
                        WealthHoldingItem(
                            id = c.getString(0) ?: "",
                            name = c.getString(1) ?: "",
                            category = c.getString(2) ?: "",
                            role = c.getString(3) ?: "",
                            status = c.getString(4) ?: "",
                            currentValue = c.getDouble(5),
                            investedValue = c.getDouble(6),
                            platform = c.getString(7) ?: ""
                        )
                    )
                }
            }
        }
        return list
    }

    fun getGoals(): List<WealthGoalItem> {
        val uri = BASE_URI.buildUpon().appendPath("goals").build()
        val list = mutableListOf<WealthGoalItem>()
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    list.add(
                        WealthGoalItem(
                            id = c.getString(0) ?: "",
                            targetDate = c.getString(1) ?: "",
                            category = c.getString(2) ?: "",
                            title = c.getString(3) ?: "",
                            targetMetric = c.getString(4) ?: "",
                            status = c.getString(5) ?: ""
                        )
                    )
                }
            }
        }
        return list
    }

    fun getDebts(): List<WealthDebtItem> {
        val uri = BASE_URI.buildUpon().appendPath("debts").build()
        val list = mutableListOf<WealthDebtItem>()
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    list.add(
                        WealthDebtItem(
                            id = c.getString(0) ?: "",
                            name = c.getString(1) ?: "",
                            type = c.getString(2) ?: "",
                            monthlyEmi = c.getDouble(3),
                            interestRate = c.getDouble(4),
                            principalBalance = c.getDouble(5),
                            status = c.getString(6) ?: ""
                        )
                    )
                }
            }
        }
        return list
    }
}
