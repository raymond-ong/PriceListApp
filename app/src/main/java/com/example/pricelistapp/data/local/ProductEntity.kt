package com.example.pricelistapp.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "product")
data class ProductEntity(
    @PrimaryKey
    val id: String = UlidGenerator.generate(),
    val name: String,
    val description: String? = null,
    @ColumnInfo(name = "cat_id")
    val catId: String,
    @ColumnInfo(name = "supplier_id")
    val supplierId: String,
    @ColumnInfo(name = "last_modified_date")
    val lastModifiedDate: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "last_modified_user_id")
    val lastModifiedUserId: String? = null,
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Int = 0,
    @ColumnInfo(name = "last_update_date")
    val lastUpdateDate: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "base_last_update_date")
    val baseLastUpdateDate: Long = 0L,
    @ColumnInfo(name = "local_changes")
    val localChanges: Boolean = true
)
