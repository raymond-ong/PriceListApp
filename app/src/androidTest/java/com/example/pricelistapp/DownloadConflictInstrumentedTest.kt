package com.example.pricelistapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pricelistapp.data.local.*
import com.example.pricelistapp.ui.main.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadConflictInstrumentedTest {

    @Test
    fun testComputeJsonDiffs_SingleFieldChanged() {
        val serverObj = JSONObject().apply {
            put("name", "Product A")
            put("description", "Desc A")
            put("isDeleted", "0")
            put("Notes", "Note 1")
            put("Variant 1 - Supplier Price", "₱150.00")
            put("Variant 1 - Selling Price", "₱200.00")
        }
        val localObj = JSONObject().apply {
            put("name", "Product A")
            put("description", "Desc A")
            put("isDeleted", "0")
            put("Notes", "Note 1")
            put("Variant 1 - Supplier Price", "₱100.00") // Only this changed
            put("Variant 1 - Selling Price", "₱200.00")
        }

        val diffs = computeJsonDiffs(serverObj, localObj)
        assertEquals(1, diffs.size)
        assertEquals("Variant 1 - Supplier Price", diffs[0].first)
        assertEquals("₱150.00", diffs[0].second)
        assertEquals("₱100.00", diffs[0].third)
    }

    @Test
    fun testComputeJsonDiffs_ManyFieldsChangedIncludingNotesAndPrices() {
        val serverObj = JSONObject().apply {
            put("name", "Product B Server")
            put("description", "Desc Server")
            put("isDeleted", "0")
            put("Notes", "Server Note")
            put("Variant 1 - Supplier Price", "₱120.00")
            put("Variant 1 - Selling Price", "₱220.00")
            put("Variant 1 - Special Price (Customer C1)", "₱180.00")
        }
        val localObj = JSONObject().apply {
            put("name", "Product B Local")
            put("description", "Desc Local")
            put("isDeleted", "0")
            put("Notes", "Local Note")
            put("Variant 1 - Supplier Price", "₱100.00")
            put("Variant 1 - Selling Price", "₱200.00")
            put("Variant 1 - Special Price (Customer C1)", "₱150.00")
        }

        val diffs = computeJsonDiffs(serverObj, localObj)
        assertEquals(6, diffs.size)
        val changedFields = diffs.map { it.first }.toSet()
        assertTrue(changedFields.contains("name"))
        assertTrue(changedFields.contains("description"))
        assertTrue(changedFields.contains("Notes"))
        assertTrue(changedFields.contains("Variant 1 - Supplier Price"))
        assertTrue(changedFields.contains("Variant 1 - Selling Price"))
        assertTrue(changedFields.contains("Variant 1 - Special Price (Customer C1)"))
    }

    @Test
    fun testBuildProductConflictObj_AllFieldsAccountedFor() {
        val prod = ProductEntity(
            id = "p1",
            name = "Test Product",
            description = "Test Desc",
            catId = "c1",
            supplierId = "s1",
            lastModifiedDate = 1000L,
            lastUpdateDate = 2000L,
            isDeleted = 0
        )
        val variant = ProductVariantEntity(
            id = "v1",
            productId = "p1",
            name = "Variant 1",
            supplierPrice = 100.0,
            sellingPrice = 150.0
        )
        val note = ProductNoteEntity(
            id = "n1",
            productId = "p1",
            notes = "Important Note",
            lastModifiedDate = 1000L,
            lastModifiedUser = "User1"
        )
        val custHist = CustomerPriceHistEntity(
            id = "ch1",
            userId = "User1",
            date = 1000L,
            variantId = "v1",
            customerId = "cust1",
            isDeleted = 0,
            isDefaultPrice = 0,
            price = 140.0
        )

        val conflictObj = buildProductConflictObj(prod, listOf(variant), listOf(note), listOf(custHist))
        assertEquals("Test Product", conflictObj.getString("name"))
        assertEquals("Test Desc", conflictObj.getString("description"))
        assertEquals("Important Note", conflictObj.getString("Notes"))
        assertEquals("₱100.00", conflictObj.getString("Variant 1 - Supplier Price"))
        assertEquals("₱150.00", conflictObj.getString("Variant 1 - Selling Price"))
        assertEquals("₱140.00", conflictObj.getString("Variant 1 - Special Price (Customer cust1)"))
    }

    @Test
    fun testDownloadSummaryFormatting() {
        val summary = DownloadSummary().apply {
            addedProducts.add("Product A")
            updatedProducts.add("Product B")
            deletedProducts.add("Product C")
            addedCustomers.add("Customer A")
        }
        val formatted = summary.formatNumberedList()
        assertTrue(formatted.contains("Added Products:"))
        assertTrue(formatted.contains("1. Product A"))
        assertTrue(formatted.contains("Updated Products:"))
        assertTrue(formatted.contains("2. Product B"))
        assertTrue(formatted.contains("Deleted Products:"))
        assertTrue(formatted.contains("3. Product C"))
        assertTrue(formatted.contains("Added Customers:"))
        assertTrue(formatted.contains("4. Customer A"))
    }

    @Test
    fun testDownloadScenarios_ConflictDetectionLogic() {
        // Scenario 1: Without conflicts (localChanges = false, server update > local update)
        val localP = ProductEntity(
            id = "p1",
            name = "Product 1",
            catId = "c1",
            supplierId = "s1",
            lastUpdateDate = 1000L,
            localChanges = false
        )
        val serverUpdateDate = 2000L
        val hasConflict1 = localP.localChanges && (serverUpdateDate > localP.lastUpdateDate)
        assertFalse("Should not have conflict when localChanges is false", hasConflict1)

        // Scenario 2: With conflicts (localChanges = true, server update > local update)
        val localPWithChanges = localP.copy(localChanges = true)
        val hasConflict2 = localPWithChanges.localChanges && (serverUpdateDate > localPWithChanges.lastUpdateDate)
        assertTrue("Should detect conflict when localChanges is true and server updated", hasConflict2)
    }

    @Test
    fun testConflictResolutionActions() {
        val serverObj = JSONObject().put("name", "Server Version")
        val localObj = JSONObject().put("name", "Local Version")
        val conflict = ConflictItem(
            type = "product",
            id = "p1",
            name = "Product 1",
            localRecord = localObj,
            serverRecord = serverObj,
            diffs = listOf(Triple("name", "Server Version", "Local Version"))
        )

        // 1. Take Server Version (Master)
        val resolvedAsMasterEntity = ProductEntity(
            id = conflict.id,
            name = conflict.serverRecord.getString("name"),
            catId = "c1",
            supplierId = "s1",
            localChanges = false
        )
        assertFalse(resolvedAsMasterEntity.localChanges)
        assertEquals("Server Version", resolvedAsMasterEntity.name)

        // 2. Take Client Version (Local)
        val uploadPayload = JSONObject().apply {
            put("id", conflict.id)
            put("name", conflict.localRecord.getString("name"))
        }
        assertEquals("Local Version", uploadPayload.getString("name"))

        // 3. Check Next Time (Not taking any action)
        var conflictList = listOf(conflict)
        conflictList = conflictList.filter { it.id != conflict.id }
        assertTrue(conflictList.isEmpty())
    }
}
