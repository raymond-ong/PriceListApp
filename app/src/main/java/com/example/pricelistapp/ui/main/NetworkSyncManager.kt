package com.example.pricelistapp.ui.main

import android.content.Context
import android.net.wifi.WifiManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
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
            socket.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(socket.getOutputStream(), true)
            val requestLine = reader.readLine()
            if (requestLine != null) {
                val jsonReq = JSONObject(requestLine)
                val action = jsonReq.optString("action")
                if (action == "GET_SERVER_INFO") {
                    val deviceInfo = getDeviceFriendlyInfo()
                    val jsonResp = JSONObject().apply {
                        put("action", "GET_SERVER_INFO")
                        put("device_info", deviceInfo)
                    }
                    writer.println(jsonResp.toString())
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
}
