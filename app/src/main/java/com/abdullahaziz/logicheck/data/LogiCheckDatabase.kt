package com.abdullahaziz.logicheck.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ReviewSheet::class,
        InventoryItem::class,
        DispatchPermit::class,
        DispatchPermitItem::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LogiCheckDatabase : RoomDatabase() {
    abstract fun reviewSheetDao(): ReviewSheetDao
    abstract fun inventoryItemDao(): InventoryItemDao
    abstract fun dispatchPermitDao(): DispatchPermitDao

    companion object {
        @Volatile
        private var INSTANCE: LogiCheckDatabase? = null

        fun getInstance(context: Context): LogiCheckDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LogiCheckDatabase::class.java,
                    "logicheck_offline.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
