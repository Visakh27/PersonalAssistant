package com.personal.assistant.data.ipc

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import java.util.Calendar

data class BudgetExpenseItem(
    val id: Long,
    val title: String,
    val amount: Double,
    val isIncome: Boolean,
    val timestamp: Long,
    val categoryId: Long?
)

data class BudgetCategoryItem(
    val id: Long,
    val name: String,
    val maxLimit: Double,
    val allocatedAmount: Double
)

data class MonthlyExpenseSummary(
    val year: Int,
    val month: Int,
    val totalExpense: Double,
    val expenseCount: Int
)

class BudgetIpcClient(private val context: Context) {

    companion object {
        private const val AUTHORITY = "com.example.budgettracker.provider"
        private val BASE_URI = Uri.parse("content://$AUTHORITY")
    }

    fun isProviderAvailable(): Boolean {
        return try {
            val cal = Calendar.getInstance()
            val summary = getMonthlySummary(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
            summary != null
        } catch (_: Exception) {
            false
        }
    }

    fun getMonthlySummary(year: Int, month: Int): MonthlyExpenseSummary? {
        val uri = BASE_URI.buildUpon()
            .appendPath("monthly_expenses")
            .appendQueryParameter("year", year.toString())
            .appendQueryParameter("month", month.toString())
            .build()

        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    MonthlyExpenseSummary(
                        year = c.getInt(c.getColumnIndexOrThrow("year")),
                        month = c.getInt(c.getColumnIndexOrThrow("month")),
                        totalExpense = c.getDouble(c.getColumnIndexOrThrow("totalExpense")),
                        expenseCount = c.getInt(c.getColumnIndexOrThrow("expenseCount"))
                    )
                } else null
            }
        }.getOrNull()
    }

    fun getCategories(): List<BudgetCategoryItem> {
        val uri = BASE_URI.buildUpon().appendPath("categories").build()
        val list = mutableListOf<BudgetCategoryItem>()
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idIdx = c.getColumnIndexOrThrow("id")
                val nameIdx = c.getColumnIndexOrThrow("name")
                val maxIdx = c.getColumnIndexOrThrow("maxLimit")
                val allocIdx = c.getColumnIndexOrThrow("allocatedAmount")
                while (c.moveToNext()) {
                    list.add(
                        BudgetCategoryItem(
                            id = c.getLong(idIdx),
                            name = c.getString(nameIdx),
                            maxLimit = c.getDouble(maxIdx),
                            allocatedAmount = c.getDouble(allocIdx)
                        )
                    )
                }
            }
        }
        return list
    }

    fun getExpensesBetween(startMs: Long, endMs: Long, categoryId: Long? = null): List<BudgetExpenseItem> {
        val builder = BASE_URI.buildUpon()
            .appendPath("expenses")
            .appendQueryParameter("startMs", startMs.toString())
            .appendQueryParameter("endMs", endMs.toString())
        if (categoryId != null) {
            builder.appendQueryParameter("categoryId", categoryId.toString())
        }
        val list = mutableListOf<BudgetExpenseItem>()
        runCatching {
            context.contentResolver.query(builder.build(), null, null, null, null)?.use { c ->
                val idIdx = c.getColumnIndexOrThrow("id")
                val titleIdx = c.getColumnIndexOrThrow("title")
                val amtIdx = c.getColumnIndexOrThrow("amount")
                val incIdx = c.getColumnIndexOrThrow("isIncome")
                val tsIdx = c.getColumnIndexOrThrow("timestamp")
                val catIdx = c.getColumnIndexOrThrow("categoryId")
                while (c.moveToNext()) {
                    list.add(
                        BudgetExpenseItem(
                            id = c.getLong(idIdx),
                            title = c.getString(titleIdx),
                            amount = c.getDouble(amtIdx),
                            isIncome = c.getInt(incIdx) == 1,
                            timestamp = c.getLong(tsIdx),
                            categoryId = if (c.isNull(catIdx)) null else c.getLong(catIdx)
                        )
                    )
                }
            }
        }
        return list
    }

    fun insertExpense(
        title: String,
        amount: Double,
        categoryName: String? = null,
        isIncome: Boolean = false,
        timestamp: Long = System.currentTimeMillis()
    ): Long? {
        val uri = BASE_URI.buildUpon().appendPath("expenses").build()
        val values = ContentValues().apply {
            put("title", title)
            put("amount", amount)
            put("isIncome", isIncome)
            put("timestamp", timestamp)
            if (!categoryName.isNullOrBlank()) {
                put("categoryName", categoryName)
            }
        }
        return runCatching {
            val inserted = context.contentResolver.insert(uri, values) ?: return null
            ContentUris.parseId(inserted)
        }.getOrNull()
    }

    fun deleteExpense(expenseId: Long): Boolean {
        val uri = ContentUris.withAppendedId(BASE_URI.buildUpon().appendPath("expenses").build(), expenseId)
        return runCatching {
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }
}
