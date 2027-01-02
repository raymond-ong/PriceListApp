package com.example.pricelistapp.ui.main

import android.content.Context
import android.net.wifi.WifiManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.example.pricelistapp.data.local.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class NetworkSyncManager(private val context: Context) {
    private val nsdManager: NsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wifiManager?.createMulticastLock("bionicMulticastLock")?.apply {
                    setReferenceCounted(true)
                }
            }
            multicastLock?.acquire()
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Failed to acquire multicast lock", e)
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Failed to release multicast lock", e)
        }
    }

    fun getDeviceFriendlyInfo(): String {
        val manufacturer = Build.MANUFACTURER ?: ""
        val model = Build.MODEL ?: ""
        val deviceName = try {
            Settings.Global.getString(context.contentResolver, "device_name")
                ?: Settings.Secure.getString(context.contentResolver, "bluetooth_name")
        } catch (e: Exception) {
            ""
        }
        val namePart = if (!deviceName.isNullOrBlank()) deviceName else "$manufacturer $model"
        val specsPart = if (manufacturer.isNotBlank() || model.isNotBlank()) "($manufacturer - $model)" else ""
        return if (specsPart.isNotBlank()) "$namePart $specsPart".trim() else namePart
    }

    fun startServer(userName: String, onStatusChange: (Boolean, String) -> Unit) {
        stopServer()
        acquireMulticastLock()
        try {
            serverSocket = ServerSocket(0)
            val port = serverSocket!!.localPort
            
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = userName
                serviceType = "_bionicpricelist._tcp"
                this.port = port
            }

            registrationListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {
                    Log.d("NetworkSyncManager", "Service registered: ${nsdServiceInfo.serviceName}")
                    onStatusChange(true, "Server is listening on port $port (Service: ${nsdServiceInfo.serviceName})")
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.e("NetworkSyncManager", "Registration failed: $errorCode")
                    val msg = "Failed to start server: Missing local network permission"
                    onStatusChange(false, msg)
                    stopServer()
                }
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                    Log.d("NetworkSyncManager", "Service unregistered")
                }
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.e("NetworkSyncManager", "Unregistration failed: $errorCode")
                }
            }

            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)

            serverJob = scope.launch {
                while (isActive && serverSocket != null && !serverSocket!!.isClosed) {
                    try {
                        val clientSocket = serverSocket!!.accept()
                        launch(Dispatchers.IO) {
                            handleClientConnection(clientSocket)
                        }
                    } catch (e: Exception) {
                        if (isActive) {
                            Log.e("NetworkSyncManager", "Server accept error", e)
                        }
                        break
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Failed to start server", e)
            val msg = "Failed to start server: Missing local network permission"
            onStatusChange(false, msg)
            stopServer()
        }
    }

    private fun handleClientConnection(socket: Socket) {
        try {
            socket.soTimeout = 10000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(socket.getOutputStream(), true)
            val requestLine = reader.readLine()
            if (requestLine != null) {
                val jsonReq = JSONObject(requestLine)
                val action = jsonReq.optString("action")
                val db = AppDatabase.getInstance(context)

                when (action) {
                    "PING" -> {
                        val jsonResp = JSONObject().apply {
                            put("action", "PING")
                            put("result", "OK")
                        }
                        writer.println(jsonResp.toString())
                    }
                    "GET_SERVER_INFO" -> {
                        val deviceInfo = getDeviceFriendlyInfo()
                        val jsonResp = JSONObject().apply {
                            put("action", "GET_SERVER_INFO")
                            put("device_info", deviceInfo)
                        }
                        writer.println(jsonResp.toString())
                    }
                    "DOWNLOAD" -> {
                        val syncData = runBlocking { serializeDatabase(db) }
                        val jsonResp = JSONObject().apply {
                            put("action", "DOWNLOAD")
                            put("result", syncData)
                        }
                        writer.println(jsonResp.toString())
                    }
                    "UPLOAD_ALL" -> {
                        val clientUser = jsonReq.optString("client_user", "Client User")
                        val dataObj = jsonReq.optJSONObject("data") ?: JSONObject()
                        val conflictResult = runBlocking { processUploadAll(db, dataObj, clientUser) }
                        writer.println(conflictResult.toString())
                    }
                    "UPLOAD_PRODUCT", "UPLOAD_CUSTOMER", "UPLOAD_SUPPLIER" -> {
                        val clientUser = jsonReq.optString("client_user", "Client User")
                        val dataObj = jsonReq.optJSONObject("data") ?: JSONObject()
                        val masterLastUpdateTime = dataObj.optLong("master_last_update_time", 0L)
                        val uploadRes = runBlocking { processSingleUpload(db, action, dataObj, masterLastUpdateTime, clientUser) }
                        writer.println(uploadRes.toString())
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Error handling client connection", e)
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {}
        }
    }

    private suspend fun serializeDatabase(db: AppDatabase): JSONObject = withContext(Dispatchers.IO) {
        val products = db.productDao().getAllProductsWithVariantsRaw()
        val customers = db.customerDao().getAllCustomersRaw()
        val suppliers = db.supplierDao().getAllSuppliersRaw()

        val productsArray = JSONArray()
        for (pwv in products) {
            val pObj = JSONObject().apply {
                put("id", pwv.product.id)
                put("name", pwv.product.name)
                put("description", pwv.product.description ?: JSONObject.NULL)
                put("catId", pwv.product.catId)
                put("supplierId", pwv.product.supplierId)
                put("lastModifiedDate", pwv.product.lastModifiedDate)
                put("lastUpdateDate", pwv.product.lastUpdateDate)
                put("baseLastUpdateDate", if (pwv.product.baseLastUpdateDate != 0L) pwv.product.baseLastUpdateDate else pwv.product.lastUpdateDate)
                put("isDeleted", pwv.product.isDeleted)
                put("localChanges", pwv.product.localChanges)

                val variantsArray = JSONArray()
                val supHistArray = JSONArray()
                val custHistArray = JSONArray()

                for (v in pwv.variants) {
                    variantsArray.put(JSONObject().apply {
                        put("id", v.id)
                        put("productId", v.productId)
                        put("name", v.name)
                        put("supplierPrice", v.supplierPrice)
                        put("sellingPrice", v.sellingPrice)
                    })

                    val supHists = db.productDao().getSupplierPriceHistoryForVariant(v.id)
                    for (sh in supHists) {
                        supHistArray.put(JSONObject().apply {
                            put("id", sh.id)
                            put("userId", sh.userId)
                            put("date", sh.date)
                            put("variantId", sh.variantId)
                            put("price", sh.price)
                        })
                    }

                    val custHists = db.productDao().getCustomerPriceHistoryForVariant(v.id)
                    for (ch in custHists) {
                        custHistArray.put(JSONObject().apply {
                            put("id", ch.id)
                            put("userId", ch.userId)
                            put("date", ch.date)
                            put("variantId", ch.variantId)
                            put("customerId", ch.customerId ?: JSONObject.NULL)
                            put("isDeleted", ch.isDeleted)
                            put("isDefaultPrice", ch.isDefaultPrice)
                            put("price", ch.price)
                        })
                    }
                }
                val notesArray = JSONArray()
                val notes = db.productDao().getNotesForProduct(pwv.product.id)
                for (n in notes) {
                    notesArray.put(JSONObject().apply {
                        put("id", n.id)
                        put("productId", n.productId)
                        put("notes", n.notes)
                        put("lastModifiedDate", n.lastModifiedDate)
                        put("lastModifiedUser", n.lastModifiedUser)
                    })
                }
                put("variants", variantsArray)
                put("supplierPriceHist", supHistArray)
                put("customerPriceHist", custHistArray)
                put("productNotes", notesArray)
            }
            productsArray.put(pObj)
        }

        val customersArray = JSONArray()
        for (c in customers) {
            customersArray.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("address", c.address ?: JSONObject.NULL)
                put("contactNum", c.contactNum ?: JSONObject.NULL)
                put("notes", c.notes ?: JSONObject.NULL)
                put("isDeleted", c.isDeleted)
                put("lastUpdateDate", c.lastUpdateDate)
                put("baseLastUpdateDate", if (c.baseLastUpdateDate != 0L) c.baseLastUpdateDate else c.lastUpdateDate)
                put("localChanges", c.localChanges)
            })
        }

        val suppliersArray = JSONArray()
        for (s in suppliers) {
            suppliersArray.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("address", s.address ?: JSONObject.NULL)
                put("contactNum", s.contactNum ?: JSONObject.NULL)
                put("notes", s.notes ?: JSONObject.NULL)
                put("isDeleted", s.isDeleted)
                put("lastUpdateDate", s.lastUpdateDate)
                put("baseLastUpdateDate", if (s.baseLastUpdateDate != 0L) s.baseLastUpdateDate else s.lastUpdateDate)
                put("localChanges", s.localChanges)
            })
        }

        JSONObject().apply {
            put("products", productsArray)
            put("customers", customersArray)
            put("suppliers", suppliersArray)
        }
    }

    private fun showToast(message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun serializeProduct(db: AppDatabase, productId: String): JSONObject? {
        val pwv = db.productDao().getAllProductsWithVariantsRaw().find { it.product.id == productId } ?: return null
        val p = pwv.product
        val pObj = JSONObject().apply {
            put("id", p.id)
            put("name", p.name)
            put("description", p.description ?: JSONObject.NULL)
            put("catId", p.catId)
            put("supplierId", p.supplierId)
            put("lastModifiedDate", p.lastModifiedDate)
            put("lastUpdateDate", p.lastUpdateDate)
            put("baseLastUpdateDate", if (p.baseLastUpdateDate != 0L) p.baseLastUpdateDate else p.lastUpdateDate)
            put("isDeleted", p.isDeleted)
            put("localChanges", p.localChanges)

            val variantsArray = JSONArray()
            val supHistArray = JSONArray()
            val custHistArray = JSONArray()

            for (v in pwv.variants) {
                variantsArray.put(JSONObject().apply {
                    put("id", v.id)
                    put("productId", v.productId)
                    put("name", v.name)
                    put("supplierPrice", v.supplierPrice)
                    put("sellingPrice", v.sellingPrice)
                })

                val supHists = db.productDao().getSupplierPriceHistoryForVariant(v.id)
                for (sh in supHists) {
                    supHistArray.put(JSONObject().apply {
                        put("id", sh.id)
                        put("userId", sh.userId)
                        put("date", sh.date)
                        put("variantId", sh.variantId)
                        put("price", sh.price)
                    })
                }

                val custHists = db.productDao().getCustomerPriceHistoryForVariant(v.id)
                for (ch in custHists) {
                    custHistArray.put(JSONObject().apply {
                        put("id", ch.id)
                        put("userId", ch.userId)
                        put("date", ch.date)
                        put("variantId", ch.variantId)
                        put("customerId", ch.customerId ?: JSONObject.NULL)
                        put("isDeleted", ch.isDeleted)
                        put("isDefaultPrice", ch.isDefaultPrice)
                        put("price", ch.price)
                    })
                }
            }
            val notesArray = JSONArray()
            val notes = db.productDao().getNotesForProduct(p.id)
            for (n in notes) {
                notesArray.put(JSONObject().apply {
                    put("id", n.id)
                    put("productId", n.productId)
                    put("notes", n.notes)
                    put("lastModifiedDate", n.lastModifiedDate)
                    put("lastModifiedUser", n.lastModifiedUser)
                })
            }
            put("variants", variantsArray)
            put("supplierPriceHist", supHistArray)
            put("customerPriceHist", custHistArray)
            put("productNotes", notesArray)
        }
        return pObj
    }

    private suspend fun processUploadAll(db: AppDatabase, dataObj: JSONObject, clientUser: String): JSONObject = withContext(Dispatchers.IO) {
        val prodDao = db.productDao()
        val custDao = db.customerDao()
        val suppDao = db.supplierDao()

        val conflictProducts = JSONArray()
        val conflictCustomers = JSONArray()
        val conflictSuppliers = JSONArray()

        val prodList = mutableListOf<Triple<String, Int, String>>()
        val custList = mutableListOf<Triple<String, Int, String>>()
        val suppList = mutableListOf<Triple<String, Int, String>>()

        // Products
        val prodsArr = dataObj.optJSONArray("products") ?: JSONArray()
        for (i in 0 until prodsArr.length()) {
            val pObj = prodsArr.getJSONObject(i)
            val id = pObj.getString("id")
            val isDeleted = pObj.optInt("isDeleted", 0)
            val clientLastUpdate = pObj.optLong("lastUpdateDate", 0L)
            val clientBaseUpdate = pObj.optLong("baseLastUpdateDate", clientLastUpdate)
            val existingP = prodDao.getAllProductsRaw().find { it.id == id }
            if (existingP != null && clientBaseUpdate != 0L && existingP.lastUpdateDate != 0L && existingP.lastUpdateDate > clientBaseUpdate) {
                val masterPObj = serializeProduct(db, existingP.id) ?: JSONObject().apply {
                    put("id", existingP.id)
                    put("name", existingP.name)
                    put("description", existingP.description ?: JSONObject.NULL)
                    put("catId", existingP.catId)
                    put("supplierId", existingP.supplierId)
                    put("lastModifiedDate", existingP.lastModifiedDate)
                    put("lastUpdateDate", existingP.lastUpdateDate)
                    put("isDeleted", existingP.isDeleted)
                    put("localChanges", existingP.localChanges)
                }
                conflictProducts.put(masterPObj)
            } else {
                val entity = ProductEntity(
                    id = id,
                    name = pObj.getString("name"),
                    description = if (pObj.has("description") && !pObj.isNull("description")) pObj.getString("description") else null,
                    catId = pObj.getString("catId"),
                    supplierId = pObj.getString("supplierId"),
                    lastModifiedDate = pObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                    isDeleted = isDeleted,
                    lastUpdateDate = pObj.optLong("lastUpdateDate", System.currentTimeMillis()),
                    localChanges = false
                )
                prodDao.insertProduct(entity)
                val variantsArr = pObj.optJSONArray("variants") ?: JSONArray()
                prodDao.deleteVariantsForProduct(id)
                for (vIdx in 0 until variantsArr.length()) {
                    val vObj = variantsArr.getJSONObject(vIdx)
                    val vEntity = ProductVariantEntity(
                        id = vObj.getString("id"),
                        productId = id,
                        name = vObj.getString("name"),
                        supplierPrice = vObj.getDouble("supplierPrice"),
                        sellingPrice = vObj.getDouble("sellingPrice")
                    )
                    prodDao.insertVariant(vEntity)
                }
                val supHistArr = pObj.optJSONArray("supplierPriceHist") ?: JSONArray()
                for (hIdx in 0 until supHistArr.length()) {
                    val hObj = supHistArr.getJSONObject(hIdx)
                    prodDao.insertSupplierPriceHist(SupplierPriceHistEntity(
                        id = hObj.getString("id"),
                        userId = hObj.getString("userId"),
                        date = hObj.getLong("date"),
                        variantId = hObj.getString("variantId"),
                        price = hObj.getDouble("price")
                    ))
                }
                val custHistArr = pObj.optJSONArray("customerPriceHist") ?: JSONArray()
                for (hIdx in 0 until custHistArr.length()) {
                    val hObj = custHistArr.getJSONObject(hIdx)
                    prodDao.insertCustomerPriceHist(CustomerPriceHistEntity(
                        id = hObj.getString("id"),
                        userId = hObj.getString("userId"),
                        date = hObj.getLong("date"),
                        variantId = hObj.getString("variantId"),
                        customerId = if (hObj.has("customerId") && !hObj.isNull("customerId")) hObj.getString("customerId") else null,
                        isDeleted = hObj.optInt("isDeleted", 0),
                        isDefaultPrice = hObj.optInt("isDefaultPrice", 0),
                        price = hObj.getDouble("price")
                    ))
                }
                val notesArr = pObj.optJSONArray("productNotes") ?: JSONArray()
                prodDao.deleteNotesForProduct(id)
                for (nIdx in 0 until notesArr.length()) {
                    val nObj = notesArr.getJSONObject(nIdx)
                    prodDao.insertProductNote(ProductNoteEntity(
                        id = nObj.getString("id"),
                        productId = id,
                        notes = nObj.getString("notes"),
                        lastModifiedDate = nObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                        lastModifiedUser = nObj.getString("lastModifiedUser")
                    ))
                }
                prodList.add(Triple(id, isDeleted, "product"))
            }
        }

        // Customers
        val custsArr = dataObj.optJSONArray("customers") ?: JSONArray()
        for (i in 0 until custsArr.length()) {
            val cObj = custsArr.getJSONObject(i)
            val id = cObj.getString("id")
            val isDeleted = cObj.optInt("isDeleted", 0)
            val clientLastUpdate = cObj.optLong("lastUpdateDate", 0L)
            val clientBaseUpdate = cObj.optLong("baseLastUpdateDate", clientLastUpdate)
            val existingC = custsArrRaw(custDao, id)
            if (existingC != null && clientBaseUpdate != 0L && existingC.lastUpdateDate != 0L && existingC.lastUpdateDate > clientBaseUpdate) {
                val masterCObj = JSONObject().apply {
                    put("id", existingC.id)
                    put("name", existingC.name)
                    put("address", existingC.address ?: JSONObject.NULL)
                    put("contactNum", existingC.contactNum ?: JSONObject.NULL)
                    put("notes", existingC.notes ?: JSONObject.NULL)
                    put("isDeleted", existingC.isDeleted)
                    put("lastUpdateDate", existingC.lastUpdateDate)
                    put("localChanges", existingC.localChanges)
                }
                conflictCustomers.put(masterCObj)
            } else {
                val entity = CustomerEntity(
                    id = id,
                    name = cObj.getString("name"),
                    address = if (cObj.has("address") && !cObj.isNull("address")) cObj.getString("address") else null,
                    contactNum = if (cObj.has("contactNum") && !cObj.isNull("contactNum")) cObj.getString("contactNum") else null,
                    notes = if (cObj.has("notes") && !cObj.isNull("notes")) cObj.getString("notes") else null,
                    isDeleted = isDeleted,
                    lastUpdateDate = cObj.optLong("lastUpdateDate", System.currentTimeMillis()),
                    localChanges = false
                )
                custDao.insertCustomer(entity)
                custList.add(Triple(id, isDeleted, "customer"))
            }
        }

        // Suppliers
        val suppsArr = dataObj.optJSONArray("suppliers") ?: JSONArray()
        for (i in 0 until suppsArr.length()) {
            val sObj = suppsArr.getJSONObject(i)
            val id = sObj.getString("id")
            val isDeleted = sObj.optInt("isDeleted", 0)
            val clientLastUpdate = sObj.optLong("lastUpdateDate", 0L)
            val clientBaseUpdate = sObj.optLong("baseLastUpdateDate", clientLastUpdate)
            val existingS = suppsArrRaw(suppDao, id)
            if (existingS != null && clientBaseUpdate != 0L && existingS.lastUpdateDate != 0L && existingS.lastUpdateDate > clientBaseUpdate) {
                val masterSObj = JSONObject().apply {
                    put("id", existingS.id)
                    put("name", existingS.name)
                    put("address", existingS.address ?: JSONObject.NULL)
                    put("contactNum", existingS.contactNum ?: JSONObject.NULL)
                    put("notes", existingS.notes ?: JSONObject.NULL)
                    put("isDeleted", existingS.isDeleted)
                    put("lastUpdateDate", existingS.lastUpdateDate)
                    put("localChanges", existingS.localChanges)
                }
                conflictSuppliers.put(masterSObj)
            } else {
                val entity = SupplierEntity(
                    id = id,
                    name = sObj.getString("name"),
                    address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                    contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                    notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                    isDeleted = isDeleted,
                    lastUpdateDate = cObjOptLong(sObj, "lastUpdateDate"), // fallback
                    localChanges = false
                )
                suppDao.insertSupplier(entity)
                suppList.add(Triple(id, isDeleted, "supplier"))
            }
        }

        if (prodList.isNotEmpty() || custList.isNotEmpty() || suppList.isNotEmpty()) {
            PendingUploadState.recordUploadAll(clientUser, prodList, custList, suppList)
            val msg = buildString {
                append("Received updates from $clientUser: ")
                val parts = mutableListOf<String>()
                if (prodList.isNotEmpty()) parts.add("${prodList.size} product changes")
                if (custList.isNotEmpty()) parts.add("${custList.size} customer changes")
                if (suppList.isNotEmpty()) parts.add("${suppList.size} supplier changes")
                append(parts.joinToString(", "))
            }
            showToast(msg)
        }

        val hasConflicts = conflictProducts.length() > 0 || conflictCustomers.length() > 0 || conflictSuppliers.length() > 0
        JSONObject().apply {
            put("action", "UPLOAD_ALL")
            put("result", if (hasConflicts) "OK_WITH_CONFLICTS" else "OK")
            val conflictsObj = JSONObject().apply {
                put("products", conflictProducts)
                put("customers", conflictCustomers)
                put("suppliers", conflictSuppliers)
            }
            put("conflicts", conflictsObj)
        }
    }

    private fun cObjOptLong(obj: JSONObject, key: String): Long {
        return obj.optLong(key, System.currentTimeMillis())
    }

    private suspend fun custsArrRaw(dao: CustomerDao, id: String): CustomerEntity? {
        return dao.getAllCustomersRaw().find { it.id == id }
    }

    private suspend fun suppsArrRaw(dao: SupplierDao, id: String): SupplierEntity? {
        return dao.getAllSuppliersRaw().find { it.id == id }
    }

    private suspend fun processSingleUpload(db: AppDatabase, action: String, dataObj: JSONObject, masterLastUpdateTime: Long, clientUser: String): JSONObject = withContext(Dispatchers.IO) {
        val id = dataObj.getString("id")
        val isDeleted = dataObj.optInt("isDeleted", 0)
        val prodDao = db.productDao()
        val custDao = db.customerDao()
        val suppDao = db.supplierDao()

        var currentLastUpdate = 0L
        when (action) {
            "UPLOAD_PRODUCT" -> {
                val existing = prodDao.getAllProductsRaw().find { it.id == id }
                if (existing != null) currentLastUpdate = existing.lastUpdateDate
            }
            "UPLOAD_CUSTOMER" -> {
                val existing = custsArrRaw(custDao, id)
                if (existing != null) currentLastUpdate = existing.lastUpdateDate
            }
            "UPLOAD_SUPPLIER" -> {
                val existing = suppsArrRaw(suppDao, id)
                if (existing != null) currentLastUpdate = existing.lastUpdateDate
            }
        }

        if (masterLastUpdateTime != 0L && currentLastUpdate != 0L && masterLastUpdateTime != currentLastUpdate) {
            val entityName = when (action) {
                "UPLOAD_PRODUCT" -> "product"
                "UPLOAD_CUSTOMER" -> "customer"
                else -> "supplier"
            }
            return@withContext JSONObject().apply {
                put("action", action)
                put("result", "NG")
                put("error", "Master device has recently updated $entityName. Please Download again")
            }
        }

        // Apply update
        when (action) {
            "UPLOAD_PRODUCT" -> {
                val entity = ProductEntity(
                    id = id,
                    name = dataObj.getString("name"),
                    description = if (dataObj.has("description") && !dataObj.isNull("description")) dataObj.getString("description") else null,
                    catId = dataObj.getString("catId"),
                    supplierId = dataObj.getString("supplierId"),
                    lastModifiedDate = dataObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                    isDeleted = isDeleted,
                    lastUpdateDate = System.currentTimeMillis(),
                    localChanges = false
                )
                prodDao.insertProduct(entity)
                val variantsArr = dataObj.optJSONArray("variants") ?: JSONArray()
                prodDao.deleteVariantsForProduct(id)
                for (vIdx in 0 until variantsArr.length()) {
                    val vObj = variantsArr.getJSONObject(vIdx)
                    val vEntity = ProductVariantEntity(
                        id = vObj.getString("id"),
                        productId = id,
                        name = vObj.getString("name"),
                        supplierPrice = vObj.getDouble("supplierPrice"),
                        sellingPrice = vObj.getDouble("sellingPrice")
                    )
                    prodDao.insertVariant(vEntity)
                }
                val supHistArr = dataObj.optJSONArray("supplierPriceHist") ?: JSONArray()
                for (hIdx in 0 until supHistArr.length()) {
                    val hObj = supHistArr.getJSONObject(hIdx)
                    prodDao.insertSupplierPriceHist(SupplierPriceHistEntity(
                        id = hObj.getString("id"),
                        userId = hObj.getString("userId"),
                        date = hObj.getLong("date"),
                        variantId = hObj.getString("variantId"),
                        price = hObj.getDouble("price")
                    ))
                }
                val custHistArr = dataObj.optJSONArray("customerPriceHist") ?: JSONArray()
                for (hIdx in 0 until custHistArr.length()) {
                    val hObj = custHistArr.getJSONObject(hIdx)
                    prodDao.insertCustomerPriceHist(CustomerPriceHistEntity(
                        id = hObj.getString("id"),
                        userId = hObj.getString("userId"),
                        date = hObj.getLong("date"),
                        variantId = hObj.getString("variantId"),
                        customerId = if (hObj.has("customerId") && !hObj.isNull("customerId")) hObj.getString("customerId") else null,
                        isDeleted = hObj.optInt("isDeleted", 0),
                        isDefaultPrice = hObj.optInt("isDefaultPrice", 0),
                        price = hObj.getDouble("price")
                    ))
                }
                val notesArr = dataObj.optJSONArray("productNotes") ?: JSONArray()
                prodDao.deleteNotesForProduct(id)
                for (nIdx in 0 until notesArr.length()) {
                    val nObj = notesArr.getJSONObject(nIdx)
                    prodDao.insertProductNote(ProductNoteEntity(
                        id = nObj.getString("id"),
                        productId = id,
                        notes = nObj.getString("notes"),
                        lastModifiedDate = nObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                        lastModifiedUser = nObj.getString("lastModifiedUser")
                    ))
                }
            }
            "UPLOAD_CUSTOMER" -> {
                val entity = CustomerEntity(
                    id = id,
                    name = dataObj.getString("name"),
                    address = if (dataObj.has("address") && !dataObj.isNull("address")) dataObj.getString("address") else null,
                    contactNum = if (dataObj.has("contactNum") && !dataObj.isNull("contactNum")) dataObj.getString("contactNum") else null,
                    notes = if (dataObj.has("notes") && !dataObj.isNull("notes")) dataObj.getString("notes") else null,
                    isDeleted = isDeleted,
                    lastUpdateDate = System.currentTimeMillis(),
                    localChanges = false
                )
                custDao.insertCustomer(entity)
            }
            "UPLOAD_SUPPLIER" -> {
                val entity = SupplierEntity(
                    id = id,
                    name = dataObj.getString("name"),
                    address = if (dataObj.has("address") && !dataObj.isNull("address")) dataObj.getString("address") else null,
                    contactNum = if (dataObj.has("contactNum") && !dataObj.isNull("contactNum")) dataObj.getString("contactNum") else null,
                    notes = if (dataObj.has("notes") && !dataObj.isNull("notes")) dataObj.getString("notes") else null,
                    isDeleted = isDeleted,
                    lastUpdateDate = System.currentTimeMillis(),
                    localChanges = false
                )
                suppDao.insertSupplier(entity)
            }
        }

        PendingUploadState.recordSingle(clientUser, action, id, isDeleted)
        val entityName = when (action) {
            "UPLOAD_PRODUCT" -> "product changes"
            "UPLOAD_CUSTOMER" -> "customer changes"
            else -> "supplier changes"
        }
        showToast("Received $entityName from $clientUser")

        JSONObject().apply {
            put("action", action)
            put("result", "OK")
        }
    }

    fun stopServer() {
        serverJob?.cancel()
        serverJob = null
        
        registrationListener?.let {
            try {
                nsdManager.unregisterService(it)
            } catch (e: Exception) {
                Log.e("NetworkSyncManager", "Error unregistering service", e)
            }
            registrationListener = null
        }

        serverSocket?.let {
            try {
                it.close()
            } catch (e: Exception) {
                Log.e("NetworkSyncManager", "Error closing server socket", e)
            }
            serverSocket = null
        }
        releaseMulticastLock()
    }

    fun startDiscovery(
        onServerFound: (NsdServiceInfo) -> Unit,
        onServerLost: (NsdServiceInfo) -> Unit
    ) {
        stopDiscovery()
        acquireMulticastLock()
        discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                Log.d("NetworkSyncManager", "Discovery started")
            }
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                Log.d("NetworkSyncManager", "Service found: ${serviceInfo.serviceName}")
                if (serviceInfo.serviceType.contains("_bionicpricelist")) {
                    nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            Log.e("NetworkSyncManager", "Resolve failed: $errorCode")
                        }
                        override fun onServiceResolved(resolvedService: NsdServiceInfo) {
                            Log.d("NetworkSyncManager", "Service resolved: ${resolvedService.serviceName} at ${resolvedService.host}:${resolvedService.port}")
                            onServerFound(resolvedService)
                        }
                    })
                }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                Log.d("NetworkSyncManager", "Service lost: ${serviceInfo.serviceName}")
                onServerLost(serviceInfo)
            }
            override fun onDiscoveryStopped(serviceType: String) {
                Log.d("NetworkSyncManager", "Discovery stopped")
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e("NetworkSyncManager", "Start discovery failed: $errorCode")
                stopDiscovery()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.e("NetworkSyncManager", "Stop discovery failed: $errorCode")
            }
        }
        try {
            nsdManager.discoverServices("_bionicpricelist._tcp", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Error starting discovery", e)
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (e: Exception) {
                Log.e("NetworkSyncManager", "Error stopping discovery", e)
            }
            discoveryListener = null
        }
        releaseMulticastLock()
    }

    suspend fun queryServerInfo(serviceInfo: NsdServiceInfo): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            val host = serviceInfo.host
            val port = serviceInfo.port
            if (host == null || port <= 0) {
                return@withContext Result.failure(Exception("Invalid server address or port"))
            }

            val socket = Socket(host, port)
            socket.soTimeout = 5000
            val writer = PrintWriter(socket.getOutputStream(), true)
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))

            val reqObj = JSONObject().apply {
                put("action", "GET_SERVER_INFO")
            }
            writer.println(reqObj.toString())

            val responseLine = reader.readLine()
            socket.close()

            if (responseLine.isNullOrBlank()) {
                return@withContext Result.failure(Exception("Empty response from server"))
            }

            val respObj = JSONObject(responseLine)
            val action = respObj.optString("action")
            val deviceInfo = respObj.optString("device_info", "")

            if (action == "GET_SERVER_INFO") {
                Result.success(Pair(serviceInfo.serviceName, deviceInfo))
            } else {
                Result.failure(Exception("Invalid response action: $action"))
            }
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Query server info failed", e)
            Result.failure(Exception("Failed to connect or retrieve server info: ${e.localizedMessage}"))
        }
    }

    suspend fun sendRequest(serviceInfo: NsdServiceInfo, requestJson: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val host = serviceInfo.host
            val port = serviceInfo.port
            if (host == null || port <= 0) {
                return@withContext Result.failure(Exception("Invalid server address or port"))
            }
            val socket = Socket()
            socket.connect(java.net.InetSocketAddress(host, port), 5000)
            socket.soTimeout = 5000
            val writer = PrintWriter(socket.getOutputStream(), true)
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))

            writer.println(requestJson.toString())
            val responseLine = reader.readLine()
            socket.close()

            if (responseLine.isNullOrBlank()) {
                return@withContext Result.failure(Exception("Empty response from server"))
            }
            Result.success(JSONObject(responseLine))
        } catch (e: Exception) {
            Log.e("NetworkSyncManager", "Send request failed", e)
            Result.failure(Exception("Communication error: ${e.localizedMessage}"))
        }
    }
}
