package com.example.pricelistapp.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "customers",
    indices = [Index(value = ["name"], unique = true)]
)
data class CustomerEntity(
    @PrimaryKey
    val id: String = UlidGenerator.generate(),
    val name: String,
    val address: String? = null,
    @ColumnInfo(name = "contact_num")
    val contactNum: String? = null,
    val notes: String? = null,
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Int = 0,
    @ColumnInfo(name = "last_update_date")
    val lastUpdateDate: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "base_last_update_date")
    val baseLastUpdateDate: Long = 0L,
    @ColumnInfo(name = "local_changes")
    val localChanges: Boolean = true
)
