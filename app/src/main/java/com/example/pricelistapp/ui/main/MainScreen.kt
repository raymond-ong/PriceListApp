package com.example.pricelistapp.ui.main

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import android.net.nsd.NsdServiceInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import com.example.pricelistapp.R
import com.example.pricelistapp.data.local.*
import com.example.pricelistapp.ui.login.UserRole
import org.json.JSONObject
import org.json.JSONArray

enum class MainTab(
    val title: String,
    val icon: ImageVector
) {
    SEARCH("Search", Icons.Default.Search),
    BROWSE("Browse", Icons.Default.AccountTree),
    PRODUCT("Product", Icons.Default.Book),
    ADD("Add", Icons.Default.Add),
    SETTINGS("Settings", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    user: User,
    currentRole: UserRole,
    onRoleChange: (UserRole) -> Unit,
    onLogout: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val syncManager = remember { NetworkSyncManager(context) }

    // Master state hoisted
    var isServerListening by remember { mutableStateOf(false) }
    var serverStatusMessage by remember { mutableStateOf("Server is not listening") }

    // Client state hoisted
    var connectedServerName by remember { mutableStateOf<String?>(null) }
    var connectedDeviceInfo by remember { mutableStateOf<String?>(null) }
    var connectedServiceInfo by remember { mutableStateOf<NsdServiceInfo?>(null) }

    var menuExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(MainTab.SEARCH) }
    var selectedProduct by remember { mutableStateOf<ProductWithVariants?>(null) }
    var productBackLabel by remember { mutableStateOf<String?>("Search") }
    var productBackAction: () -> Unit by remember { mutableStateOf({}) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val configuration = LocalConfiguration.current
    val isTenInchTablet = configuration.smallestScreenWidthDp >= 720

    var showAddDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val checkAndPingServer = {
        if (currentRole == UserRole.CLIENT) {
            if (connectedServiceInfo != null || connectedServerName != null || connectedDeviceInfo != null) {
                scope.launch {
                    val serviceInfo = connectedServiceInfo
                    if (serviceInfo == null || serviceInfo.host == null || serviceInfo.port <= 0) {
                        connectedServerName = null
                        connectedDeviceInfo = null
                        connectedServiceInfo = null
                    } else {
                        val requestJson = JSONObject().apply {
                            put("action", "PING")
                        }
                        val result = withTimeoutOrNull(5000L) {
                            syncManager.sendRequest(serviceInfo, requestJson)
                        }
                        if (result == null) {
                            connectedServerName = null
                            connectedDeviceInfo = null
                            connectedServiceInfo = null
                        } else {
                            result.onSuccess { resp ->
                                val action = resp.optString("action")
                                val respResult = resp.optString("result")
                                if (action == "PING" && respResult == "OK") {
                                    // OK
                                } else {
                                    connectedServerName = null
                                    connectedDeviceInfo = null
                                    connectedServiceInfo = null
                                }
                            }.onFailure {
                                connectedServerName = null
                                connectedDeviceInfo = null
                                connectedServiceInfo = null
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(selectedProduct?.product?.id, PendingUploadState.productChanges.total) {
        val currentSelectedId = selectedProduct?.product?.id
        if (currentSelectedId != null) {
            if (!PendingUploadState.productChanges.changedIds.contains(currentSelectedId)) {
                val db = AppDatabase.getInstance(context)
                val freshP = db.productDao().getAllProductsWithVariants().find { it.product.id == currentSelectedId }
                if (freshP != null) {
                    selectedProduct = freshP
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        ProductEventBus.events.collect {
            val currentSelectedId = selectedProduct?.product?.id
            if (currentSelectedId != null) {
                val db = AppDatabase.getInstance(context)
                val freshP = db.productDao().getAllProductsWithVariants().find { it.product.id == currentSelectedId }
                if (freshP != null) {
                    selectedProduct = freshP
                }
            }
        }
    }

    // Clean up server on app exit / destroy
    DisposableEffect(Unit) {
        onDispose {
            syncManager.stopServer()
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Image(
                        painter = painterResource(id = R.drawable.app_logo),
                        contentDescription = "App Logo",
                        modifier = Modifier
                            .height(32.dp),
                        contentScale = ContentScale.Fit
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        // Role Icon (left of username dropdown)
                        Icon(
                            imageVector = if (currentRole == UserRole.MASTER) Icons.Default.Star else Icons.Default.Person,
                            contentDescription = currentRole.displayName,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(end = 4.dp)
                        )

                        // User Dropdown Button
                        Box {
                            TextButton(
                                onClick = { menuExpanded = true }
                            ) {
                                Text(
                                    text = user.userName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "User Menu",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = "Device Role",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Row(
                                                    modifier = Modifier
                                                        .selectable(
                                                            selected = currentRole == UserRole.CLIENT,
                                                            onClick = { onRoleChange(UserRole.CLIENT) },
                                                            role = Role.RadioButton
                                                        )
                                                        .padding(end = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RadioButton(
                                                        selected = currentRole == UserRole.CLIENT,
                                                        onClick = null
                                                    )
                                                    Text("Client", modifier = Modifier.padding(start = 4.dp))
                                                }

                                                Row(
                                                    modifier = Modifier
                                                        .selectable(
                                                            selected = currentRole == UserRole.MASTER,
                                                            onClick = { onRoleChange(UserRole.MASTER) },
                                                            role = Role.RadioButton
                                                        ),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RadioButton(
                                                        selected = currentRole == UserRole.MASTER,
                                                        onClick = null
                                                    )
                                                    Text("Master", modifier = Modifier.padding(start = 4.dp))
                                                }
                                            }
                                        }
                                    },
                                    onClick = {}
                                )

                                HorizontalDivider()

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Logout",
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                            contentDescription = "Logout",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        PendingUploadState.clearAll()
                                        onLogout()
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (!isTenInchTablet) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    MainTab.entries.forEach { tab ->
                        val isSelected = selectedTab == tab
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.35f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessLow
                            ),
                            label = "iconScale"
                        )

                        NavigationBarItem(
                            selected = isSelected,
                            onClick = {
                                selectedTab = tab
                                if (tab == MainTab.SETTINGS) {
                                    checkAndPingServer()
                                }
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            icon = {
                                val badgeCount = when (tab) {
                                    MainTab.SEARCH -> PendingUploadState.totalProductCount
                                    MainTab.BROWSE -> PendingUploadState.totalProductCount + PendingUploadState.supplierChanges.total + PendingUploadState.customerChanges.total
                                    else -> 0
                                }
                                TabIconWithBadge(
                                    icon = tab.icon,
                                    title = tab.title,
                                    count = badgeCount,
                                    scale = iconScale
                                )
                            },
                            label = {
                                Text(
                                    text = tab.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            if (isTenInchTablet) {
                // 10-inch Tablet Layout: Navigation Rail on left, Split View (Left: Search/Browse, Right: Product Info)
                Row(modifier = Modifier.fillMaxSize()) {
                    NavigationRail(
                        modifier = Modifier.width(72.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        // Navigation rail items omitting PRODUCT
                        listOf(MainTab.SEARCH, MainTab.BROWSE, MainTab.ADD, MainTab.SETTINGS).forEach { tab ->
                            val isSelected = (tab == MainTab.SEARCH || tab == MainTab.BROWSE) && selectedTab == tab
                            NavigationRailItem(
                                selected = isSelected,
                                onClick = {
                                    when (tab) {
                                        MainTab.SEARCH, MainTab.BROWSE -> selectedTab = tab
                                        MainTab.ADD -> showAddDialog = true
                                        MainTab.SETTINGS -> {
                                            showSettingsDialog = true
                                            checkAndPingServer()
                                        }
                                        else -> {}
                                    }
                                },
                                icon = {
                                    val badgeCount = when (tab) {
                                        MainTab.SEARCH -> PendingUploadState.totalProductCount
                                        MainTab.BROWSE -> PendingUploadState.totalProductCount + PendingUploadState.supplierChanges.total + PendingUploadState.customerChanges.total
                                        else -> 0
                                    }
                                    TabIconWithBadge(
                                        icon = tab.icon,
                                        title = tab.title,
                                        count = badgeCount
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.title,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    // Split View: Left pane (Search or Browse), Right pane (Product Info)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                        ) {
                            when (selectedTab) {
                                MainTab.SEARCH -> SearchTabContent(
                                    user = user,
                                    currentRole = currentRole,
                                    selectedProduct = selectedProduct,
                                    onProductClick = { product ->
                                        selectedProduct = product
                                    }
                                )
                                MainTab.BROWSE -> BrowseTabContent(
                                    user = user,
                                    currentRole = currentRole,
                                    selectedProduct = selectedProduct,
                                    onProductClick = { product, _ ->
                                        selectedProduct = product
                                    }
                                )
                                else -> SearchTabContent(
                                    user = user,
                                    currentRole = currentRole,
                                    selectedProduct = selectedProduct,
                                    onProductClick = { product ->
                                        selectedProduct = product
                                    }
                                )
                            }
                        }

                        VerticalDivider(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(1.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Box(
                            modifier = Modifier
                                .weight(0.55f)
                                .fillMaxHeight()
                        ) {
                            ProductTabContent(
                                user = user,
                                currentRole = currentRole,
                                productWithVariants = selectedProduct,
                                backButtonLabel = null,
                                onBack = { selectedProduct = null },
                                onProductDeleted = { selectedProduct = null }
                            )
                        }
                    }
                }
            } else {
                // Phone / Small tablet layout (existing behavior)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            if (targetState.ordinal > initialState.ordinal) {
                                (fadeIn(animationSpec = tween(300)) + slideInHorizontally(animationSpec = tween(300)) { width -> width }) togetherWith
                                        (fadeOut(animationSpec = tween(300)) + slideOutHorizontally(animationSpec = tween(300)) { width -> -width })
                            } else {
                                (fadeIn(animationSpec = tween(300)) + slideInHorizontally(animationSpec = tween(300)) { width -> -width }) togetherWith
                                        (fadeOut(animationSpec = tween(300)) + slideOutHorizontally(animationSpec = tween(300)) { width -> width })
                            }
                        },
                        label = "TabTransition"
                    ) { tab ->
                        when (tab) {
                            MainTab.SEARCH -> SearchTabContent(
                                user = user,
                                currentRole = currentRole,
                                onProductClick = { product ->
                                    selectedProduct = product
                                    productBackLabel = "Search"
                                    productBackAction = { selectedTab = MainTab.SEARCH }
                                    selectedTab = MainTab.PRODUCT
                                }
                            )
                            MainTab.BROWSE -> BrowseTabContent(
                                user = user,
                                currentRole = currentRole,
                                onProductClick = { product, backLabel ->
                                    selectedProduct = product
                                    productBackLabel = backLabel
                                    productBackAction = { selectedTab = MainTab.BROWSE }
                                    selectedTab = MainTab.PRODUCT
                                }
                            )
                            MainTab.PRODUCT -> ProductTabContent(
                                user = user,
                                currentRole = currentRole,
                                productWithVariants = selectedProduct,
                                backButtonLabel = productBackLabel,
                                onBack = productBackAction,
                                onProductDeleted = { selectedProduct = null }
                            )
                            MainTab.ADD -> AddTabContent(
                                user = user,
                                currentRole = currentRole,
                                onSaveSuccess = {
                                    selectedTab = MainTab.SEARCH
                                }
                            )
                            MainTab.SETTINGS -> SettingsTabContent(
                                user = user,
                                currentRole = currentRole,
                                onRoleChange = onRoleChange,
                                syncManager = syncManager,
                                isServerListening = isServerListening,
                                onServerListeningChange = { isServerListening = it },
                                serverStatusMessage = serverStatusMessage,
                                onServerStatusMessageChange = { serverStatusMessage = it },
                                connectedServerName = connectedServerName,
                                onConnectedServerNameChange = { connectedServerName = it },
                                connectedDeviceInfo = connectedDeviceInfo,
                                onConnectedDeviceInfoChange = { connectedDeviceInfo = it },
                                connectedServiceInfo = connectedServiceInfo,
                                onConnectedServiceInfoChange = { connectedServiceInfo = it }
                            )
                        }
                    }
                }
            }
        }
    }

    // Dialog popup for Add
    if (showAddDialog) {
        Dialog(onDismissRequest = { showAddDialog = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f)
                    .padding(16.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Add Product",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showAddDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AddTabContent(
                            user = user,
                            currentRole = currentRole,
                            onSaveSuccess = {
                                showAddDialog = false
                            }
                        )
                    }
                }
            }
        }
    }

    // Dialog popup for Settings
    if (showSettingsDialog) {
        Dialog(onDismissRequest = { showSettingsDialog = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .padding(16.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { showSettingsDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsTabContent(
                        user = user,
                        currentRole = currentRole,
                        onRoleChange = onRoleChange,
                        syncManager = syncManager,
                        isServerListening = isServerListening,
                        onServerListeningChange = { isServerListening = it },
                        serverStatusMessage = serverStatusMessage,
                        onServerStatusMessageChange = { serverStatusMessage = it },
                        connectedServerName = connectedServerName,
                        onConnectedServerNameChange = { connectedServerName = it },
                        connectedDeviceInfo = connectedDeviceInfo,
                        onConnectedDeviceInfoChange = { connectedDeviceInfo = it },
                        connectedServiceInfo = connectedServiceInfo,
                        onConnectedServiceInfoChange = { connectedServiceInfo = it }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { showSettingsDialog = false },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

data class ConflictItem(
    val type: String, // "product", "customer", "supplier"
    val id: String,
    val name: String,
    val localRecord: JSONObject,
    val serverRecord: JSONObject,
    val diffs: List<Triple<String, String, String>>, // fieldName -> (ServerValue, LocalValue)
    var errorMessage: String? = null
)

@Composable
fun SettingsTabContent(
    user: User,
    currentRole: UserRole,
    onRoleChange: (UserRole) -> Unit,
    syncManager: NetworkSyncManager,
    isServerListening: Boolean,
    onServerListeningChange: (Boolean) -> Unit,
    serverStatusMessage: String,
    onServerStatusMessageChange: (String) -> Unit,
    connectedServerName: String?,
    onConnectedServerNameChange: (String?) -> Unit,
    connectedDeviceInfo: String?,
    onConnectedDeviceInfoChange: (String?) -> Unit,
    connectedServiceInfo: NsdServiceInfo?,
    onConnectedServiceInfoChange: (NsdServiceInfo?) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var showServerChooserDialog by remember { mutableStateOf(false) }
    val discoveredServers = remember { mutableStateListOf<NsdServiceInfo>() }
    var isConnecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Sync Dialogs state
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showUploadDialog by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var downloadConflicts by remember { mutableStateOf<List<ConflictItem>>(emptyList()) }
    var uploadConflicts by remember { mutableStateOf<List<ConflictItem>>(emptyList()) }
    var conflictPage by remember { mutableStateOf(1) }

    // Upload local changes summary
    var localChangesProducts by remember { mutableStateOf<List<ProductEntity>>(emptyList()) }
    var localChangesCustomers by remember { mutableStateOf<List<CustomerEntity>>(emptyList()) }
    var localChangesSuppliers by remember { mutableStateOf<List<SupplierEntity>>(emptyList()) }
    var isUploadListExpanded by remember { mutableStateOf(true) }
    var localChangesCount by remember { mutableStateOf(0) }
    val refreshLocalChangesCount: () -> Unit = {
        scope.launch {
            val db = AppDatabase.getInstance(context)
            val prods = db.productDao().getAllProductsRaw().filter { it.localChanges && it.isDeleted == 0 }
            val custs = db.customerDao().getAllCustomersRaw().filter { it.localChanges && it.isDeleted == 0 }
            val supps = db.supplierDao().getAllSuppliersRaw().filter { it.localChanges && it.isDeleted == 0 }
            localChangesCount = prods.size + custs.size + supps.size
            localChangesProducts = prods
            localChangesCustomers = custs
            localChangesSuppliers = supps
        }
    }

    LaunchedEffect(Unit) {
        refreshLocalChangesCount()
        ProductEventBus.events.collect {
            refreshLocalChangesCount()
        }
    }

    LaunchedEffect(uploadConflicts) {
        refreshLocalChangesCount()
    }

    // Close conflict confirmation dialog state
    var showCloseConflictConfirm by remember { mutableStateOf(false) }
    var pendingCloseType by remember { mutableStateOf<String?>(null) } // "download" or "upload"

    // Only stop discovery on dispose; keep master server running in background
    DisposableEffect(currentRole) {
        onDispose {
            syncManager.stopDiscovery()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings & Synchronization",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        // General Info
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Current User: ${user.userName}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Device Role",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .selectable(
                                selected = currentRole == UserRole.MASTER,
                                onClick = { onRoleChange(UserRole.MASTER) },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = currentRole == UserRole.MASTER,
                            onClick = null
                        )
                        Text("Master", modifier = Modifier.padding(start = 8.dp))
                    }

                    Row(
                        modifier = Modifier
                            .selectable(
                                selected = currentRole == UserRole.CLIENT,
                                onClick = { onRoleChange(UserRole.CLIENT) },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = currentRole == UserRole.CLIENT,
                            onClick = null
                        )
                        Text("Client", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }

        // A. For "master" role only
        if (currentRole == UserRole.MASTER) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Server Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isServerListening,
                            onCheckedChange = { checked ->
                                onServerListeningChange(checked)
                                if (checked) {
                                    syncManager.startServer(userName = user.userName) { listening, msg ->
                                        onServerListeningChange(listening)
                                        onServerStatusMessageChange(msg)
                                    }
                                } else {
                                    syncManager.stopServer()
                                    onServerStatusMessageChange("Server is not listening")
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Listen to service (Name: ${user.userName})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(
                                    color = if (isServerListening) Color(0xFF4CAF50) else Color(0xFFFFEB3B),
                                    shape = CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = serverStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (serverStatusMessage.contains("Missing local network permission")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (serverStatusMessage.contains("Missing local network permission")) {
                        Spacer(modifier = Modifier.height(4.dp))
                        val permissionLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestPermission()
                        ) { isGranted ->
                            if (isGranted) {
                                onServerStatusMessageChange("Server is not listening")
                                syncManager.startServer(userName = user.userName) { listening, msg ->
                                    onServerListeningChange(listening)
                                    onServerStatusMessageChange(msg)
                                }
                            }
                        }
                        Text(
                            text = "Tap here to request permission",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    val permission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        "android.permission.NEARBY_WIFI_DEVICES"
                                    } else {
                                        "android.permission.ACCESS_FINE_LOCATION"
                                    }
                                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                        onServerStatusMessageChange("Server is not listening")
                                        syncManager.startServer(userName = user.userName) { listening, msg ->
                                            onServerListeningChange(listening)
                                            onServerStatusMessageChange(msg)
                                        }
                                    } else {
                                        permissionLauncher.launch(permission)
                                    }
                                }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // B. For "client" role only
        if (currentRole == UserRole.CLIENT) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(
                                    color = if (connectedServiceInfo != null) Color(0xFF4CAF50) else Color(0xFFFFEB3B),
                                    shape = CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Client Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (connectedServerName != null) "Connected Server: $connectedServerName" else "Not connected to any server",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!connectedDeviceInfo.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Device Info: $connectedDeviceInfo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = errorMessage ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val clientPermissionLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestPermission()
                        ) { isGranted ->
                            if (isGranted) {
                                errorMessage = null
                            }
                        }
                        Text(
                            text = "Tap here to request permission",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    val permission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        "android.permission.NEARBY_WIFI_DEVICES"
                                    } else {
                                        "android.permission.ACCESS_FINE_LOCATION"
                                    }
                                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                        errorMessage = null
                                    } else {
                                        clientPermissionLauncher.launch(permission)
                                    }
                                }
                                .padding(vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            discoveredServers.clear()
                            showServerChooserDialog = true
                            errorMessage = null
                            syncManager.startDiscovery(
                                onServerFound = { service ->
                                    if (!discoveredServers.any { it.serviceName == service.serviceName }) {
                                        discoveredServers.add(service)
                                    }
                                },
                                onServerLost = { service ->
                                    discoveredServers.removeAll { it.serviceName == service.serviceName }
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Choose a Server")
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Divider()
                    Spacer(modifier = Modifier.height(16.dp))

                    // Download Button
                    val isConnected = connectedServiceInfo != null
                    Button(
                        onClick = {
                            downloadConflicts = emptyList()
                            conflictPage = 1
                            showDownloadDialog = true
                        },
                        enabled = isConnected,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Download...")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    if (!isConnected) {
                        Text(
                            text = "Disabled: Not connected to a master device",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Upload Button
                    Button(
                        onClick = {
                            scope.launch {
                                val db = AppDatabase.getInstance(context)
                                val prods = db.productDao().getAllProductsRaw().filter { it.localChanges && it.isDeleted == 0 }
                                val custs = db.customerDao().getAllCustomersRaw().filter { it.localChanges && it.isDeleted == 0 }
                                val supps = db.supplierDao().getAllSuppliersRaw().filter { it.localChanges && it.isDeleted == 0 }
                                localChangesProducts = prods
                                localChangesCustomers = custs
                                localChangesSuppliers = supps
                                uploadConflicts = emptyList()
                                conflictPage = 1
                                showUploadDialog = true
                            }
                        },
                        enabled = isConnected,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Upload...")
                            Box(
                                modifier = Modifier.align(Alignment.CenterEnd)
                            ) {
                                Surface(
                                    color = Color.Red,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "$localChangesCount",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (!isConnected) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Disabled: Not connected to a master device",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // About Section
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "About",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "App: Price List App",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                val apkBuildDate = remember {
                    try {
                        val appInfo = context.applicationInfo
                        val sourceDir = appInfo.sourceDir
                        val file = java.io.File(sourceDir)
                        val lastMod = file.lastModified()
                        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                        sdf.format(java.util.Date(lastMod))
                    } catch (e: Exception) {
                        "Unknown"
                    }
                }
                Text(
                    text = "APK Build Date: $apkBuildDate",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Server Chooser Dialog Popup for Client (YouTube style device picker)
    if (showServerChooserDialog) {
        AlertDialog(
            onDismissRequest = {
                showServerChooserDialog = false
                syncManager.stopDiscovery()
            },
            title = { Text("Available Servers") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (discoveredServers.isEmpty()) {
                        Text(
                            text = "Searching for servers on LAN (_bionicpricelist._tcp)...",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 16.dp),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(discoveredServers) { server ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            isConnecting = true
                                            errorMessage = null
                                            scope.launch {
                                                val result = syncManager.queryServerInfo(server)
                                                isConnecting = false
                                                result.onSuccess { (name, info) ->
                                                    onConnectedServerNameChange(name)
                                                    onConnectedDeviceInfoChange(info)
                                                    onConnectedServiceInfoChange(server)
                                                    showServerChooserDialog = false
                                                    syncManager.stopDiscovery()
                                                }.onFailure { err ->
                                                    errorMessage = err.localizedMessage ?: "Failed to retrieve server info"
                                                    isConnecting = false
                                                }
                                            }
                                        },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = server.serviceName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Type: ${server.serviceType}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isConnecting) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Querying server details...",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showServerChooserDialog = false
                        syncManager.stopDiscovery()
                    }
                ) {
                    Text("Close")
                }
            }
        )
    }

    // --- DOWNLOAD DIALOG ---
    if (showDownloadDialog) {
        val sInfo = connectedServiceInfo
        var downloadSummaryText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                if (downloadConflicts.isNotEmpty()) {
                    pendingCloseType = "download"
                    showCloseConflictConfirm = true
                } else {
                    showDownloadDialog = false
                }
            },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Download", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Download latest data from ${connectedServerName ?: "master"}'s device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 450.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (downloadConflicts.isEmpty() && !isDownloading) {
                        Button(
                            onClick = {
                                if (sInfo == null) return@Button
                                isDownloading = true
                                scope.launch {
                                    val req = JSONObject().put("action", "DOWNLOAD")
                                    val res = syncManager.sendRequest(sInfo, req)
                                    isDownloading = false
                                    res.onSuccess { respObj ->
                                        val resultData = respObj.optJSONObject("result")
                                        if (resultData != null) {
                                            val (conflicts, summaryText) = processDownloadResult(context, resultData)
                                            downloadConflicts = conflicts
                                            downloadSummaryText = summaryText
                                            conflictPage = 1
                                            if (conflicts.isEmpty()) {
                                                android.widget.Toast.makeText(context, "Download completed successfully with no conflicts", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }.onFailure { err ->
                                        android.widget.Toast.makeText(context, "Download failed: ${err.localizedMessage}", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Start Download")
                        }
                    }

                    if (downloadSummaryText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Download Summary:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(downloadSummaryText, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (isDownloading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Downloading data from master...", style = MaterialTheme.typography.bodySmall)
                    }

                    if (downloadConflicts.isNotEmpty()) {
                        Text(
                            text = "Conflicts Detected (${downloadConflicts.size}):",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )

                        // Group by type and paginate 20 items per page
                        val totalPages = (downloadConflicts.size + 19) / 20
                        val safePage = conflictPage.coerceIn(1, totalPages.coerceAtLeast(1))
                        val pageItems = downloadConflicts.drop((safePage - 1) * 20).take(20)

                        val prodConflicts = pageItems.filter { it.type == "product" }
                        val custConflicts = pageItems.filter { it.type == "customer" }
                        val suppConflicts = pageItems.filter { it.type == "supplier" }

                        if (prodConflicts.isNotEmpty()) {
                            Text("Product Conflicts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            prodConflicts.forEach { conflict ->
                                ConflictCard(
                                    indexNumber = downloadConflicts.indexOf(conflict) + 1,
                                    conflict = conflict,
                                    onTakeMaster = {
                                        scope.launch {
                                            applyTakeMaster(context, conflict)
                                            downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                        }
                                    },
                                    onTakeLocal = {
                                        scope.launch {
                                            val err = applyTakeLocal(context, sInfo, conflict)
                                            if (err == null) {
                                                downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                            } else {
                                                downloadConflicts = downloadConflicts.map {
                                                    if (it.id == conflict.id) it.copy(errorMessage = err) else it
                                                }
                                            }
                                        }
                                    },
                                    onCheckNextTime = {
                                        downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                    }
                                )
                            }
                        }

                        if (custConflicts.isNotEmpty()) {
                            Text("Customer Conflicts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            custConflicts.forEach { conflict ->
                                ConflictCard(
                                    indexNumber = downloadConflicts.indexOf(conflict) + 1,
                                    conflict = conflict,
                                    onTakeMaster = {
                                        scope.launch {
                                            applyTakeMaster(context, conflict)
                                            downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                        }
                                    },
                                    onTakeLocal = {
                                        scope.launch {
                                            val err = applyTakeLocal(context, sInfo, conflict)
                                            if (err == null) {
                                                downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                            } else {
                                                downloadConflicts = downloadConflicts.map {
                                                    if (it.id == conflict.id) it.copy(errorMessage = err) else it
                                                }
                                            }
                                        }
                                    },
                                    onCheckNextTime = {
                                        downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                    }
                                )
                            }
                        }

                        if (suppConflicts.isNotEmpty()) {
                            Text("Supplier Conflicts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            suppConflicts.forEach { conflict ->
                                ConflictCard(
                                    indexNumber = downloadConflicts.indexOf(conflict) + 1,
                                    conflict = conflict,
                                    onTakeMaster = {
                                        scope.launch {
                                            applyTakeMaster(context, conflict)
                                            downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                        }
                                    },
                                    onTakeLocal = {
                                        scope.launch {
                                            val err = applyTakeLocal(context, sInfo, conflict)
                                            if (err == null) {
                                                downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                            } else {
                                                downloadConflicts = downloadConflicts.map {
                                                    if (it.id == conflict.id) it.copy(errorMessage = err) else it
                                                }
                                            }
                                        }
                                    },
                                    onCheckNextTime = {
                                        downloadConflicts = downloadConflicts.filter { it.id != conflict.id }
                                    }
                                )
                            }
                        }

                        if (totalPages > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { if (conflictPage > 1) conflictPage-- }, enabled = conflictPage > 1) {
                                    Text("Previous")
                                }
                                Text("Page $safePage of $totalPages")
                                TextButton(onClick = { if (conflictPage < totalPages) conflictPage++ }, enabled = conflictPage < totalPages) {
                                    Text("Next")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (downloadConflicts.isNotEmpty()) {
                            pendingCloseType = "download"
                            showCloseConflictConfirm = true
                        } else {
                            showDownloadDialog = false
                        }
                    }
                ) {
                    Text("Close")
                }
            }
        )
    }

    // --- UPLOAD DIALOG ---
    if (showUploadDialog) {
        val sInfo = connectedServiceInfo
        AlertDialog(
            onDismissRequest = {
                if (uploadConflicts.isNotEmpty()) {
                    pendingCloseType = "upload"
                    showCloseConflictConfirm = true
                } else {
                    showUploadDialog = false
                }
            },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Upload", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Upload local changes to ${connectedServerName ?: "master"}'s device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 450.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (uploadConflicts.isEmpty() && !isUploading) {
                        Button(
                            onClick = {
                                if (sInfo == null) return@Button
                                isUploading = true
                                scope.launch {
                                    val db = AppDatabase.getInstance(context)
                                    val prods = db.productDao().getAllProductsWithVariantsRaw().filter { it.product.localChanges && it.product.isDeleted == 0 }
                                    val custs = db.customerDao().getAllCustomersRaw().filter { it.localChanges && it.isDeleted == 0 }
                                    val supps = db.supplierDao().getAllSuppliersRaw().filter { it.localChanges && it.isDeleted == 0 }

                                    val pArr = JSONArray()
                                    for (pwv in prods) {
                                        pArr.put(JSONObject().apply {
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
                                            val vArr = JSONArray()
                                            for (v in pwv.variants) {
                                                vArr.put(JSONObject().apply {
                                                    put("id", v.id)
                                                    put("productId", v.productId)
                                                    put("name", v.name)
                                                    put("supplierPrice", v.supplierPrice)
                                                    put("sellingPrice", v.sellingPrice)
                                                })
                                            }
                                            put("variants", vArr)
                                        })
                                    }

                                    val cArr = JSONArray()
                                    for (c in custs) {
                                        cArr.put(JSONObject().apply {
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

                                    val sArr = JSONArray()
                                    for (s in supps) {
                                        sArr.put(JSONObject().apply {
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

                                    val dataObj = JSONObject().apply {
                                        put("products", pArr)
                                        put("customers", cArr)
                                        put("suppliers", sArr)
                                    }

                                    val req = JSONObject().apply {
                                        put("action", "UPLOAD_ALL")
                                        put("client_user", syncManager.getDeviceFriendlyInfo())
                                        put("data", dataObj)
                                    }

                                    val res = syncManager.sendRequest(sInfo, req)
                                    isUploading = false
                                    res.onSuccess { respObj ->
                                        val result = respObj.optString("result")
                                        if (result == "OK") {
                                            // Mark local changes as false for uploaded records
                                            for (pwv in prods) {
                                                db.productDao().insertProduct(pwv.product.copy(localChanges = false))
                                            }
                                            for (c in custs) {
                                                db.customerDao().insertCustomer(c.copy(localChanges = false))
                                            }
                                            for (s in supps) {
                                                db.supplierDao().insertSupplier(s.copy(localChanges = false))
                                            }
                                            refreshLocalChangesCount()
                                            android.widget.Toast.makeText(context, "Upload completed successfully", android.widget.Toast.LENGTH_SHORT).show()
                                            showUploadDialog = false
                                        } else if (result == "OK_WITH_CONFLICTS") {
                                            val conflictsObj = respObj.optJSONObject("conflicts") ?: JSONObject()
                                            
                                            val prodConfArr = conflictsObj.optJSONArray("products") ?: JSONArray()
                                            val conflictProdIds = mutableSetOf<String>()
                                            for (i in 0 until prodConfArr.length()) {
                                                conflictProdIds.add(prodConfArr.getJSONObject(i).getString("id"))
                                            }

                                            val custConfArr = conflictsObj.optJSONArray("customers") ?: JSONArray()
                                            val conflictCustIds = mutableSetOf<String>()
                                            for (i in 0 until custConfArr.length()) {
                                                conflictCustIds.add(custConfArr.getJSONObject(i).getString("id"))
                                            }

                                            val suppConfArr = conflictsObj.optJSONArray("suppliers") ?: JSONArray()
                                            val conflictSuppIds = mutableSetOf<String>()
                                            for (i in 0 until suppConfArr.length()) {
                                                conflictSuppIds.add(suppConfArr.getJSONObject(i).getString("id"))
                                            }

                                            for (pwv in prods) {
                                                if (!conflictProdIds.contains(pwv.product.id)) {
                                                    db.productDao().insertProduct(pwv.product.copy(localChanges = false))
                                                }
                                            }
                                            for (c in custs) {
                                                if (!conflictCustIds.contains(c.id)) {
                                                    db.customerDao().insertCustomer(c.copy(localChanges = false))
                                                }
                                            }
                                            for (s in supps) {
                                                if (!conflictSuppIds.contains(s.id)) {
                                                    db.supplierDao().insertSupplier(s.copy(localChanges = false))
                                                }
                                            }
                                            refreshLocalChangesCount()

                                            val conflicts = parseUploadConflicts(context, conflictsObj)
                                            uploadConflicts = conflicts
                                            conflictPage = 1
                                        }
                                    }.onFailure { err ->
                                        android.widget.Toast.makeText(context, "Upload failed: ${err.localizedMessage}", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Start Upload")
                        }
                    }

                    if (isUploading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Uploading data to master...", style = MaterialTheme.typography.bodySmall)
                    }

                    // Collapsible card of local changes
                    if (uploadConflicts.isEmpty() && !isUploading) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isUploadListExpanded = !isUploadListExpanded },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Local Changes Ready to Upload (${localChangesProducts.size + localChangesCustomers.size + localChangesSuppliers.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = if (isUploadListExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (isUploadListExpanded) "Collapse" else "Expand",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                if (isUploadListExpanded) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    if (localChangesProducts.isNotEmpty()) {
                                        Text("Products:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        localChangesProducts.forEachIndexed { idx, p ->
                                            Text("${idx + 1}. ${p.name}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                    if (localChangesCustomers.isNotEmpty()) {
                                        Text("Customers:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        localChangesCustomers.forEachIndexed { idx, c ->
                                            Text("${idx + 1}. ${c.name}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                    if (localChangesSuppliers.isNotEmpty()) {
                                        Text("Suppliers:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        localChangesSuppliers.forEachIndexed { idx, s ->
                                            Text("${idx + 1}. ${s.name}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (uploadConflicts.isNotEmpty()) {
                        Text(
                            text = "Upload Conflicts Detected (${uploadConflicts.size}):",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )

                        val totalPages = (uploadConflicts.size + 19) / 20
                        val safePage = conflictPage.coerceIn(1, totalPages.coerceAtLeast(1))
                        val pageItems = uploadConflicts.drop((safePage - 1) * 20).take(20)

                        val prodConflicts = pageItems.filter { it.type == "product" }
                        val custConflicts = pageItems.filter { it.type == "customer" }
                        val suppConflicts = pageItems.filter { it.type == "supplier" }

                        if (prodConflicts.isNotEmpty()) {
                            Text("Product Conflicts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            prodConflicts.forEach { conflict ->
                                ConflictCard(
                                    indexNumber = uploadConflicts.indexOf(conflict) + 1,
                                    conflict = conflict,
                                    onTakeMaster = {
                                        scope.launch {
                                            applyTakeMaster(context, conflict)
                                            uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                        }
                                    },
                                    onTakeLocal = {
                                        scope.launch {
                                            val err = applyTakeLocal(context, sInfo, conflict)
                                            if (err == null) {
                                                uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                            } else {
                                                uploadConflicts = uploadConflicts.map {
                                                    if (it.id == conflict.id) it.copy(errorMessage = err) else it
                                                }
                                            }
                                        }
                                    },
                                    onCheckNextTime = {
                                        uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                    }
                                )
                            }
                        }

                        if (custConflicts.isNotEmpty()) {
                            Text("Customer Conflicts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            custConflicts.forEach { conflict ->
                                ConflictCard(
                                    indexNumber = uploadConflicts.indexOf(conflict) + 1,
                                    conflict = conflict,
                                    onTakeMaster = {
                                        scope.launch {
                                            applyTakeMaster(context, conflict)
                                            uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                        }
                                    },
                                    onTakeLocal = {
                                        scope.launch {
                                            val err = applyTakeLocal(context, sInfo, conflict)
                                            if (err == null) {
                                                uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                            } else {
                                                uploadConflicts = uploadConflicts.map {
                                                    if (it.id == conflict.id) it.copy(errorMessage = err) else it
                                                }
                                            }
                                        }
                                    },
                                    onCheckNextTime = {
                                        uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                    }
                                )
                            }
                        }

                        if (suppConflicts.isNotEmpty()) {
                            Text("Supplier Conflicts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            suppConflicts.forEach { conflict ->
                                ConflictCard(
                                    indexNumber = uploadConflicts.indexOf(conflict) + 1,
                                    conflict = conflict,
                                    onTakeMaster = {
                                        scope.launch {
                                            applyTakeMaster(context, conflict)
                                            uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                        }
                                    },
                                    onTakeLocal = {
                                        scope.launch {
                                            val err = applyTakeLocal(context, sInfo, conflict)
                                            if (err == null) {
                                                uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                            } else {
                                                uploadConflicts = uploadConflicts.map {
                                                    if (it.id == conflict.id) it.copy(errorMessage = err) else it
                                                }
                                            }
                                        }
                                    },
                                    onCheckNextTime = {
                                        uploadConflicts = uploadConflicts.filter { it.id != conflict.id }
                                    }
                                )
                            }
                        }

                        if (totalPages > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { if (conflictPage > 1) conflictPage-- }, enabled = conflictPage > 1) {
                                    Text("Previous")
                                }
                                Text("Page $safePage of $totalPages")
                                TextButton(onClick = { if (conflictPage < totalPages) conflictPage++ }, enabled = conflictPage < totalPages) {
                                    Text("Next")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (uploadConflicts.isNotEmpty()) {
                            pendingCloseType = "upload"
                            showCloseConflictConfirm = true
                        } else {
                            showUploadDialog = false
                        }
                    }
                ) {
                    Text("Close")
                }
            }
        )
    }

    // --- CLOSE CONFLICT CONFIRMATION DIALOG ---
    if (showCloseConflictConfirm) {
        AlertDialog(
            onDismissRequest = { showCloseConflictConfirm = false },
            title = { Text("Unresolved Conflicts") },
            text = {
                Text("There are still unresolved conflicts. Do you really want to close the window? You can perform the Download/Upload again anyway.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCloseConflictConfirm = false
                        if (pendingCloseType == "download") {
                            downloadConflicts = emptyList()
                            showDownloadDialog = false
                        } else if (pendingCloseType == "upload") {
                            uploadConflicts = emptyList()
                            showUploadDialog = false
                        }
                    }
                ) {
                    Text("Yes, Close")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCloseConflictConfirm = false }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun ConflictCard(
    indexNumber: Int,
    conflict: ConflictItem,
    onTakeMaster: () -> Unit,
    onTakeLocal: () -> Unit,
    onCheckNextTime: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${conflict.type.uppercase()}: ${conflict.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "#$indexNumber",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (!conflict.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = conflict.errorMessage ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Text("Differences (Master vs Local):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Master Version", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Local Version", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(2.dp))

            conflict.diffs.forEach { (field, serverVal, localVal) ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("$field: $serverVal", style = MaterialTheme.typography.bodySmall)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("$field: $localVal", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Divider()
            Spacer(modifier = Modifier.height(8.dp))

            // 3 Buttons at the bottom
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(onClick = onTakeMaster, modifier = Modifier.weight(1.0f), contentPadding = PaddingValues(4.dp)) {
                    Text("Take Master", style = MaterialTheme.typography.labelSmall)
                }
                Button(onClick = onTakeLocal, modifier = Modifier.weight(1.0f), contentPadding = PaddingValues(4.dp)) {
                    Text("Take Local", style = MaterialTheme.typography.labelSmall)
                }
                Button(onClick = onCheckNextTime, modifier = Modifier.weight(1.0f), contentPadding = PaddingValues(4.dp)) {
                    Text("Resolve Next Time", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

data class DownloadSummary(
    val addedProducts: MutableList<String> = mutableListOf(),
    val updatedProducts: MutableList<String> = mutableListOf(),
    val deletedProducts: MutableList<String> = mutableListOf(),
    val addedCustomers: MutableList<String> = mutableListOf(),
    val updatedCustomers: MutableList<String> = mutableListOf(),
    val deletedCustomers: MutableList<String> = mutableListOf(),
    val addedSuppliers: MutableList<String> = mutableListOf(),
    val updatedSuppliers: MutableList<String> = mutableListOf(),
    val deletedSuppliers: MutableList<String> = mutableListOf()
) {
    fun formatNumberedList(): String {
        val sb = StringBuilder()
        var count = 1

        fun addList(title: String, items: List<String>) {
            if (items.isNotEmpty()) {
                sb.appendLine("$title:")
                items.forEach { name ->
                    sb.appendLine("  $count. $name")
                    count++
                }
            }
        }

        addList("Added Products", addedProducts)
        addList("Updated Products", updatedProducts)
        addList("Deleted Products", deletedProducts)
        addList("Added Customers", addedCustomers)
        addList("Updated Customers", updatedCustomers)
        addList("Deleted Customers", deletedCustomers)
        addList("Added Suppliers", addedSuppliers)
        addList("Updated Suppliers", updatedSuppliers)
        addList("Deleted Suppliers", deletedSuppliers)

        return if (sb.isEmpty()) "No products, customers, or suppliers were added, updated, or deleted." else sb.toString().trim()
    }
}

suspend fun applyProductVariantsAndHistories(prodDao: ProductDao, productId: String, sObj: JSONObject) {
    val vArr = sObj.optJSONArray("variants") ?: JSONArray()
    prodDao.deleteVariantsForProduct(productId)
    for (vIdx in 0 until vArr.length()) {
        val vObj = vArr.getJSONObject(vIdx)
        prodDao.insertVariant(ProductVariantEntity(
            id = vObj.getString("id"),
            productId = productId,
            name = vObj.getString("name"),
            supplierPrice = vObj.getDouble("supplierPrice"),
            sellingPrice = vObj.getDouble("sellingPrice")
        ))
    }

    val supHistArr = sObj.optJSONArray("supplierPriceHist") ?: JSONArray()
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

    val custHistArr = sObj.optJSONArray("customerPriceHist") ?: JSONArray()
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

    val notesArr = sObj.optJSONArray("productNotes") ?: JSONArray()
    prodDao.deleteNotesForProduct(productId)
    for (nIdx in 0 until notesArr.length()) {
        val nObj = notesArr.getJSONObject(nIdx)
        prodDao.insertProductNote(ProductNoteEntity(
            id = nObj.getString("id"),
            productId = productId,
            notes = nObj.getString("notes"),
            lastModifiedDate = nObj.optLong("lastModifiedDate", System.currentTimeMillis()),
            lastModifiedUser = nObj.getString("lastModifiedUser")
        ))
    }
}

suspend fun processDownloadResult(context: android.content.Context, resultData: JSONObject): Pair<List<ConflictItem>, String> = withContext(Dispatchers.IO) {
    val db = AppDatabase.getInstance(context)
    val prodDao = db.productDao()
    val custDao = db.customerDao()
    val suppDao = db.supplierDao()

    val conflicts = mutableListOf<ConflictItem>()
    val summary = DownloadSummary()

    // Products
    val serverProds = resultData.optJSONArray("products") ?: JSONArray()
    for (i in 0 until serverProds.length()) {
        val sObj = serverProds.getJSONObject(i)
        val id = sObj.getString("id")
        val name = sObj.getString("name")
        val serverUpdateDate = sObj.optLong("lastUpdateDate", 0L)
        val baseUpdateDate = sObj.optLong("baseLastUpdateDate", serverUpdateDate)
        val isDeleted = sObj.optInt("isDeleted", 0)
        val localP = prodDao.getAllProductsRaw().find { it.id == id }

        if (localP == null) {
            val entity = ProductEntity(
                id = id,
                name = name,
                description = if (sObj.has("description") && !sObj.isNull("description")) sObj.getString("description") else null,
                catId = sObj.getString("catId"),
                supplierId = sObj.getString("supplierId"),
                lastModifiedDate = sObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                isDeleted = isDeleted,
                lastUpdateDate = serverUpdateDate,
                baseLastUpdateDate = baseUpdateDate,
                localChanges = false
            )
            prodDao.insertProduct(entity)
            applyProductVariantsAndHistories(prodDao, id, sObj)
            if (isDeleted == 1) summary.deletedProducts.add(name) else summary.addedProducts.add(name)
        } else {
            if (localP.localChanges) {
                val localVariants = prodDao.getAllVariantsRaw().filter { it.productId == localP.id }
                val localNotes = prodDao.getNotesForProduct(localP.id)
                val localCustHists = localVariants.flatMap { v -> prodDao.getCustomerPriceHistoryForVariant(v.id) }
                val localObj = buildProductConflictObj(localP, localVariants, localNotes, localCustHists)
                val serverObj = buildServerProductConflictObj(sObj)
                val diffs = computeJsonDiffs(serverObj, localObj)
                conflicts.add(ConflictItem("product", id, localP.name, localObj, sObj, diffs))
            } else {
                if (serverUpdateDate > localP.lastUpdateDate) {
                    val entity = localP.copy(
                        name = name,
                        description = if (sObj.has("description") && !sObj.isNull("description")) sObj.getString("description") else null,
                        catId = sObj.getString("catId"),
                        supplierId = sObj.getString("supplierId"),
                        lastModifiedDate = sObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                        isDeleted = isDeleted,
                        lastUpdateDate = serverUpdateDate,
                        baseLastUpdateDate = baseUpdateDate,
                        localChanges = false
                    )
                    prodDao.insertProduct(entity)
                    applyProductVariantsAndHistories(prodDao, id, sObj)
                    if (isDeleted == 1 && localP.isDeleted == 0) summary.deletedProducts.add(name) else if (isDeleted == 0) summary.updatedProducts.add(name)
                }
            }
        }
    }

    // Customers
    val serverCusts = resultData.optJSONArray("customers") ?: JSONArray()
    for (i in 0 until serverCusts.length()) {
        val sObj = serverCusts.getJSONObject(i)
        val id = sObj.getString("id")
        val name = sObj.getString("name")
        val serverUpdateDate = sObj.optLong("lastUpdateDate", 0L)
        val baseUpdateDate = sObj.optLong("baseLastUpdateDate", serverUpdateDate)
        val isDeleted = sObj.optInt("isDeleted", 0)
        val localC = custDao.getAllCustomersRaw().find { it.id == id }

        if (localC == null) {
            custDao.insertCustomer(CustomerEntity(
                id = id,
                name = name,
                address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                isDeleted = isDeleted,
                lastUpdateDate = serverUpdateDate,
                baseLastUpdateDate = baseUpdateDate,
                localChanges = false
            ))
            if (isDeleted == 1) summary.deletedCustomers.add(name) else summary.addedCustomers.add(name)
        } else {
            if (localC.localChanges) {
                val localObj = buildCustomerConflictObj(localC)
                val serverObj = buildServerCustomerConflictObj(sObj)
                val diffs = computeJsonDiffs(serverObj, localObj)
                conflicts.add(ConflictItem("customer", id, localC.name, localObj, sObj, diffs))
            } else {
                if (serverUpdateDate > localC.lastUpdateDate) {
                    custDao.insertCustomer(localC.copy(
                        name = name,
                        address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                        contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                        notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                        isDeleted = isDeleted,
                        lastUpdateDate = serverUpdateDate,
                        baseLastUpdateDate = baseUpdateDate,
                        localChanges = false
                    ))
                    if (isDeleted == 1 && localC.isDeleted == 0) summary.deletedCustomers.add(name) else if (isDeleted == 0) summary.updatedCustomers.add(name)
                }
            }
        }
    }

    // Suppliers
    val serverSupps = resultData.optJSONArray("suppliers") ?: JSONArray()
    for (i in 0 until serverSupps.length()) {
        val sObj = serverSupps.getJSONObject(i)
        val id = sObj.getString("id")
        val name = sObj.getString("name")
        val serverUpdateDate = sObj.optLong("lastUpdateDate", 0L)
        val baseUpdateDate = sObj.optLong("baseLastUpdateDate", serverUpdateDate)
        val isDeleted = sObj.optInt("isDeleted", 0)
        val localS = suppDao.getAllSuppliersRaw().find { it.id == id }

        if (localS == null) {
            suppDao.insertSupplier(SupplierEntity(
                id = id,
                name = name,
                address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                isDeleted = isDeleted,
                lastUpdateDate = serverUpdateDate,
                baseLastUpdateDate = baseUpdateDate,
                localChanges = false
            ))
            if (isDeleted == 1) summary.deletedSuppliers.add(name) else summary.addedSuppliers.add(name)
        } else {
            if (localS.localChanges) {
                val localObj = buildSupplierConflictObj(localS)
                val serverObj = buildServerSupplierConflictObj(sObj)
                val diffs = computeJsonDiffs(serverObj, localObj)
                conflicts.add(ConflictItem("supplier", id, localS.name, localObj, sObj, diffs))
            } else {
                if (serverUpdateDate > localS.lastUpdateDate) {
                    suppDao.insertSupplier(localS.copy(
                        name = name,
                        address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                        contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                        notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                        isDeleted = isDeleted,
                        lastUpdateDate = serverUpdateDate,
                        baseLastUpdateDate = baseUpdateDate,
                        localChanges = false
                    ))
                    if (isDeleted == 1 && localS.isDeleted == 0) summary.deletedSuppliers.add(name) else if (isDeleted == 0) summary.updatedSuppliers.add(name)
                }
            }
        }
    }

    ProductEventBus.notifyProductChanged()
    Pair(conflicts, summary.formatNumberedList())
}

suspend fun parseUploadConflicts(context: android.content.Context, conflictsObj: JSONObject): List<ConflictItem> = withContext(Dispatchers.IO) {
    val db = AppDatabase.getInstance(context)
    val conflicts = mutableListOf<ConflictItem>()

    val pArr = conflictsObj.optJSONArray("products") ?: JSONArray()
    for (i in 0 until pArr.length()) {
        val sObj = pArr.getJSONObject(i)
        val id = sObj.getString("id")
        val localP = db.productDao().getAllProductsRaw().find { it.id == id }
        if (localP != null) {
            val localVariants = db.productDao().getAllVariantsRaw().filter { it.productId == localP.id }
            val localNotes = db.productDao().getNotesForProduct(localP.id)
            val localCustHists = localVariants.flatMap { v -> db.productDao().getCustomerPriceHistoryForVariant(v.id) }
            val localObj = buildProductConflictObj(localP, localVariants, localNotes, localCustHists)
            val serverObj = buildServerProductConflictObj(sObj)
            val diffs = computeJsonDiffs(serverObj, localObj)
            conflicts.add(ConflictItem("product", id, localP.name, localObj, sObj, diffs))
        }
    }

    val cArr = conflictsObj.optJSONArray("customers") ?: JSONArray()
    for (i in 0 until cArr.length()) {
        val sObj = cArr.getJSONObject(i)
        val id = sObj.getString("id")
        val localC = db.customerDao().getAllCustomersRaw().find { it.id == id }
        if (localC != null) {
            val localObj = buildCustomerConflictObj(localC)
            val serverObj = buildServerCustomerConflictObj(sObj)
            val diffs = computeJsonDiffs(serverObj, localObj)
            conflicts.add(ConflictItem("customer", id, localC.name, localObj, sObj, diffs))
        }
    }

    val sArr = conflictsObj.optJSONArray("suppliers") ?: JSONArray()
    for (i in 0 until sArr.length()) {
        val sObj = sArr.getJSONObject(i)
        val id = sObj.getString("id")
        val localS = db.supplierDao().getAllSuppliersRaw().find { it.id == id }
        if (localS != null) {
            val localObj = buildSupplierConflictObj(localS)
            val serverObj = buildServerSupplierConflictObj(sObj)
            val diffs = computeJsonDiffs(serverObj, localObj)
            conflicts.add(ConflictItem("supplier", id, localS.name, localObj, sObj, diffs))
        }
    }

    conflicts
}

fun buildProductConflictObj(
    prod: ProductEntity, 
    variants: List<ProductVariantEntity>,
    notes: List<ProductNoteEntity> = emptyList(),
    custHists: List<CustomerPriceHistEntity> = emptyList()
): JSONObject {
    val df = java.text.DecimalFormat("#,##0.00")
    return JSONObject().apply {
        put("name", prod.name)
        put("description", prod.description ?: "")
        put("isDeleted", if (prod.isDeleted == 1) "Deleted" else "0")

        val noteTexts = notes.map { it.notes }.sorted().joinToString("; ")
        put("Notes", noteTexts.ifBlank { "(none)" })

        for (v in variants) {
            put("${v.name} - Supplier Price", "₱${df.format(v.supplierPrice)}")
            put("${v.name} - Selling Price", "₱${df.format(v.sellingPrice)}")

            val vCustHists = custHists.filter { it.variantId == v.id && it.isDeleted == 0 }
            for (ch in vCustHists.sortedBy { it.customerId ?: "" }) {
                val custLabel = if (ch.customerId != null) "Customer ${ch.customerId}" else "Default"
                put("${v.name} - Special Price ($custLabel)", "₱${df.format(ch.price)}")
            }
        }
    }
}

fun buildServerProductConflictObj(sObj: JSONObject): JSONObject {
    val df = java.text.DecimalFormat("#,##0.00")
    val res = JSONObject()
    res.put("name", sObj.optString("name", ""))
    res.put("description", sObj.optString("description", ""))
    res.put("isDeleted", if (sObj.optInt("isDeleted", 0) == 1) "Deleted" else "0")

    val notesArr = sObj.optJSONArray("productNotes") ?: JSONArray()
    val noteTexts = mutableListOf<String>()
    for (i in 0 until notesArr.length()) {
        val nObj = notesArr.optJSONObject(i)
        if (nObj != null) {
            noteTexts.add(nObj.optString("notes", ""))
        }
    }
    val noteStr = noteTexts.sorted().joinToString("; ")
    res.put("Notes", noteStr.ifBlank { "(none)" })

    val vArr = sObj.optJSONArray("variants") ?: JSONArray()
    val variantIdToName = mutableMapOf<String, String>()
    for (i in 0 until vArr.length()) {
        val vObj = vArr.optJSONObject(i) ?: continue
        val vId = vObj.optString("id", "")
        val vName = vObj.optString("name", "Variant")
        if (vId.isNotBlank()) {
            variantIdToName[vId] = vName
        }
        val supPrice = vObj.optDouble("supplierPrice", 0.0)
        val sellPrice = vObj.optDouble("sellingPrice", 0.0)
        res.put("$vName - Supplier Price", "₱${df.format(supPrice)}")
        res.put("$vName - Selling Price", "₱${df.format(sellPrice)}")
    }

    val custHistArr = sObj.optJSONArray("customerPriceHist") ?: JSONArray()
    val custHistsByVariant = mutableMapOf<String, MutableList<JSONObject>>()
    for (i in 0 until custHistArr.length()) {
        val chObj = custHistArr.optJSONObject(i) ?: continue
        if (chObj.optInt("isDeleted", 0) == 0) {
            val vId = chObj.optString("variantId", "")
            custHistsByVariant.getOrPut(vId) { mutableListOf() }.add(chObj)
        }
    }

    for ((vId, chList) in custHistsByVariant) {
        val vName = variantIdToName[vId] ?: "Variant"
        for (chObj in chList.sortedBy { item -> if (item.has("customerId") && !item.isNull("customerId")) item.getString("customerId") else "" }) {
            val custId = if (chObj.has("customerId") && !chObj.isNull("customerId")) chObj.getString("customerId") else null
            val custLabel = if (custId != null) "Customer $custId" else "Default"
            val price = chObj.optDouble("price", 0.0)
            res.put("$vName - Special Price ($custLabel)", "₱${df.format(price)}")
        }
    }

    return res
}

fun buildCustomerConflictObj(cust: CustomerEntity): JSONObject {
    return JSONObject().apply {
        put("name", cust.name)
        put("address", cust.address ?: "")
        put("contactNum", cust.contactNum ?: "")
        put("notes", cust.notes ?: "")
        put("isDeleted", if (cust.isDeleted == 1) "Deleted" else "0")
    }
}

fun buildServerCustomerConflictObj(sObj: JSONObject): JSONObject {
    return JSONObject().apply {
        put("name", sObj.optString("name", ""))
        put("address", if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else "")
        put("contactNum", if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else "")
        put("notes", if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else "")
        put("isDeleted", if (sObj.optInt("isDeleted", 0) == 1) "Deleted" else "0")
    }
}

fun buildSupplierConflictObj(supp: SupplierEntity): JSONObject {
    return JSONObject().apply {
        put("name", supp.name)
        put("address", supp.address ?: "")
        put("contactNum", supp.contactNum ?: "")
        put("notes", supp.notes ?: "")
        put("isDeleted", if (supp.isDeleted == 1) "Deleted" else "0")
    }
}

fun buildServerSupplierConflictObj(sObj: JSONObject): JSONObject {
    return JSONObject().apply {
        put("name", sObj.optString("name", ""))
        put("address", if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else "")
        put("contactNum", if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else "")
        put("notes", if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else "")
        put("isDeleted", if (sObj.optInt("isDeleted", 0) == 1) "Deleted" else "0")
    }
}

fun isValueEmptyOrNone(value: String?): Boolean {
    if (value == null) return true
    val v = value.trim()
    return v.isBlank() || v.equals("(none)", ignoreCase = true) || v.equals("null", ignoreCase = true)
}

fun computeJsonDiffs(serverObj: JSONObject, localObj: JSONObject): List<Triple<String, String, String>> {
    val diffs = mutableListOf<Triple<String, String, String>>()
    val keys = mutableSetOf<String>()
    serverObj.keys().forEach { keys.add(it) }
    localObj.keys().forEach { keys.add(it) }

    for (key in keys) {
        if (key == "id" || key == "lastUpdateDate" || key == "localChanges" || key == "lastModifiedDate") continue
        val serverVal = serverObj.optString(key, "(none)")
        val localVal = localObj.optString(key, "(none)")

        if (isValueEmptyOrNone(serverVal) && isValueEmptyOrNone(localVal)) continue

        if (serverVal != localVal) {
            diffs.add(Triple(key, serverVal.ifBlank { "(none)" }, localVal.ifBlank { "(none)" }))
        }
    }
    return diffs
}

suspend fun applyTakeMaster(context: android.content.Context, conflict: ConflictItem) = withContext(Dispatchers.IO) {
    val db = AppDatabase.getInstance(context)
    val sObj = conflict.serverRecord
    val id = conflict.id

    when (conflict.type) {
        "product" -> {
            val entity = ProductEntity(
                id = id,
                name = sObj.getString("name"),
                description = if (sObj.has("description") && !sObj.isNull("description")) sObj.getString("description") else null,
                catId = sObj.getString("catId"),
                supplierId = sObj.getString("supplierId"),
                lastModifiedDate = sObj.optLong("lastModifiedDate", System.currentTimeMillis()),
                isDeleted = sObj.optInt("isDeleted", 0),
                lastUpdateDate = sObj.optLong("lastUpdateDate", System.currentTimeMillis()),
                localChanges = false
            )
            db.productDao().insertProduct(entity)
            applyProductVariantsAndHistories(db.productDao(), id, sObj)
        }
        "customer" -> {
            db.customerDao().insertCustomer(CustomerEntity(
                id = id,
                name = sObj.getString("name"),
                address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                isDeleted = sObj.optInt("isDeleted", 0),
                lastUpdateDate = sObj.optLong("lastUpdateDate", System.currentTimeMillis()),
                localChanges = false
            ))
        }
        "supplier" -> {
            db.supplierDao().insertSupplier(SupplierEntity(
                id = id,
                name = sObj.getString("name"),
                address = if (sObj.has("address") && !sObj.isNull("address")) sObj.getString("address") else null,
                contactNum = if (sObj.has("contactNum") && !sObj.isNull("contactNum")) sObj.getString("contactNum") else null,
                notes = if (sObj.has("notes") && !sObj.isNull("notes")) sObj.getString("notes") else null,
                isDeleted = sObj.optInt("isDeleted", 0),
                lastUpdateDate = sObj.optLong("lastUpdateDate", System.currentTimeMillis()),
                localChanges = false
            ))
        }
    }
    ProductEventBus.notifyProductChanged()
}

suspend fun applyTakeLocal(context: android.content.Context, sInfo: NsdServiceInfo?, conflict: ConflictItem): String? = withContext(Dispatchers.IO) {
    if (sInfo == null) return@withContext "Not connected to server"
    val db = AppDatabase.getInstance(context)
    val syncManager = NetworkSyncManager(context)

    val action = when (conflict.type) {
        "product" -> "UPLOAD_PRODUCT"
        "customer" -> "UPLOAD_CUSTOMER"
        else -> "UPLOAD_SUPPLIER"
    }

    val masterLastUpdate = conflict.serverRecord.optLong("lastUpdateDate", 0L)
    val dataObj = JSONObject()

    when (conflict.type) {
        "product" -> {
            val pwv = db.productDao().getAllProductsWithVariantsRaw().find { it.product.id == conflict.id } ?: return@withContext "Local record not found"
            dataObj.put("id", pwv.product.id)
            dataObj.put("name", pwv.product.name)
            dataObj.put("description", pwv.product.description ?: JSONObject.NULL)
            dataObj.put("catId", pwv.product.catId)
            dataObj.put("supplierId", pwv.product.supplierId)
            dataObj.put("lastModifiedDate", pwv.product.lastModifiedDate)
            dataObj.put("isDeleted", pwv.product.isDeleted)
            dataObj.put("master_last_update_time", masterLastUpdate)
            val vArr = JSONArray()
            val supHistArr = JSONArray()
            val custHistArr = JSONArray()
            for (v in pwv.variants) {
                vArr.put(JSONObject().apply {
                    put("id", v.id)
                    put("productId", v.productId)
                    put("name", v.name)
                    put("supplierPrice", v.supplierPrice)
                    put("sellingPrice", v.sellingPrice)
                })
                val supHists = db.productDao().getSupplierPriceHistoryForVariant(v.id)
                for (sh in supHists) {
                    supHistArr.put(JSONObject().apply {
                        put("id", sh.id)
                        put("userId", sh.userId)
                        put("date", sh.date)
                        put("variantId", sh.variantId)
                        put("price", sh.price)
                    })
                }
                val custHists = db.productDao().getCustomerPriceHistoryForVariant(v.id)
                for (ch in custHists) {
                    custHistArr.put(JSONObject().apply {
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
            val notesArr = JSONArray()
            val notes = db.productDao().getNotesForProduct(conflict.id)
            for (n in notes) {
                notesArr.put(JSONObject().apply {
                    put("id", n.id)
                    put("productId", n.productId)
                    put("notes", n.notes)
                    put("lastModifiedDate", n.lastModifiedDate)
                    put("lastModifiedUser", n.lastModifiedUser)
                })
            }
            dataObj.put("variants", vArr)
            dataObj.put("supplierPriceHist", supHistArr)
            dataObj.put("customerPriceHist", custHistArr)
            dataObj.put("productNotes", notesArr)
        }
        "customer" -> {
            val c = db.customerDao().getAllCustomersRaw().find { it.id == conflict.id } ?: return@withContext "Local record not found"
            dataObj.put("id", c.id)
            dataObj.put("name", c.name)
            dataObj.put("address", c.address ?: JSONObject.NULL)
            dataObj.put("contactNum", c.contactNum ?: JSONObject.NULL)
            dataObj.put("notes", c.notes ?: JSONObject.NULL)
            dataObj.put("isDeleted", c.isDeleted)
            dataObj.put("master_last_update_time", masterLastUpdate)
        }
        "supplier" -> {
            val s = db.supplierDao().getAllSuppliersRaw().find { it.id == conflict.id } ?: return@withContext "Local record not found"
            dataObj.put("id", s.id)
            dataObj.put("name", s.name)
            dataObj.put("address", s.address ?: JSONObject.NULL)
            dataObj.put("contactNum", s.contactNum ?: JSONObject.NULL)
            dataObj.put("notes", s.notes ?: JSONObject.NULL)
            dataObj.put("isDeleted", s.isDeleted)
            dataObj.put("master_last_update_time", masterLastUpdate)
        }
    }

    val req = JSONObject().apply {
        put("action", action)
        put("client_user", syncManager.getDeviceFriendlyInfo())
        put("data", dataObj)
    }

    val res = syncManager.sendRequest(sInfo, req)
    var errorResult: String? = null
    res.onSuccess { resp ->
        val result = resp.optString("result")
        if (result == "OK") {
            // Update local record localChanges = false
            when (conflict.type) {
                "product" -> {
                    val p = db.productDao().getAllProductsRaw().find { it.id == conflict.id }
                    if (p != null) db.productDao().insertProduct(p.copy(localChanges = false))
                }
                "customer" -> {
                    val c = db.customerDao().getAllCustomersRaw().find { it.id == conflict.id }
                    if (c != null) db.customerDao().insertCustomer(c.copy(localChanges = false))
                }
                "supplier" -> {
                    val s = db.supplierDao().getAllSuppliersRaw().find { it.id == conflict.id }
                    if (s != null) db.supplierDao().insertSupplier(s.copy(localChanges = false))
                }
            }
            ProductEventBus.notifyProductChanged()
        } else {
            errorResult = resp.optString("error", "Unknown error")
        }
    }.onFailure { err ->
        errorResult = err.localizedMessage ?: "Communication error"
    }
    errorResult
}

@Composable
fun TabIconWithBadge(icon: ImageVector, title: String, count: Int, scale: Float = 1f) {
    Box(modifier = Modifier.size(24.dp).scale(scale)) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            modifier = Modifier.matchParentSize()
        )
        if (count > 0) {
            val badgeText = if (count > 9) "9+" else count.toString()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 8.dp, y = (-6).dp)
                    .background(Color.Red, CircleShape)
                    .sizeIn(minWidth = 16.dp, minHeight = 16.dp)
                    .padding(horizontal = 3.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
    }
}


