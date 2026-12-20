package com.abdullahaziz.logicheck.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReviewSheetDao {
    @Query("SELECT * FROM review_sheets ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<ReviewSheet>>

    @Query("SELECT * FROM review_sheets ORDER BY createdAt DESC, id DESC")
    suspend fun getAll(): List<ReviewSheet>

    @Query("SELECT * FROM review_sheets WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ReviewSheet?

    @Insert
    suspend fun insert(sheet: ReviewSheet): Long

    @Update
    suspend fun update(sheet: ReviewSheet)

    @Delete
    suspend fun delete(sheet: ReviewSheet)

    @Query("DELETE FROM review_sheets")
    suspend fun deleteAll()
}

@Dao
interface InventoryItemDao {
    @Query("SELECT * FROM inventory_items WHERE sheetId = :sheetId ORDER BY orderIndex ASC, id ASC")
    fun observeBySheet(sheetId: Long): Flow<List<InventoryItem>>

    @Query("SELECT * FROM inventory_items WHERE sheetId = :sheetId ORDER BY orderIndex ASC, id ASC")
    suspend fun getBySheet(sheetId: Long): List<InventoryItem>

    @Query("SELECT * FROM inventory_items ORDER BY sheetId ASC, orderIndex ASC, id ASC")
    suspend fun getAll(): List<InventoryItem>

    @Query("SELECT COALESCE(MAX(orderIndex), 0) FROM inventory_items WHERE sheetId = :sheetId")
    suspend fun getMaxOrderIndex(sheetId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: InventoryItem): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<InventoryItem>)

    @Update
    suspend fun update(item: InventoryItem)

    @Query("UPDATE inventory_items SET isCompleted = 0 WHERE sheetId = :sheetId")
    suspend fun clearCompleted(sheetId: Long)

    @Query("UPDATE inventory_items SET isCompleted = :completed WHERE id = :itemId")
    suspend fun setCompleted(itemId: Long, completed: Boolean)

    @Delete
    suspend fun delete(item: InventoryItem)

    @Query("DELETE FROM inventory_items WHERE sheetId = :sheetId")
    suspend fun deleteBySheet(sheetId: Long)

    @Query("DELETE FROM inventory_items")
    suspend fun deleteAll()
}

@Dao
interface DispatchPermitDao {
    @Query("SELECT * FROM dispatch_permits ORDER BY createdAt DESC, id DESC")
    fun observeAllPermits(): Flow<List<DispatchPermit>>

    @Query("SELECT * FROM dispatch_permits ORDER BY createdAt DESC, id DESC")
    suspend fun getAllPermits(): List<DispatchPermit>

    @Query("SELECT * FROM dispatch_permit_items WHERE permitId = :permitId ORDER BY id ASC")
    suspend fun getItemsForPermit(permitId: Long): List<DispatchPermitItem>

    @Query("SELECT * FROM dispatch_permit_items ORDER BY permitId ASC, id ASC")
    suspend fun getAllPermitItems(): List<DispatchPermitItem>

    @Insert
    suspend fun insertPermit(permit: DispatchPermit): Long

    @Insert
    suspend fun insertPermitItems(items: List<DispatchPermitItem>)

    @Transaction
    suspend fun insertPermitWithItems(permit: DispatchPermit, items: List<DispatchPermitItem>): Long {
        val permitId = insertPermit(permit)
        insertPermitItems(items.map { it.copy(permitId = permitId) })
        return permitId
    }

    @Delete
    suspend fun deletePermit(permit: DispatchPermit)

    @Query("DELETE FROM dispatch_permits")
    suspend fun deleteAll()
}
