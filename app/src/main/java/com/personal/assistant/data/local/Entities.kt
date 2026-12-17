package com.personal.assistant.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ingested_items",
    indices = [
        Index(value = ["contentHash"], unique = true),
        Index(value = ["timestamp"])
    ]
)
data class IngestedItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val source: String, // "SMS" | "NOTIFICATION" | "EMAIL"
    val sender: String,
    val title: String,
    val body: String,
    val timestamp: Long,
    val contentHash: String,
    val category: String = "unclassified",
    val isProcessed: Boolean = false
)

@Fts4(
    contentEntity = IngestedItem::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61
)
@Entity(tableName = "ingested_items_fts")
data class IngestedItemFts(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Long = 0,
    val sender: String,
    val title: String,
    val body: String
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val dueAt: Long,
    val priority: String = "normal",
    val sourceItemId: Long? = null,
    val status: String = "pending" // "pending" | "done" | "snoozed"
)

@Entity(tableName = "habit_insights")
data class HabitInsightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val periodStart: Long,
    val periodEnd: Long,
    val summary: String,
    val alertsJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey
    val key: String = "gmail",
    val lastImapUid: Long = 0L,
    val lastEmailSyncAt: Long = 0L
)

@Entity(tableName = "expense_logs")
data class ExpenseLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val remoteExpenseId: Long? = null,
    val title: String,
    val amount: Double,
    val category: String,
    val isIncome: Boolean = false,
    val confidence: Double,
    val status: String, // "auto_logged" | "pending_confirm" | "undone"
    val sourceItemId: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)
