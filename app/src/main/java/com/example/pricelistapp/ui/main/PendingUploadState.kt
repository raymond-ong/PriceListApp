package com.example.pricelistapp.ui.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class ChangeSummary {
    var added by mutableStateOf(0)
    var updated by mutableStateOf(0)
    var deleted by mutableStateOf(0)
    val changedIds = mutableSetOf<String>()
    var version by mutableStateOf(0)

    val total: Int get() = added + updated + deleted

    fun record(id: String, isDeleted: Int) {
        changedIds.add(id)
        if (isDeleted == 1) deleted++ else updated++
        version++
    }

    fun clear() {
        added = 0
        updated = 0
        deleted = 0
        changedIds.clear()
        version++
    }
}

object PendingUploadState {
    var clientUserName by mutableStateOf<String?>(null)
        private set

    val productChanges = ChangeSummary()
    val customerChanges = ChangeSummary()
    val supplierChanges = ChangeSummary()

    val totalProductCount: Int get() = productChanges.total
    val totalCustomerSupplierCount: Int get() = customerChanges.total + supplierChanges.total

    fun recordUploadAll(userName: String?, prodList: List<Triple<String, Int, String>>, custsList: List<Triple<String, Int, String>>, suppsList: List<Triple<String, Int, String>>) {
        if (!userName.isNullOrBlank()) {
            clientUserName = userName
        }
        for ((id, isDel, _) in prodList) {
            productChanges.record(id, isDel)
        }
        for ((id, isDel, _) in custsList) {
            customerChanges.record(id, isDel)
        }
        for ((id, isDel, _) in suppsList) {
            supplierChanges.record(id, isDel)
        }
    }

    fun recordSingle(userName: String?, action: String, id: String, isDeleted: Int) {
        if (!userName.isNullOrBlank()) {
            clientUserName = userName
        }
        when (action) {
            "UPLOAD_PRODUCT" -> productChanges.record(id, isDeleted)
            "UPLOAD_CUSTOMER" -> customerChanges.record(id, isDeleted)
            "UPLOAD_SUPPLIER" -> supplierChanges.record(id, isDeleted)
        }
    }

    fun clearProducts() {
        productChanges.clear()
    }

    fun clearCustomersSuppliers() {
        customerChanges.clear()
        supplierChanges.clear()
    }

    fun clearAll() {
        clientUserName = null
        productChanges.clear()
        customerChanges.clear()
        supplierChanges.clear()
    }
}
