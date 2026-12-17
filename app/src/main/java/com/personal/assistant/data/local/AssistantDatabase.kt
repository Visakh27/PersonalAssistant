package com.personal.assistant.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        IngestedItem::class,
        IngestedItemFts::class,
        ReminderEntity::class,
        HabitInsightEntity::class,
        SyncStateEntity::class,
        ExpenseLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AssistantDatabase : RoomDatabase() {
    abstract fun ingestedItemDao(): IngestedItemDao
    abstract fun reminderDao(): ReminderDao
    abstract fun habitInsightDao(): HabitInsightDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun expenseLogDao(): ExpenseLogDao

    companion object {
        const val DB_NAME = "assistant.db"

        @Volatile
        private var instance: AssistantDatabase? = null

        fun getInstance(context: Context): AssistantDatabase {
            return instance ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AssistantDatabase::class.java,
                    DB_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
