package com.example.pricelistapp.data.local

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader

object DeterministicUlid {
    private const val SAMPLE_TIME = 1767225600000L // 2026-01-01 00:00:00 UTC

    fun generate(seed: String): String {
        val digest = java.security.MessageDigest.getInstance("MD5").digest(seed.toByteArray())
        val encoding = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        val sb = StringBuilder(26)
        var t = SAMPLE_TIME
        val timeChars = CharArray(10)
        for (i in 9 downTo 0) {
            timeChars[i] = encoding[(t % 32).toInt()]
            t /= 32
        }
        sb.append(String(timeChars))
        for (i in 0 until 16) {
            val byteVal = digest[i % digest.size].toInt() and 0xFF
            sb.append(encoding[byteVal % 32])
        }
        return sb.toString()
    }
}

object SampleDataInitializer {
    private const val TAG = "SampleDataInitializer"
    private const val SAMPLE_DATE_2026 = 1767225600000L // 2026-01-01 00:00:00 UTC

    suspend fun initializeDefaultCategories(context: Context, database: AppDatabase) {
        withContext(Dispatchers.IO) {
            try {
                val categoryDao = database.categoryDao()
                val jsonString = readJsonFromAssets(context, "SampleData.json") ?: return@withContext
                val jsonArray = JSONArray(jsonString)

                val categoryNames = mutableSetOf<String>()
                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.getJSONObject(i)
                    val categoryName = item.optString("Product Category").trim()
                    if (categoryName.isNotEmpty()) {
                        categoryNames.add(categoryName)
                    }
                }

                for (categoryName in categoryNames) {
                    val existing = categoryDao.findCategoryByName(categoryName)
                    if (existing == null) {
                        val catId = DeterministicUlid.generate("category:$categoryName")
                        val catEntity = CategoryEntity(
                            id = catId,
                            name = categoryName,
                            description = "Category for $categoryName"
                        )
                        try {
                            categoryDao.insertCategory(catEntity)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error inserting default category $categoryName", e)
                        }
                    }
                }
                Log.d(TAG, "Default categories initialized successfully.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize default categories", e)
            }
        }
    }

    suspend fun initializeSampleDataIfNeeded(context: Context, database: AppDatabase) {
        if (!SampleDataConfig.ENABLE_SAMPLE_DATA) {
            return
        }

        withContext(Dispatchers.IO) {
            try {
                val productDao = database.productDao()
                val existingProducts = productDao.getAllProductsWithVariants()
                if (existingProducts.isNotEmpty()) {
                    Log.d(TAG, "Database already contains products. Skipping sample data initialization.")
                    return@withContext
                }

                Log.d(TAG, "Loading sample data products, suppliers, customers from SampleData.json...")
                val jsonString = readJsonFromAssets(context, "SampleData.json") ?: return@withContext
                val jsonArray = JSONArray(jsonString)

                val categoryDao = database.categoryDao()
                val supplierDao = database.supplierDao()
                val customerDao = database.customerDao()
                val userDao = database.userDao()

                // Ensure a default user exists for price history
                val defaultUserName = "Sample Admin"
                val userId = DeterministicUlid.generate("user:$defaultUserName")
                var user = userDao.findUserByName(defaultUserName)
                if (user == null) {
                    user = User(
                        id = userId,
                        userName = defaultUserName,
                        lastLoginDate = SAMPLE_DATE_2026,
                        isDeleted = false
                    )
                    userDao.insertUser(user)
                }

                val supplierMap = mutableMapOf<String, String>() // name -> id
                val customerMap = mutableMapOf<String, String>() // name -> id

                val now = SAMPLE_DATE_2026

                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.getJSONObject(i)
                    val categoryName = item.optString("Product Category").trim()
                    val productName = item.optString("Product Name").trim()
                    val productDesc = item.optString("Product Description", "").trim()
                    val supplierName = item.optString("Product Supplier").trim()

                    if (categoryName.isEmpty() || productName.isEmpty() || supplierName.isEmpty()) {
                        continue
                    }

                    // 1. Get Category ID
                    val categoryEntity = categoryDao.findCategoryByName(categoryName)
                    val catId = categoryEntity?.id ?: run {
                        val fallbackId = DeterministicUlid.generate("category:$categoryName")
                        try {
                            categoryDao.insertCategory(CategoryEntity(id = fallbackId, name = categoryName, description = "Category for $categoryName"))
                        } catch (_: Exception) {}
                        fallbackId
                    }

                    // 2. Supplier
                    var supplierId = supplierMap[supplierName]
                    if (supplierId == null) {
                        supplierId = DeterministicUlid.generate("supplier:$supplierName")
                        val supEntity = SupplierEntity(
                            id = supplierId,
                            name = supplierName,
                            address = null,
                            contactNum = null,
                            notes = null,
                            isDeleted = 0,
                            lastUpdateDate = now,
                            baseLastUpdateDate = now,
                            localChanges = false
                        )
                        try {
                            supplierDao.insertSupplier(supEntity)
                        } catch (_: Exception) {}
                        supplierMap[supplierName] = supplierId
                    }

                    // 3. Product
                    val productId = DeterministicUlid.generate("product:$categoryName:$productName:$supplierName")
                    val productEntity = ProductEntity(
                        id = productId,
                        name = productName,
                        description = productDesc.ifEmpty { null },
                        catId = catId,
                        supplierId = supplierId,
                        lastModifiedDate = now,
                        isDeleted = 0,
                        lastUpdateDate = now,
                        baseLastUpdateDate = now,
                        localChanges = false
                    )
                    productDao.insertProduct(productEntity)

                    // 4. Variants
                    val variantsArray = item.optJSONArray("Variants")
                    if (variantsArray != null) {
                        for (vIdx in 0 until variantsArray.length()) {
                            val vObj = variantsArray.getJSONObject(vIdx)
                            val variantName = vObj.optString("Variant Name").trim()
                            val supplierPrice = vObj.optDouble("Supplier Price", 0.0)
                            val sellingPrice = vObj.optDouble("Selling Price", 0.0)

                            if (variantName.isEmpty()) continue

                            val variantId = DeterministicUlid.generate("variant:$productId:$variantName")
                            val variantEntity = ProductVariantEntity(
                                id = variantId,
                                productId = productId,
                                name = variantName,
                                supplierPrice = supplierPrice,
                                sellingPrice = sellingPrice
                            )
                            productDao.insertVariant(variantEntity)

                            // Supplier Price Hist
                            if (supplierPrice > 0.0) {
                                val supHist = SupplierPriceHistEntity(
                                    id = DeterministicUlid.generate("suphist:$variantId:$now"),
                                    userId = userId,
                                    date = now,
                                    variantId = variantId,
                                    price = supplierPrice
                                )
                                productDao.insertSupplierPriceHist(supHist)
                            }

                            // Default Selling Price Hist
                            if (sellingPrice > 0.0) {
                                val defaultCustHist = CustomerPriceHistEntity(
                                    id = DeterministicUlid.generate("custhist:default:$variantId:$now"),
                                    userId = userId,
                                    date = now,
                                    variantId = variantId,
                                    customerId = null,
                                    isDeleted = 0,
                                    isDefaultPrice = 1,
                                    price = sellingPrice
                                )
                                productDao.insertCustomerPriceHist(defaultCustHist)
                            }

                            // Custom Pricing
                            val customPricingArray = vObj.optJSONArray("Custom Pricing")
                            if (customPricingArray != null) {
                                for (cpIdx in 0 until customPricingArray.length()) {
                                    val cpObj = customPricingArray.getJSONObject(cpIdx)
                                    val customerName = cpObj.optString("Customer Name").trim()
                                    val customPrice = cpObj.optDouble("Custom Price", sellingPrice)
                                    if (customerName.isNotEmpty() && customPrice > 0.0) {
                                        var custId = customerMap[customerName]
                                        if (custId == null) {
                                            custId = DeterministicUlid.generate("customer:$customerName")
                                            val custEntity = CustomerEntity(
                                                id = custId,
                                                name = customerName,
                                                address = null,
                                                contactNum = null,
                                                notes = null,
                                                isDeleted = 0,
                                                lastUpdateDate = now,
                                                baseLastUpdateDate = now,
                                                localChanges = false
                                            )
                                            try {
                                                customerDao.insertCustomer(custEntity)
                                            } catch (_: Exception) {}
                                            customerMap[customerName] = custId
                                        }

                                        val custHist = CustomerPriceHistEntity(
                                            id = DeterministicUlid.generate("custhist:$custId:$variantId:$now"),
                                            userId = userId,
                                            date = now,
                                            variantId = variantId,
                                            customerId = custId,
                                            isDeleted = 0,
                                            isDefaultPrice = 0,
                                            price = customPrice
                                        )
                                        productDao.insertCustomerPriceHist(custHist)
                                    }
                                }
                            }
                        }
                    }
                }
                Log.d(TAG, "Sample data products, suppliers, customers loaded successfully.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load sample data", e)
            }
        }
    }

    private fun readJsonFromAssets(context: Context, fileName: String): String? {
        return try {
            val inputStream = context.assets.open(fileName)
            val reader = BufferedReader(InputStreamReader(inputStream))
            val sb = StringBuilder()
            var line: String? = reader.readLine()
            while (line != null) {
                sb.append(line).append("\n")
                line = reader.readLine()
            }
            reader.close()
            sb.toString()
        } catch (e: Exception) {
            Log.e(TAG, "Error reading $fileName from assets", e)
            null
        }
    }
}
