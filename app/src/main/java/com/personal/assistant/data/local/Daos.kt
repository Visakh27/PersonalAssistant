package com.personal.assistant.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IngestedItemDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: IngestedItem): Long

    @Query("SELECT * FROM ingested_items ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<IngestedItem>>

    @Query("SELECT * FROM ingested_items WHERE isProcessed = 0 ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getUnprocessed(limit: Int = 20): List<IngestedItem>

    @Query("UPDATE ingested_items SET isProcessed = 1, category = :category WHERE id = :id")
    suspend fun markProcessed(id: Long, category: String)

    @Query("SELECT EXISTS(SELECT 1 FROM ingested_items WHERE contentHash = :hash)")
    suspend fun existsByHash(hash: String): Boolean

    @Query(
        """
        SELECT ingested_items.* FROM ingested_items
        JOIN ingested_items_fts ON ingested_items.id = ingested_items_fts.rowid
        WHERE ingested_items_fts MATCH :ftsQuery
        ORDER BY ingested_items.timestamp DESC
        LIMIT :limit
        """
    )
    suspend fun searchFts(ftsQuery: String, limit: Int = 20): List<IngestedItem>
}

@Dao
interface ReminderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Query("SELECT * FROM reminders WHERE status = 'pending' ORDER BY dueAt ASC")
    fun observePending(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE status = 'pending' ORDER BY dueAt ASC")
    suspend fun getPendingSync(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("UPDATE reminders SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("UPDATE reminders SET dueAt = :newDueAt, status = 'pending' WHERE id = :id")
    suspend fun snooze(id: Long, newDueAt: Long)
}

@Dao
interface HabitInsightDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(insight: HabitInsightEntity): Long

    @Query("SELECT * FROM habit_insights ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(): Flow<HabitInsightEntity?>

    @Query("SELECT * FROM habit_insights ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 10): Flow<List<HabitInsightEntity>>
}

@Dao
interface SyncStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String = "gmail"): SyncStateEntity?
}

@Dao
interface ExpenseLogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ExpenseLogEntity): Long

    @Query("SELECT * FROM expense_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 30): Flow<List<ExpenseLogEntity>>

    @Query("SELECT * FROM expense_logs WHERE id = :id")
    suspend fun getById(id: Long): ExpenseLogEntity?

    @Query("UPDATE expense_logs SET status = :status, remoteExpenseId = :remoteId WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, remoteId: Long?)
}
