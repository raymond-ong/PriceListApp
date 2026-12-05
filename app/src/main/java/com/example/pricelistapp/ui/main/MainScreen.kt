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
import com.example.pricelistapp.data.local.ProductWithVariants
import com.example.pricelistapp.data.local.User
import com.example.pricelistapp.ui.login.UserRole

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
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.title,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .scale(iconScale)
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
                                        MainTab.SETTINGS -> showSettingsDialog = true
                                        else -> {}
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.title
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
                            MainTab.ADD -> AddTabContent(user = user, currentRole = currentRole)
                            MainTab.SETTINGS -> SettingsTabContent(user = user, currentRole = currentRole)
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
                        AddTabContent(user = user, currentRole = currentRole)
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
                    SettingsTabContent(user = user, currentRole = currentRole)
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

@Composable
fun SettingsTabContent(user: User, currentRole: UserRole) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val syncManager = remember { NetworkSyncManager(context) }
    val scope = rememberCoroutineScope()

    // Master state
    var isServerListening by remember { mutableStateOf(false) }
    var serverStatusMessage by remember { mutableStateOf("Server is not listening") }

    // Client state
    var connectedServerName by remember { mutableStateOf<String?>(null) }
    var connectedDeviceInfo by remember { mutableStateOf<String?>(null) }
    var showServerChooserDialog by remember { mutableStateOf(false) }
    val discoveredServers = remember { mutableStateListOf<NsdServiceInfo>() }
    var isConnecting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Clean up server / discovery on dispose
    DisposableEffect(currentRole) {
        onDispose {
            syncManager.stopServer()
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
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Role: ${currentRole.displayName}",
                    style = MaterialTheme.typography.bodyMedium
                )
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
                                isServerListening = checked
                                if (checked) {
                                    syncManager.startServer(userName = user.userName) { listening, msg ->
                                        isServerListening = listening
                                        serverStatusMessage = msg
                                    }
                                } else {
                                    syncManager.stopServer()
                                    serverStatusMessage = "Server is not listening"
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
                                serverStatusMessage = "Server is not listening"
                            }
                        }
                        Text(
                            text = "Tap here to request permission",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    permissionLauncher.launch("android.permission.ACCESS_LOCAL_NETWORK")
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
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
                    Text(
                        text = "Client Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                        ) {}
                        Text(
                            text = "Tap here to request permission / check app settings",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    clientPermissionLauncher.launch("android.permission.ACCESS_LOCAL_NETWORK")
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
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
                }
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
                                                    connectedServerName = name
                                                    connectedDeviceInfo = info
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
}
