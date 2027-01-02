package com.example.pricelistapp.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import com.example.pricelistapp.ui.util.MarkupLabel
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import com.example.pricelistapp.data.local.CategoryEntity
import com.example.pricelistapp.data.local.CustomerEntity
import com.example.pricelistapp.data.local.SupplierEntity
import com.example.pricelistapp.data.local.User
import com.example.pricelistapp.ui.login.UserRole
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun matchesFuzzy(query: String, text: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    val t = text.lowercase()
    if (t.contains(q)) return true
    var qIdx = 0
    for (char in t) {
        if (qIdx < q.length && char == q[qIdx]) {
            qIdx++
        }
    }
    return qIdx == q.length
}

@Composable
fun MarkupLabel(
    markup: Double?,
    modifier: Modifier = Modifier
) {
    if (markup == null) return
    val isLower = markup < 0
    val icon = if (isLower) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward
    val color = if (isLower) MaterialTheme.colorScheme.error else Color(0xFF2E7D32)
    val text = String.format(java.util.Locale.getDefault(), "%.2f%%", markup * 100)
    val prefix = if (markup > 0) "+" else ""

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "Markup: $prefix$text",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun AddTabContent(
    user: User,
    currentRole: UserRole,
    onSaveSuccess: () -> Unit = {},
    viewModel: AddViewModel = viewModel()
) {
    val coroutineScope = rememberCoroutineScope()
    val categories by viewModel.categories.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val customers by viewModel.customers.collectAsState()

    // Dialog states
    var showCategorySearchDialog by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var categoryError by remember { mutableStateOf<String?>(null) }

    var showSupplierSearchDialog by remember { mutableStateOf(false) }
    var showNewSupplierDialog by remember { mutableStateOf(false) }
    var newSupplierName by remember { mutableStateOf("") }
    var supplierError by remember { mutableStateOf<String?>(null) }

    var showCustomerSearchDialog by remember { mutableStateOf(false) }
    var showNewCustomerDialog by remember { mutableStateOf(false) }
    var newCustomerName by remember { mutableStateOf("") }
    var customerError by remember { mutableStateOf<String?>(null) }

    var activeCustomPriceTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // (variantId, customPriceId)

    val greenColor = Color(0xFF2E7D32)

    val scrollState = rememberScrollState()
    var scrollToId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Tab Title Area
        Text(
            text = "Add Product",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary
        )

        HorizontalDivider()

        // 2. Category Dropdown with Fuzzy Search & Plus Button
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Category", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showCategorySearchDialog = true },
                    colors = CardDefaults.outlinedCardColors()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = viewModel.selectedCategory?.name ?: "Select Category...",
                            color = if (viewModel.selectedCategory != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Category")
                    }
                }

                IconButton(
                    onClick = {
                        newCategoryName = ""
                        categoryError = null
                        showNewCategoryDialog = true
                    },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Category")
                }
            }
        }

        // 3. Product Textbox
        OutlinedTextField(
            value = viewModel.productName,
            onValueChange = { viewModel.updateProductName(it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Product Name") },
            singleLine = false,
            minLines = 1,
            maxLines = Int.MAX_VALUE,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )

        // 4. Description Textbox
        OutlinedTextField(
            value = viewModel.description,
            onValueChange = { viewModel.updateDescription(it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Description / Tagalog Name") },
            singleLine = false,
            minLines = 1,
            maxLines = Int.MAX_VALUE,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )

        // 5. Supplier Dropdown
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Primary Supplier", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showSupplierSearchDialog = true },
                    colors = CardDefaults.outlinedCardColors()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = viewModel.selectedSupplier?.name ?: "Select Supplier...",
                            color = if (viewModel.selectedSupplier != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Supplier")
                    }
                }

                IconButton(
                    onClick = {
                        newSupplierName = ""
                        supplierError = null
                        showNewSupplierDialog = true
                    },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Supplier")
                }
            }
        }

        // Initial Notes Textbox
        OutlinedTextField(
            value = viewModel.initialNotes,
            onValueChange = { viewModel.updateInitialNotes(it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Initial Notes") },
            singleLine = false,
            minLines = 1,
            maxLines = Int.MAX_VALUE,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )

        viewModel.variants.forEachIndexed { index, variant ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        if (scrollToId == variant.id) {
                            val y = coordinates.positionInParent().y + scrollState.value
                            if (y > scrollState.value) {
                                coroutineScope.launch {
                                    scrollState.animateScrollTo(
                                        value = y.toInt(),
                                        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                            scrollToId = null
                        }
                    },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Variant #${index + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(onClick = { viewModel.removeVariant(variant.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove Variant", tint = MaterialTheme.colorScheme.error)
                        }
                    }

                    // a. Variant Name textbox
                    OutlinedTextField(
                        value = variant.variantName,
                        onValueChange = { viewModel.updateVariantName(variant.id, it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Variant Name") },
                        singleLine = false,
                        minLines = 1,
                        maxLines = Int.MAX_VALUE,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    )

                    // b. Supplier Price Numeric textbox (2 decimal places)
                    OutlinedTextField(
                        value = variant.supplierPrice,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                viewModel.updateVariantSupplierPrice(variant.id, input)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Supplier Price") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )

                    // d. Selling Price Numeric textbox (2 decimal places)
                    OutlinedTextField(
                        value = variant.sellingPrice,
                        onValueChange = { input ->
                            if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                viewModel.updateVariantSellingPrice(variant.id, input)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Selling Price") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )

                    val sup = variant.supplierPrice.toDoubleOrNull() ?: 0.0
                    val sell = variant.sellingPrice.toDoubleOrNull() ?: 0.0
                    val variantMarkup = if (sup > 0.0) (sell - sup) / sup else null
                    MarkupLabel(markup = variantMarkup)

                    // Custom Prices Section inside Variant (Customer Dropdown + Price)
                    if (variant.customPrices.isNotEmpty()) {
                        Text("Custom Prices", style = MaterialTheme.typography.labelMedium)
                        variant.customPrices.forEach { cp ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { coordinates ->
                                        if (scrollToId == cp.id) {
                                            val y = coordinates.positionInParent().y + scrollState.value
                                            if (y > scrollState.value) {
                                                coroutineScope.launch {
                                                    scrollState.animateScrollTo(
                                                        value = y.toInt(),
                                                        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)
                                                    )
                                                }
                                            }
                                            scrollToId = null
                                        }
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Custom Price Item", style = MaterialTheme.typography.bodySmall)
                                        IconButton(onClick = { viewModel.removeCustomPrice(variant.id, cp.id) }) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove Custom Price", modifier = Modifier.size(16.dp))
                                        }
                                    }

                                    // Customer Dropdown for Custom Price
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedCard(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    activeCustomPriceTarget = Pair(variant.id, cp.id)
                                                    showCustomerSearchDialog = true
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = cp.customer?.name ?: "Select Customer...",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                activeCustomPriceTarget = Pair(variant.id, cp.id)
                                                newCustomerName = ""
                                                customerError = null
                                                showNewCustomerDialog = true
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = "Add Customer", modifier = Modifier.size(18.dp))
                                        }
                                    }

                                    // Price Numeric textbox (2 decimal places)
                                    OutlinedTextField(
                                        value = cp.price,
                                        onValueChange = { input ->
                                            if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                                viewModel.updateCustomPriceValue(variant.id, cp.id, input)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Custom Price") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true
                                    )

                                    val sup = variant.supplierPrice.toDoubleOrNull() ?: 0.0
                                    val cpPrc = cp.price.toDoubleOrNull() ?: 0.0
                                    val cpMarkup = if (sup > 0.0) (cpPrc - sup) / sup else null
                                    MarkupLabel(markup = cpMarkup)
                                }
                            }
                        }
                    }

                    // e. Add Custom Price link/button with green plus icon
                    TextButton(
                        onClick = {
                            val newCp = viewModel.addCustomPrice(variant.id)
                            scrollToId = newCp.id
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddCircle,
                            contentDescription = null,
                            tint = greenColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Special Customer Price", color = greenColor)
                    }
                }
            }
        }
        // 3. Add Variant Link with Green Circular Plus Icon (Left-aligned)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            TextButton(
                onClick = {
                    val newVariant = viewModel.addVariant()
                    scrollToId = newVariant.id
                },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AddCircle,
                    contentDescription = null,
                    tint = greenColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Product Variant", color = greenColor, style = MaterialTheme.typography.titleMedium)
            }
        }

        // 1. Clear and Save Buttons at the bottom (Clear on left, Save on right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.clearForm() },
                modifier = Modifier.weight(1f)
            ) {
                Text("Clear")
            }

            Button(
                onClick = {
                    coroutineScope.launch {
                        val result = viewModel.saveProduct(user.id)
                        if (result.isSuccess) {
                            viewModel.clearForm()
                            onSaveSuccess()
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Save")
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }

    // --- Category Search Dialog (Debounced, Auto-focus, Last 5, Quick-Add with Green Plus) ---
    if (showCategorySearchDialog) {
        var searchQuery by remember { mutableStateOf("") }
        var debouncedQuery by remember { mutableStateOf("") }
        var recentCategories by remember { mutableStateOf<List<CategoryEntity>>(emptyList()) }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            recentCategories = viewModel.getRecentCategories()
            focusRequester.requestFocus()
        }

        LaunchedEffect(searchQuery) {
            delay(500)
            debouncedQuery = searchQuery
        }

        val hasExactMatch = remember(debouncedQuery, categories) {
            if (debouncedQuery.isBlank()) false
            else categories.any { it.name.equals(debouncedQuery.trim(), ignoreCase = true) }
        }

        val displayedCategories = remember(debouncedQuery, categories, recentCategories) {
            if (debouncedQuery.isBlank()) {
                recentCategories
            } else {
                categories.filter { matchesFuzzy(debouncedQuery, it.name) }
            }
        }

        AlertDialog(
            onDismissRequest = { showCategorySearchDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("Select Category") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        placeholder = { Text("Fuzzy search categories...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (debouncedQuery.isNotBlank() && !hasExactMatch) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TextButton(
                                onClick = {
                                    coroutineScope.launch {
                                        val res = viewModel.addCategoryToDb(debouncedQuery)
                                        if (res.isSuccess) {
                                            viewModel.updateSelectedCategory(res.getOrNull())
                                            showCategorySearchDialog = false
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddCircle,
                                    contentDescription = null,
                                    tint = greenColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add \"$debouncedQuery\" to the Database?", color = greenColor, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (displayedCategories.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 80.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (debouncedQuery.isBlank()) "No recent categories" else "No categories found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        if (debouncedQuery.isBlank()) {
                            Text("Recent Categories:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            displayedCategories.forEach { cat ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.updateSelectedCategory(cat)
                                            showCategorySearchDialog = false
                                        },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Category,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = cat.name,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategorySearchDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // --- New Category Popup Form ---
    if (showNewCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showNewCategoryDialog = false },
            title = { Text("New Category") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = {
                            newCategoryName = it
                            categoryError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Category Name") },
                        singleLine = true,
                        isError = categoryError != null
                    )
                    if (categoryError != null) {
                        Text(
                            text = categoryError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val result = viewModel.addCategoryToDb(newCategoryName)
                            if (result.isSuccess) {
                                showNewCategoryDialog = false
                            } else {
                                categoryError = result.exceptionOrNull()?.message ?: "Failed to add category"
                            }
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewCategoryDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // --- Supplier Search Dialog (Debounced, Auto-focus, Last 5, Quick-Add with Green Plus) ---
    if (showSupplierSearchDialog) {
        var searchQuery by remember { mutableStateOf("") }
        var debouncedQuery by remember { mutableStateOf("") }
        var recentSuppliers by remember { mutableStateOf<List<SupplierEntity>>(emptyList()) }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            recentSuppliers = viewModel.getRecentSuppliers()
            focusRequester.requestFocus()
        }

        LaunchedEffect(searchQuery) {
            delay(500)
            debouncedQuery = searchQuery
        }

        val hasExactMatch = remember(debouncedQuery, suppliers) {
            if (debouncedQuery.isBlank()) false
            else suppliers.any { it.name.equals(debouncedQuery.trim(), ignoreCase = true) }
        }

        val displayedSuppliers = remember(debouncedQuery, suppliers, recentSuppliers) {
            if (debouncedQuery.isBlank()) {
                recentSuppliers
            } else {
                suppliers.filter { matchesFuzzy(debouncedQuery, it.name) }
            }
        }

        AlertDialog(
            onDismissRequest = { showSupplierSearchDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("Select Supplier") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        placeholder = { Text("Fuzzy search suppliers...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (debouncedQuery.isNotBlank() && !hasExactMatch) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TextButton(
                                onClick = {
                                    coroutineScope.launch {
                                        val res = viewModel.addSupplierToDb(debouncedQuery)
                                        if (res.isSuccess) {
                                            viewModel.updateSelectedSupplier(res.getOrNull())
                                            showSupplierSearchDialog = false
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddCircle,
                                    contentDescription = null,
                                    tint = greenColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add \"$debouncedQuery\" to the Database?", color = greenColor, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (displayedSuppliers.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 80.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (debouncedQuery.isBlank()) "No recent suppliers" else "No suppliers found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        if (debouncedQuery.isBlank()) {
                            Text("Recent Suppliers:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            displayedSuppliers.forEach { sup ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.updateSelectedSupplier(sup)
                                            showSupplierSearchDialog = false
                                        },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Store,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = sup.name,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSupplierSearchDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // --- New Supplier Popup Form ---
    if (showNewSupplierDialog) {
        AlertDialog(
            onDismissRequest = { showNewSupplierDialog = false },
            title = { Text("New Supplier") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newSupplierName,
                        onValueChange = {
                            newSupplierName = it
                            supplierError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Supplier Name") },
                        singleLine = true,
                        isError = supplierError != null
                    )
                    if (supplierError != null) {
                        Text(
                            text = supplierError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val result = viewModel.addSupplierToDb(newSupplierName)
                            if (result.isSuccess) {
                                showNewSupplierDialog = false
                            } else {
                                supplierError = result.exceptionOrNull()?.message ?: "Failed to add supplier"
                            }
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewSupplierDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // --- Customer Search Dialog (Debounced, Auto-focus, Last 5, Quick-Add with Green Plus) ---
    if (showCustomerSearchDialog) {
        var searchQuery by remember { mutableStateOf("") }
        var debouncedQuery by remember { mutableStateOf("") }
        var recentCustomers by remember { mutableStateOf<List<CustomerEntity>>(emptyList()) }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            recentCustomers = viewModel.getRecentCustomers()
            focusRequester.requestFocus()
        }

        LaunchedEffect(searchQuery) {
            delay(500)
            debouncedQuery = searchQuery
        }

        val hasExactMatch = remember(debouncedQuery, customers) {
            if (debouncedQuery.isBlank()) false
            else customers.any { it.name.equals(debouncedQuery.trim(), ignoreCase = true) }
        }

        val displayedCustomers = remember(debouncedQuery, customers, recentCustomers) {
            if (debouncedQuery.isBlank()) {
                recentCustomers
            } else {
                customers.filter { matchesFuzzy(debouncedQuery, it.name) }
            }
        }

        AlertDialog(
            onDismissRequest = { showCustomerSearchDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("Select Customer") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        placeholder = { Text("Fuzzy search customers...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (debouncedQuery.isNotBlank() && !hasExactMatch) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TextButton(
                                onClick = {
                                    coroutineScope.launch {
                                        val res = viewModel.addCustomerToDb(debouncedQuery)
                                        if (res.isSuccess) {
                                            val created = res.getOrNull()
                                            val target = activeCustomPriceTarget
                                            if (target != null && created != null) {
                                                viewModel.updateCustomPriceCustomer(target.first, target.second, created)
                                            }
                                            showCustomerSearchDialog = false
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddCircle,
                                    contentDescription = null,
                                    tint = greenColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add \"$debouncedQuery\" to the Database?", color = greenColor, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (displayedCustomers.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 80.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (debouncedQuery.isBlank()) "No recent customers" else "No customers found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        if (debouncedQuery.isBlank()) {
                            Text("Recent Customers:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            displayedCustomers.forEach { cust ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val target = activeCustomPriceTarget
                                            if (target != null) {
                                                viewModel.updateCustomPriceCustomer(target.first, target.second, cust)
                                            }
                                            showCustomerSearchDialog = false
                                        },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = cust.name,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomerSearchDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // --- New Customer Popup Form ---
    if (showNewCustomerDialog) {
        AlertDialog(
            onDismissRequest = { showNewCustomerDialog = false },
            title = { Text("New Customer") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newCustomerName,
                        onValueChange = {
                            newCustomerName = it
                            customerError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Customer Name") },
                        singleLine = true,
                        isError = customerError != null
                    )
                    if (customerError != null) {
                        Text(
                            text = customerError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val result = viewModel.addCustomerToDb(newCustomerName)
                            if (result.isSuccess) {
                                val created = result.getOrNull()
                                val target = activeCustomPriceTarget
                                if (target != null && created != null) {
                                    viewModel.updateCustomPriceCustomer(target.first, target.second, created)
                                }
                                showNewCustomerDialog = false
                            } else {
                                customerError = result.exceptionOrNull()?.message ?: "Failed to add customer"
                            }
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewCustomerDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
