package com.example.pricelistapp.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers WHERE is_deleted = 0 ORDER BY name ASC")
    fun getAllSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE is_deleted = 0 ORDER BY id DESC LIMIT 5")
    suspend fun getRecentSuppliers(): List<SupplierEntity>

    @Query("SELECT * FROM suppliers WHERE LOWER(name) = LOWER(:name) AND is_deleted = 0 LIMIT 1")
    suspend fun findSupplierByName(name: String): SupplierEntity?

    @Query("SELECT * FROM suppliers")
    suspend fun getAllSuppliersRaw(): List<SupplierEntity>

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun getSupplierByIdRaw(id: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: SupplierEntity)

    @Update
    suspend fun updateSupplier(supplier: SupplierEntity)
}
