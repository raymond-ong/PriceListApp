package com.example.pricelistapp.ui.main

import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.pricelistapp.data.local.*
import com.example.pricelistapp.ui.login.UserRole
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

import androidx.compose.ui.focus.onFocusChanged
import com.example.pricelistapp.ui.util.MarkupLabel

data class EditCustomPriceState(
    val id: String = java.util.UUID.randomUUID().toString(),
    val customer: CustomerEntity? = null,
    val price: String = "",
    val markup: Double? = null
)

data class EditVariantState(
    val id: String = java.util.UUID.randomUUID().toString(),
    val variantId: String = "",
    val variantName: String = "",
    val supplierPrice: String = "",
    val sellingPrice: String = "",
    val customPrices: List<EditCustomPriceState> = emptyList(),
    val markup: Double? = null
)

@Composable
fun ProductTabContent(
    user: User,
    currentRole: UserRole,
    productWithVariants: ProductWithVariants?,
    backButtonLabel: String? = "Search",
    onBack: () -> Unit,
    onProductDeleted: () -> Unit
) {
    if (productWithVariants == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "No product selected.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = onBack) {
                    Text("Go Back")
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val db = remember { AppDatabase.getInstance(context) }
    val productDao = remember { db.productDao() }
    val supplierDao = remember { db.supplierDao() }
    val customerDao = remember { db.customerDao() }
    val categoryDao = remember { db.categoryDao() }

    var isEditing by remember { mutableStateOf(false) }
    var currentProduct by remember { mutableStateOf(productWithVariants.product) }
    var currentVariants by remember { mutableStateOf(productWithVariants.variants) }

    LaunchedEffect(productWithVariants) {
        if (productWithVariants != null) {
            currentProduct = productWithVariants.product
            currentVariants = productWithVariants.variants
            isEditing = false
        }
    }

    var categoryName by remember { mutableStateOf("Loading category...") }
    LaunchedEffect(currentProduct.catId) {
        withContext(Dispatchers.IO) {
            val cat = categoryDao.getCategoryById(currentProduct.catId)
            categoryName = cat?.name ?: "Unknown Category"
        }
    }

    var supplierName by remember { mutableStateOf("Loading supplier...") }
    LaunchedEffect(currentProduct.supplierId) {
        withContext(Dispatchers.IO) {
            if (currentProduct.supplierId.isBlank()) {
                supplierName = "No Supplier"
            } else {
                val sup = productDao.getSupplierById(currentProduct.supplierId)
                supplierName = sup?.name ?: "Unknown Supplier"
            }
        }
    }

    var lastModifiedUserName by remember { mutableStateOf("System") }
    LaunchedEffect(currentProduct.lastModifiedUserId) {
        withContext(Dispatchers.IO) {
            val uid = currentProduct.lastModifiedUserId
            if (!uid.isNullOrBlank()) {
                val u = productDao.getUserById(uid)
                lastModifiedUserName = u?.userName ?: "Unknown"
            } else {
                lastModifiedUserName = "System"
            }
        }
    }

    var editedName by remember { mutableStateOf(currentProduct.name) }
    var editedDescription by remember { mutableStateOf(currentProduct.description ?: "") }
    var selectedCategoryForEdit by remember { mutableStateOf<CategoryEntity?>(null) }
    var selectedSupplierForEdit by remember { mutableStateOf<SupplierEntity?>(null) }
    var editedVariants by remember { mutableStateOf<List<EditVariantState>>(emptyList()) }

    var productNotes by remember { mutableStateOf<List<ProductNoteEntity>>(emptyList()) }
    LaunchedEffect(currentProduct.id) {
        withContext(Dispatchers.IO) {
            val notes = productDao.getNotesForProduct(currentProduct.id)
            withContext(Dispatchers.Main) {
                productNotes = notes
            }
        }
    }

    var editedNotes by remember { mutableStateOf<List<ProductNoteEntity>>(emptyList()) }
    var newNoteText by remember { mutableStateOf("") }
    var notesExpanded by remember { mutableStateOf(false) }
    var showAllNotesDialog by remember { mutableStateOf(false) }

    var initialEditedName by remember { mutableStateOf("") }
    var initialEditedDescription by remember { mutableStateOf("") }
    var initialCategoryId by remember { mutableStateOf("") }
    var initialSupplierId by remember { mutableStateOf("") }
    var initialEditedVariants by remember { mutableStateOf<List<EditVariantState>>(emptyList()) }

    // Load initial category, supplier and variants into edit state when editing starts
    LaunchedEffect(isEditing) {
        if (isEditing) {
            editedName = currentProduct.name
            editedDescription = currentProduct.description ?: ""
            withContext(Dispatchers.IO) {
                val cat = categoryDao.getCategoryById(currentProduct.catId)
                val sup = if (currentProduct.supplierId.isBlank()) null else productDao.getSupplierById(currentProduct.supplierId)
                val notes = productDao.getNotesForProduct(currentProduct.id)
                val vList = currentVariants.map { v ->
                    val custHistList = productDao.getCustomerPriceHistoryForVariant(v.id)
                    val latestCustPrices = mutableMapOf<String, Double>()
                    for (h in custHistList) {
                        if (h.customerId != null && !latestCustPrices.containsKey(h.customerId)) {
                            if (h.isDeleted == 0) {
                                latestCustPrices[h.customerId] = h.price
                            }
                        }
                    }
                    val vSup = v.supplierPrice
                    val vSell = v.sellingPrice
                    val m = if (vSup > 0.0) (vSell - vSup) / vSup else null
                    val cpStates = latestCustPrices.map { (custId, prc) ->
                        val cust = productDao.getCustomerById(custId)
                        val cpM = if (vSup > 0.0) (prc - vSup) / vSup else null
                        EditCustomPriceState(customer = cust, price = prc.toString(), markup = cpM)
                    }
                    EditVariantState(
                        variantId = v.id,
                        variantName = v.name,
                        supplierPrice = v.supplierPrice.toString(),
                        sellingPrice = v.sellingPrice.toString(),
                        customPrices = cpStates,
                        markup = m
                    )
                }
                withContext(Dispatchers.Main) {
                    selectedCategoryForEdit = cat
                    selectedSupplierForEdit = sup
                    editedVariants = vList
                    editedNotes = notes
                    initialEditedName = currentProduct.name
                    initialEditedDescription = currentProduct.description ?: ""
                    initialCategoryId = currentProduct.catId
                    initialSupplierId = currentProduct.supplierId
                    initialEditedVariants = vList
                }
            }
        }
    }

    // Dialog states for editing category, supplier and customer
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
    var activeCustomPriceTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // (variantStateId, customPriceId)

    var showDeleteConfirmationDialog by remember { mutableStateOf(false) }
    var showAuditTrailDialog by remember { mutableStateOf(false) }
    var showDiscardConfirmationDialog by remember { mutableStateOf(false) }

    // History popup states
    var showSupplierHistVariantId by remember { mutableStateOf<String?>(null) }
    var showSellingHistVariantId by remember { mutableStateOf<String?>(null) }
    var showCustomerHistTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) } // (variantId, customerId, customerName)

    val greenColor = Color(0xFF2E7D32)

    Column(modifier = Modifier.fillMaxSize()) {
        if (backButtonLabel != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onBack,
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = backButtonLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        val listState = rememberLazyListState()
        var scrollToId by remember { mutableStateOf<String?>(null) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val productId = currentProduct.id
                val changeVersion = PendingUploadState.productChanges.version
                val isRecentlyUpdated = changeVersion >= 0 && PendingUploadState.productChanges.changedIds.contains(productId)
                if (isRecentlyUpdated && !isEditing) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Changes uploaded for this product by ${PendingUploadState.clientUserName ?: "client"}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        coroutineScope.launch(Dispatchers.IO) {
                                            val freshP = productDao.getAllProductsWithVariants().find { it.product.id == productId }
                                            if (freshP != null) {
                                                withContext(Dispatchers.Main) {
                                                    currentProduct = freshP.product
                                                    currentVariants = freshP.variants
                                                    PendingUploadState.productChanges.changedIds.remove(productId)
                                                    Toast.makeText(context, "Product refreshed from database", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Text("Refresh")
                                }
                            }
                        }
                    }
                }

                // Product Info Section (without card outline and smaller padding)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                            if (isEditing) {
                                OutlinedTextField(
                                    value = editedName,
                                    onValueChange = { editedName = it },
                                    label = { Text("Product Name") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = editedDescription,
                                    onValueChange = { editedDescription = it },
                                    label = { Text("Description / Tagalog Name") },
                                    modifier = Modifier.fillMaxWidth(),
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                // Category Dropdown in Edit Mode
                                Text("Category", style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(4.dp))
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
                                                text = selectedCategoryForEdit?.name ?: "Select Category...",
                                                color = if (selectedCategoryForEdit != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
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
                                Spacer(modifier = Modifier.height(12.dp))

                                // Supplier Dropdown in Edit Mode
                                Text("Primary Supplier", style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(4.dp))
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
                                                text = selectedSupplierForEdit?.name ?: "Select Supplier...",
                                                color = if (selectedSupplierForEdit != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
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
                            } else {
                                Text(
                                    text = currentProduct.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (!currentProduct.description.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = currentProduct.description!!,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(8.dp))

                            if (!isEditing) {
                                // Category
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Category: ",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = categoryName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))

                                // Supplier
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Supplier: ",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = supplierName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            // Last Modified Date & User
                            val dateFormat = remember { SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Last Modified: ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${dateFormat.format(Date(currentProduct.lastModifiedDate))} by $lastModifiedUserName",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                // Notes Section
                if (!isEditing) {
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Notes (${productNotes.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (productNotes.size > 3) {
                                        TextButton(onClick = { showAllNotesDialog = true }) {
                                            Text("View all ${productNotes.size} notes")
                                        }
                                    }
                                }

                                if (productNotes.isEmpty()) {
                                    Text(
                                        text = "(No notes)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    productNotes.sortedByDescending { it.lastModifiedDate }.take(3).forEach { note ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    text = note.notes,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = "By: ${note.lastModifiedUser} on ${SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()).format(Date(note.lastModifiedDate))}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { notesExpanded = !notesExpanded },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Notes (${editedNotes.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(onClick = { notesExpanded = !notesExpanded }) {
                                        Icon(
                                            imageVector = if (notesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = if (notesExpanded) "Collapse Notes" else "Expand Notes"
                                        )
                                    }
                                }

                                if (notesExpanded) {
                                    HorizontalDivider()
                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = newNoteText,
                                            onValueChange = { newNoteText = it },
                                            label = { Text("Add New Note") },
                                            modifier = Modifier.weight(1f),
                                            singleLine = false,
                                            minLines = 1,
                                            maxLines = 3,
                                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                                        )
                                        Button(
                                            onClick = {
                                                if (newNoteText.isNotBlank()) {
                                                    val newNote = ProductNoteEntity(
                                                        productId = currentProduct.id,
                                                        notes = newNoteText.trim(),
                                                        lastModifiedDate = System.currentTimeMillis(),
                                                        lastModifiedUser = user.userName
                                                    )
                                                    editedNotes = listOf(newNote) + editedNotes
                                                    newNoteText = ""
                                                }
                                            }
                                        ) {
                                            Text("Add")
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    if (editedNotes.isEmpty()) {
                                        Text(
                                            text = "(No notes)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        editedNotes.forEach { note ->
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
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
                                                        Text(
                                                            text = "By: ${note.lastModifiedUser} on ${SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()).format(Date(note.lastModifiedDate))}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        IconButton(
                                                            onClick = {
                                                                editedNotes = editedNotes.filter { it.id != note.id }
                                                            }
                                                        ) {
                                                            Icon(Icons.Default.Delete, contentDescription = "Delete Note", tint = MaterialTheme.colorScheme.error)
                                                        }
                                                    }

                                                    OutlinedTextField(
                                                        value = note.notes,
                                                        onValueChange = { updatedText ->
                                                            editedNotes = editedNotes.map {
                                                                if (it.id == note.id) {
                                                                    it.copy(
                                                                        notes = updatedText,
                                                                        lastModifiedDate = System.currentTimeMillis(),
                                                                        lastModifiedUser = user.userName
                                                                    )
                                                                } else it
                                                            }
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        label = { Text("Note") },
                                                        singleLine = false,
                                                        minLines = 1,
                                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Variants Header & Content
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Product Variants (${if (isEditing) editedVariants.size else currentVariants.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (isEditing) {
                    items(editedVariants) { variantState ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    if (scrollToId == variantState.id) {
                                        val localY = coordinates.positionInParent().y
                                        if (localY > 0f) {
                                            coroutineScope.launch {
                                                listState.animateScrollBy(
                                                    value = localY,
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
                                        text = "Variant",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(onClick = {
                                        editedVariants = editedVariants.filter { it.id != variantState.id }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove Variant", tint = MaterialTheme.colorScheme.error)
                                    }
                                }

                                OutlinedTextField(
                                    value = variantState.variantName,
                                    onValueChange = { name ->
                                        editedVariants = editedVariants.map {
                                            if (it.id == variantState.id) it.copy(variantName = name) else it
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Variant Name") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                                )

                                OutlinedTextField(
                                    value = variantState.supplierPrice,
                                    onValueChange = { input ->
                                        if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                            editedVariants = editedVariants.map {
                                                if (it.id == variantState.id) it.copy(supplierPrice = input) else it
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Supplier Price") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )

                                OutlinedTextField(
                                    value = variantState.sellingPrice,
                                    onValueChange = { input ->
                                        if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                            editedVariants = editedVariants.map {
                                                if (it.id == variantState.id) it.copy(sellingPrice = input) else it
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Selling Price") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true
                                )

                                val sup = variantState.supplierPrice.toDoubleOrNull() ?: 0.0
                                val sell = variantState.sellingPrice.toDoubleOrNull() ?: 0.0
                                val currentMarkup = if (sup > 0.0) (sell - sup) / sup else null
                                MarkupLabel(markup = currentMarkup)

                                // Custom Prices Section
                                if (variantState.customPrices.isNotEmpty()) {
                                    Text("Custom Prices", style = MaterialTheme.typography.labelMedium)
                                    variantState.customPrices.forEach { cp ->
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onGloballyPositioned { coordinates ->
                                                    if (scrollToId == cp.id) {
                                                        val localY = coordinates.positionInParent().y
                                                        if (localY > 0f) {
                                                            coroutineScope.launch {
                                                                listState.animateScrollBy(
                                                                    value = localY,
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
                                                    IconButton(onClick = {
                                                        editedVariants = editedVariants.map { v ->
                                                            if (v.id == variantState.id) {
                                                                v.copy(customPrices = v.customPrices.filter { it.id != cp.id })
                                                            } else v
                                                        }
                                                    }) {
                                                        Icon(Icons.Default.Close, contentDescription = "Remove Custom Price", modifier = Modifier.size(16.dp))
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    OutlinedCard(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clickable {
                                                                activeCustomPriceTarget = Pair(variantState.id, cp.id)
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
                                                            activeCustomPriceTarget = Pair(variantState.id, cp.id)
                                                            newCustomerName = ""
                                                            customerError = null
                                                            showNewCustomerDialog = true
                                                        },
                                                        modifier = Modifier.size(40.dp)
                                                    ) {
                                                        Icon(Icons.Default.Add, contentDescription = "Add Customer", modifier = Modifier.size(18.dp))
                                                    }
                                                }

                                                OutlinedTextField(
                                                    value = cp.price,
                                                    onValueChange = { input ->
                                                        if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                                            editedVariants = editedVariants.map { v ->
                                                                if (v.id == variantState.id) {
                                                                    val updatedCps = v.customPrices.map { c ->
                                                                        if (c.id == cp.id) c.copy(price = input) else c
                                                                    }
                                                                    v.copy(customPrices = updatedCps)
                                                                } else v
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    label = { Text("Custom Price") },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    singleLine = true
                                                )

                                                val sup = variantState.supplierPrice.toDoubleOrNull() ?: 0.0
                                                val prc = cp.price.toDoubleOrNull() ?: 0.0
                                                val currentCpMarkup = if (sup > 0.0) (prc - sup) / sup else null
                                                MarkupLabel(markup = currentCpMarkup)
                                            }
                                        }
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        val newCp = EditCustomPriceState()
                                        editedVariants = editedVariants.map { v ->
                                            if (v.id == variantState.id) {
                                                v.copy(customPrices = v.customPrices + newCp)
                                            } else v
                                        }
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

                    // Add Variant Button (Placed below variant list)
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            TextButton(
                                onClick = {
                                    val newVariant = EditVariantState()
                                    editedVariants = editedVariants + newVariant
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
                    }
                } else {
                    items(currentVariants) { variant ->
                        VariantDetailCard(
                            variant = variant,
                            onShowSupplierHistory = { showSupplierHistVariantId = variant.id },
                            onShowSellingHistory = { showSellingHistVariantId = variant.id },
                            onShowCustomerPriceHistory = { vId: String, cId: String, cName: String ->
                                showCustomerHistTarget = Triple(vId, cId, cName)
                            }
                        )
                    }
                }

                // View Change History Button (Read Only Mode Only)
                if (!isEditing) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { showAuditTrailDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Timeline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("View Change History", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Delete Product Button at bottom of scrollable content (Edit Mode Only)
                if (isEditing) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { showDeleteConfirmationDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Delete Product", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }



            // Stacked FABs for Edit / Save / Cancel
            Column(
                modifier = Modifier
                    .align(if (isEditing) Alignment.TopEnd else Alignment.BottomEnd)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.End
            ) {
                if (isEditing) {
                    // Cancel / Discard FAB (above Save FAB)
                    FloatingActionButton(
                        onClick = {
                            val hasChanges = editedName.trim() != initialEditedName.trim() ||
                                    editedDescription.trim() != initialEditedDescription.trim() ||
                                    selectedCategoryForEdit?.id != initialCategoryId ||
                                    selectedSupplierForEdit?.id != initialSupplierId ||
                                    editedVariants != initialEditedVariants
                            if (hasChanges) {
                                showDiscardConfirmationDialog = true
                            } else {
                                isEditing = false
                            }
                        },
                        containerColor = Color.Gray,
                        contentColor = Color.White,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Editing"
                        )
                    }
                }

                // Save (in edit mode) or Edit (in read-only mode) FAB
                FloatingActionButton(
                    onClick = {
                        if (isEditing) {
                            // Save changes
                            coroutineScope.launch(Dispatchers.IO) {
                                val trimmedName = editedName.trim()
                                if (trimmedName.isEmpty()) {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(context, "Product name cannot be empty", Toast.LENGTH_SHORT).show()
                                    }
                                    return@launch
                                }
                                if (selectedCategoryForEdit == null) {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(context, "Please select a category", Toast.LENGTH_SHORT).show()
                                    }
                                    return@launch
                                }
                                val oldCat = categoryDao.getCategoryById(currentProduct.catId)
                                val oldCatName = oldCat?.name ?: "Unknown"
                                val oldSup = if (currentProduct.supplierId.isBlank()) null else productDao.getSupplierById(currentProduct.supplierId)
                                val oldSupName = oldSup?.name ?: "No Supplier"
                                val oldNotes = productDao.getNotesForProduct(currentProduct.id)

                                val now = System.currentTimeMillis()

                                // Generate audit trail changes before updating
                                val auditChanges = generateAuditChanges(
                                    oldProduct = currentProduct,
                                    oldVariants = currentVariants,
                                    oldCatName = oldCatName,
                                    oldSupplierName = oldSupName,
                                    oldNotes = oldNotes,
                                    newProductName = trimmedName,
                                    newDescription = editedDescription.trim().ifEmpty { null },
                                    newCategoryId = selectedCategoryForEdit!!.id,
                                    newCategoryName = selectedCategoryForEdit!!.name,
                                    newSupplierId = selectedSupplierForEdit?.id ?: "",
                                    newSupplierName = selectedSupplierForEdit?.name ?: "No Supplier",
                                    newVariants = editedVariants,
                                    newNotes = editedNotes,
                                    productDao = productDao
                                )

                                // Save notes changes
                                val newNotesMap = editedNotes.associateBy { it.id }

                                for (n in editedNotes) {
                                    val finalNote = n.copy(
                                        productId = currentProduct.id,
                                        lastModifiedDate = now,
                                        lastModifiedUser = user.userName
                                    )
                                    productDao.insertProductNote(finalNote)
                                }
                                for (oldN in oldNotes) {
                                    if (!newNotesMap.containsKey(oldN.id)) {
                                        productDao.deleteProductNote(oldN.id)
                                    }
                                }
                                val refreshedNotes = productDao.getNotesForProduct(currentProduct.id)
                                withContext(Dispatchers.Main) {
                                    productNotes = refreshedNotes
                                }

                                val baseDate = if (currentProduct.baseLastUpdateDate != 0L) currentProduct.baseLastUpdateDate else currentProduct.lastUpdateDate
                                val updatedProduct = currentProduct.copy(
                                    name = trimmedName,
                                    description = editedDescription.trim().ifEmpty { null },
                                    catId = selectedCategoryForEdit!!.id,
                                    supplierId = selectedSupplierForEdit?.id ?: "",
                                    lastModifiedDate = now,
                                    lastUpdateDate = now,
                                    baseLastUpdateDate = baseDate,
                                    localChanges = true,
                                    lastModifiedUserId = user.id
                                )
                                productDao.updateProduct(updatedProduct)

                                if (auditChanges.isNotEmpty()) {
                                    val auditTrail = ProductAuditTrailEntity(
                                        date = now,
                                        userId = user.id,
                                        productId = updatedProduct.id,
                                        changeDetailsJson = AuditJsonConverter.toJson(auditChanges)
                                    )
                                    productDao.insertAuditTrail(auditTrail)
                                }

                                productDao.deleteVariantsForProduct(updatedProduct.id)
                                val savedVariants = mutableListOf<ProductVariantEntity>()

                                for (v in editedVariants) {
                                    val variantId = v.variantId.ifBlank { UlidGenerator.generate() }
                                    val variantEntity = ProductVariantEntity(
                                        id = variantId,
                                        productId = updatedProduct.id,
                                        name = v.variantName.ifBlank { trimmedName },
                                        supplierPrice = v.supplierPrice.toDoubleOrNull() ?: 0.0,
                                        sellingPrice = v.sellingPrice.toDoubleOrNull() ?: 0.0
                                    )
                                    productDao.insertVariant(variantEntity)
                                    savedVariants.add(variantEntity)

                                    // Insert new supplier price history entry only if price > 0.0 and changed
                                    if (variantEntity.supplierPrice > 0.0) {
                                        val existingSupHist = productDao.getSupplierPriceHistoryForVariant(variantEntity.id)
                                        val latestSupPrice = existingSupHist.firstOrNull()?.price ?: 0.0
                                        if (latestSupPrice != variantEntity.supplierPrice) {
                                            val supHist = SupplierPriceHistEntity(
                                                userId = user.id,
                                                date = now,
                                                variantId = variantEntity.id,
                                                price = variantEntity.supplierPrice
                                            )
                                            productDao.insertSupplierPriceHist(supHist)
                                        }
                                    }

                                    // Insert new default selling price history entry only if price > 0.0 and changed
                                    if (variantEntity.sellingPrice > 0.0) {
                                        val existingCustHist = productDao.getCustomerPriceHistoryForVariant(variantEntity.id)
                                        val latestDefaultHist = existingCustHist.firstOrNull { it.isDefaultPrice == 1 || it.customerId == null }
                                        val latestSellPrice = latestDefaultHist?.price ?: 0.0
                                        if (latestSellPrice != variantEntity.sellingPrice) {
                                            val defaultCustHist = CustomerPriceHistEntity(
                                                userId = user.id,
                                                date = now,
                                                variantId = variantEntity.id,
                                                customerId = null,
                                                isDeleted = 0,
                                                isDefaultPrice = 1,
                                                price = variantEntity.sellingPrice
                                            )
                                            productDao.insertCustomerPriceHist(defaultCustHist)
                                        }
                                    }

                                    // Insert new custom price history entry for each custom price only if price > 0.0 and changed
                                    for (cp in v.customPrices) {
                                        if (cp.customer != null && cp.price.isNotBlank()) {
                                            val pVal = cp.price.toDoubleOrNull() ?: 0.0
                                            if (pVal > 0.0) {
                                                val existingCustHist = productDao.getCustomerPriceHistoryForVariant(variantEntity.id)
                                                val latestCustomHist = existingCustHist.firstOrNull { it.customerId == cp.customer.id && it.isDeleted == 0 }
                                                val latestCustomPrice = latestCustomHist?.price ?: 0.0
                                                if (latestCustomPrice != pVal) {
                                                    val custHist = CustomerPriceHistEntity(
                                                        userId = user.id,
                                                        date = now,
                                                        variantId = variantEntity.id,
                                                        customerId = cp.customer.id,
                                                        isDeleted = 0,
                                                        isDefaultPrice = 0,
                                                        price = pVal
                                                    )
                                                    productDao.insertCustomerPriceHist(custHist)
                                                }
                                            }
                                        }
                                    }
                                }

                                withContext(Dispatchers.Main) {
                                    currentProduct = updatedProduct
                                    currentVariants = savedVariants
                                    categoryName = selectedCategoryForEdit?.name ?: "Unknown Category"
                                    supplierName = selectedSupplierForEdit?.name ?: "No Supplier"
                                    isEditing = false
                                    ProductEventBus.notifyProductChanged()
                                    Toast.makeText(context, "Product updated successfully", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            isEditing = true
                        }
                    },
                    containerColor = if (isEditing) Color(0xFF2E7D32) else Color(0xFFFFC107), // Greenish when editing, Yellow when read-only
                    contentColor = Color.White
                ) {
                    Icon(
                        imageVector = if (isEditing) Icons.Default.Save else Icons.Default.Edit,
                        contentDescription = if (isEditing) "Save Product" else "Edit Product"
                    )
                }
            }
        }
    }

    // --- Discard Changes Confirmation Dialog ---
    if (showDiscardConfirmationDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirmationDialog = false },
            title = { Text("Discard Changes?") },
            text = { Text("You have unsaved changes. Are you sure you want to discard them?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirmationDialog = false
                        isEditing = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirmationDialog = false }) {
                    Text("Continue Editing")
                }
            }
        )
    }

    // --- Category Search Dialog ---
    if (showCategorySearchDialog) {
        val categoriesFlow = remember { categoryDao.getAllCategories() }
        val categories by categoriesFlow.collectAsState(initial = emptyList())
        var searchQuery by remember { mutableStateOf("") }
        var debouncedQuery by remember { mutableStateOf("") }
        var recentCategories by remember { mutableStateOf<List<CategoryEntity>>(emptyList()) }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            recentCategories = categoryDao.getRecentCategories()
            focusRequester.requestFocus()
        }

        LaunchedEffect(searchQuery) {
            delay(300)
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
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val trimmed = debouncedQuery.trim()
                                        val existing = categoryDao.findCategoryByName(trimmed)
                                        val cat = existing ?: CategoryEntity(name = trimmed)
                                        if (existing == null) {
                                            categoryDao.insertCategory(cat)
                                        }
                                        withContext(Dispatchers.Main) {
                                            selectedCategoryForEdit = cat
                                            showCategorySearchDialog = false
                                            Toast.makeText(context, "Category selected", Toast.LENGTH_SHORT).show()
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
                                            selectedCategoryForEdit = cat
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

    // --- New Category Dialog ---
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
                        coroutineScope.launch(Dispatchers.IO) {
                            val trimmed = newCategoryName.trim()
                            if (trimmed.isEmpty()) {
                                withContext(Dispatchers.Main) { categoryError = "Category name cannot be empty" }
                                return@launch
                            }
                            val existing = categoryDao.findCategoryByName(trimmed)
                            if (existing != null) {
                                withContext(Dispatchers.Main) { categoryError = "Category already exists" }
                                return@launch
                            }
                            val cat = CategoryEntity(name = trimmed)
                            categoryDao.insertCategory(cat)
                            withContext(Dispatchers.Main) {
                                selectedCategoryForEdit = cat
                                showNewCategoryDialog = false
                                Toast.makeText(context, "Category added successfully", Toast.LENGTH_SHORT).show()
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

    // --- Supplier Search Dialog ---
    if (showSupplierSearchDialog) {
        val suppliersFlow = remember { supplierDao.getAllSuppliers() }
        val suppliers by suppliersFlow.collectAsState(initial = emptyList())
        var searchQuery by remember { mutableStateOf("") }
        var debouncedQuery by remember { mutableStateOf("") }
        var recentSuppliers by remember { mutableStateOf<List<SupplierEntity>>(emptyList()) }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            recentSuppliers = supplierDao.getRecentSuppliers()
            focusRequester.requestFocus()
        }

        LaunchedEffect(searchQuery) {
            delay(300)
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
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val trimmed = debouncedQuery.trim()
                                        val existing = supplierDao.findSupplierByName(trimmed)
                                        val sup = existing ?: SupplierEntity(name = trimmed)
                                        if (existing == null) {
                                            supplierDao.insertSupplier(sup)
                                        }
                                        withContext(Dispatchers.Main) {
                                            selectedSupplierForEdit = sup
                                            showSupplierSearchDialog = false
                                            Toast.makeText(context, "Supplier selected", Toast.LENGTH_SHORT).show()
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
                                            selectedSupplierForEdit = sup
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

    // --- New Supplier Dialog ---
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
                        coroutineScope.launch(Dispatchers.IO) {
                            val trimmed = newSupplierName.trim()
                            if (trimmed.isEmpty()) {
                                withContext(Dispatchers.Main) { supplierError = "Supplier name cannot be empty" }
                                return@launch
                            }
                            val existing = supplierDao.findSupplierByName(trimmed)
                            if (existing != null) {
                                withContext(Dispatchers.Main) { supplierError = "Supplier already exists" }
                                return@launch
                            }
                            val sup = SupplierEntity(name = trimmed)
                            supplierDao.insertSupplier(sup)
                            withContext(Dispatchers.Main) {
                                selectedSupplierForEdit = sup
                                showNewSupplierDialog = false
                                Toast.makeText(context, "Supplier added successfully", Toast.LENGTH_SHORT).show()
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

    // --- Customer Search Dialog ---
    if (showCustomerSearchDialog) {
        val customersFlow = remember { customerDao.getAllCustomers() }
        val customers by customersFlow.collectAsState(initial = emptyList())
        var searchQuery by remember { mutableStateOf("") }
        var debouncedQuery by remember { mutableStateOf("") }
        var recentCustomers by remember { mutableStateOf<List<CustomerEntity>>(emptyList()) }
        val focusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            recentCustomers = customerDao.getRecentCustomers()
            focusRequester.requestFocus()
        }

        LaunchedEffect(searchQuery) {
            delay(300)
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
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val trimmed = debouncedQuery.trim()
                                        val existing = customerDao.findCustomerByName(trimmed)
                                        val cust = existing ?: CustomerEntity(name = trimmed)
                                        if (existing == null) {
                                            customerDao.insertCustomer(cust)
                                        }
                                        withContext(Dispatchers.Main) {
                                            activeCustomPriceTarget?.let { (vId, cpId) ->
                                                editedVariants = editedVariants.map { v ->
                                                    if (v.id == vId) {
                                                        val updatedCps = v.customPrices.map { cp ->
                                                            if (cp.id == cpId) cp.copy(customer = cust) else cp
                                                        }
                                                        v.copy(customPrices = updatedCps)
                                                    } else v
                                                }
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
                                            activeCustomPriceTarget?.let { (vId, cpId) ->
                                                editedVariants = editedVariants.map { v ->
                                                    if (v.id == vId) {
                                                        val updatedCps = v.customPrices.map { cp ->
                                                            if (cp.id == cpId) cp.copy(customer = cust) else cp
                                                        }
                                                        v.copy(customPrices = updatedCps)
                                                    } else v
                                                }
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

    // --- New Customer Dialog ---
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
                        coroutineScope.launch(Dispatchers.IO) {
                            val trimmed = newCustomerName.trim()
                            if (trimmed.isEmpty()) {
                                withContext(Dispatchers.Main) { customerError = "Customer name cannot be empty" }
                                return@launch
                            }
                            val existing = customerDao.findCustomerByName(trimmed)
                            if (existing != null) {
                                withContext(Dispatchers.Main) { customerError = "Customer already exists" }
                                return@launch
                            }
                            val cust = CustomerEntity(name = trimmed)
                            customerDao.insertCustomer(cust)
                            withContext(Dispatchers.Main) {
                                activeCustomPriceTarget?.let { (vId, cpId) ->
                                    editedVariants = editedVariants.map { v ->
                                        if (v.id == vId) {
                                            val updatedCps = v.customPrices.map { cp ->
                                                if (cp.id == cpId) cp.copy(customer = cust) else cp
                                            }
                                            v.copy(customPrices = updatedCps)
                                        } else v
                                    }
                                }
                                showNewCustomerDialog = false
                                Toast.makeText(context, "Customer added successfully", Toast.LENGTH_SHORT).show()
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

    // --- Delete Product Confirmation Dialog ---
    if (showDeleteConfirmationDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmationDialog = false },
            title = { Text("Delete Product") },
            text = { Text("Are you sure you want to delete this product? This action will perform a soft delete.") },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch(Dispatchers.IO) {
                            val now = System.currentTimeMillis()
                            val softDeleted = currentProduct.copy(
                                isDeleted = 1,
                                lastModifiedDate = now,
                                lastUpdateDate = now,
                                localChanges = true,
                                lastModifiedUserId = user.id
                            )
                            productDao.updateProduct(softDeleted)
                            ProductEventBus.notifyProductChanged()
                            withContext(Dispatchers.Main) {
                                showDeleteConfirmationDialog = false
                                Toast.makeText(context, "Product deleted successfully", Toast.LENGTH_SHORT).show()
                                onProductDeleted()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmationDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Audit Trail Dialog Popup
    if (showAuditTrailDialog) {
        AuditTrailDialog(
            productId = currentProduct.id,
            onDismiss = { showAuditTrailDialog = false }
        )
    }

    // Supplier Price History Dialog Popup
    if (showSupplierHistVariantId != null) {
        SupplierPriceHistoryDialog(
            variantId = showSupplierHistVariantId!!,
            variantName = currentVariants.find { it.id == showSupplierHistVariantId }?.name ?: "",
            onDismiss = { showSupplierHistVariantId = null }
        )
    }

    // Selling Price History Dialog Popup
    if (showSellingHistVariantId != null) {
        SellingPriceHistoryDialog(
            variantId = showSellingHistVariantId!!,
            variantName = currentVariants.find { it.id == showSellingHistVariantId }?.name ?: "",
            onDismiss = { showSellingHistVariantId = null }
        )
    }

    // Customer Price History Dialog Popup
    if (showCustomerHistTarget != null) {
        CustomerPriceHistoryDialog(
            variantId = showCustomerHistTarget!!.first,
            customerId = showCustomerHistTarget!!.second,
            variantName = currentVariants.find { it.id == showCustomerHistTarget!!.first }?.name ?: "",
            customerName = showCustomerHistTarget!!.third,
            onDismiss = { showCustomerHistTarget = null }
        )
    }

    // All Notes Dialog Popup
    if (showAllNotesDialog) {
        val dateFormat = remember { SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { showAllNotesDialog = false },
            title = { Text("All Notes (${productNotes.size})") },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(400.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(productNotes.sortedByDescending { it.lastModifiedDate }) { note ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(text = note.notes, style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "By: ${note.lastModifiedUser} on ${dateFormat.format(Date(note.lastModifiedDate))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllNotesDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

suspend fun generateAuditChanges(
    oldProduct: ProductEntity,
    oldVariants: List<ProductVariantEntity>,
    oldCatName: String,
    oldSupplierName: String,
    oldNotes: List<ProductNoteEntity>,
    newProductName: String,
    newDescription: String?,
    newCategoryId: String,
    newCategoryName: String,
    newSupplierId: String,
    newSupplierName: String,
    newVariants: List<EditVariantState>,
    newNotes: List<ProductNoteEntity>,
    productDao: ProductDao
): List<AuditChangeRecord> {
    val changes = mutableListOf<AuditChangeRecord>()

    if (oldProduct.name != newProductName) {
        changes.add(AuditChangeRecord(fieldName = "Product Name", prevValue = oldProduct.name, newValue = newProductName))
    }

    if (oldProduct.catId != newCategoryId) {
        changes.add(AuditChangeRecord(fieldName = "Category", prevValue = oldCatName, newValue = newCategoryName))
    }

    val oldDesc = oldProduct.description ?: ""
    val newDesc = newDescription ?: ""
    if (oldDesc != newDesc) {
        changes.add(AuditChangeRecord(fieldName = "Description", prevValue = oldDesc.ifEmpty { "(none)" }, newValue = newDesc.ifEmpty { "(none)" }))
    }

    if (oldProduct.supplierId != newSupplierId) {
        changes.add(AuditChangeRecord(fieldName = "Supplier", prevValue = oldSupplierName, newValue = newSupplierName))
    }

    val oldNotesMap = oldNotes.associateBy { it.id }
    val newNotesMap = newNotes.associateBy { it.id }

    for (newN in newNotes) {
        if (newN.id.isBlank() || !oldNotesMap.containsKey(newN.id)) {
            if (newN.notes.isNotBlank()) {
                changes.add(AuditChangeRecord(fieldName = "Note Added", prevValue = null, newValue = newN.notes))
            }
        } else {
            val oldN = oldNotesMap[newN.id]!!
            if (oldN.notes != newN.notes) {
                changes.add(AuditChangeRecord(fieldName = "Note Edited", prevValue = oldN.notes, newValue = newN.notes))
            }
        }
    }
    for (oldN in oldNotes) {
        if (!newNotesMap.containsKey(oldN.id)) {
            changes.add(AuditChangeRecord(fieldName = "Note Removed", prevValue = oldN.notes, newValue = null))
        }
    }

    val oldVariantsMap = oldVariants.associateBy { it.id }
    val handledOldVariantIds = mutableSetOf<String>()

    for (newV in newVariants) {
        if (newV.variantId.isBlank() || !oldVariantsMap.containsKey(newV.variantId)) {
            val vName = newV.variantName.ifBlank { newProductName }
            changes.add(AuditChangeRecord(fieldName = "Variant Added", prevValue = null, newValue = vName))
            changes.add(AuditChangeRecord(fieldName = "Supplier Price ($vName)", prevValue = null, newValue = newV.supplierPrice.ifBlank { "0.0" }))
            changes.add(AuditChangeRecord(fieldName = "Selling Price ($vName)", prevValue = null, newValue = newV.sellingPrice.ifBlank { "0.0" }))
            for (cp in newV.customPrices) {
                if (cp.customer != null && cp.price.isNotBlank()) {
                    changes.add(AuditChangeRecord(fieldName = "Custom Price ($vName - ${cp.customer.name})", prevValue = null, newValue = cp.price))
                }
            }
        } else {
            val oldV = oldVariantsMap[newV.variantId]!!
            handledOldVariantIds.add(oldV.id)

            val vName = newV.variantName.ifBlank { newProductName }
            if (oldV.name != vName) {
                changes.add(AuditChangeRecord(variantId = oldV.id, fieldName = "Variant Name", prevValue = oldV.name, newValue = vName))
            }
            val newSupPrice = newV.supplierPrice.toDoubleOrNull() ?: 0.0
            if (oldV.supplierPrice != newSupPrice) {
                changes.add(AuditChangeRecord(variantId = oldV.id, fieldName = "Supplier Price ($vName)", prevValue = oldV.supplierPrice.toString(), newValue = newSupPrice.toString()))
            }
            val newSellPrice = newV.sellingPrice.toDoubleOrNull() ?: 0.0
            if (oldV.sellingPrice != newSellPrice) {
                changes.add(AuditChangeRecord(variantId = oldV.id, fieldName = "Selling Price ($vName)", prevValue = oldV.sellingPrice.toString(), newValue = newSellPrice.toString()))
            }

            // Custom prices comparison
            val oldCustHist = productDao.getCustomerPriceHistoryForVariant(oldV.id)
            val oldCustPrices = mutableMapOf<String, Double>()
            for (h in oldCustHist) {
                if (h.customerId != null && !oldCustPrices.containsKey(h.customerId)) {
                    if (h.isDeleted == 0) {
                        oldCustPrices[h.customerId] = h.price
                    }
                }
            }

            val newCustPrices = mutableMapOf<String, Double>()
            val newCustEntities = mutableMapOf<String, String>()
            for (cp in newV.customPrices) {
                if (cp.customer != null && cp.price.isNotBlank()) {
                    val pVal = cp.price.toDoubleOrNull() ?: 0.0
                    newCustPrices[cp.customer.id] = pVal
                    newCustEntities[cp.customer.id] = cp.customer.name
                }
            }

            for ((custId, newPrice) in newCustPrices) {
                val custName = newCustEntities[custId] ?: "Customer"
                val oldPrice = oldCustPrices[custId]
                if (oldPrice == null) {
                    changes.add(AuditChangeRecord(variantId = oldV.id, customerId = custId, fieldName = "Custom Price ($vName - $custName)", prevValue = null, newValue = newPrice.toString()))
                } else if (oldPrice != newPrice) {
                    changes.add(AuditChangeRecord(variantId = oldV.id, customerId = custId, fieldName = "Custom Price ($vName - $custName)", prevValue = oldPrice.toString(), newValue = newPrice.toString()))
                }
            }

            for ((custId, oldPrice) in oldCustPrices) {
                if (!newCustPrices.containsKey(custId)) {
                    val cust = productDao.getCustomerById(custId)
                    val custName = cust?.name ?: "Customer"
                    changes.add(AuditChangeRecord(variantId = oldV.id, customerId = custId, fieldName = "Custom Price ($vName - $custName)", prevValue = oldPrice.toString(), newValue = "Removed"))
                }
            }
        }
    }

    for (oldV in oldVariants) {
        if (!handledOldVariantIds.contains(oldV.id)) {
            changes.add(AuditChangeRecord(variantId = oldV.id, fieldName = "Variant Removed", prevValue = oldV.name, newValue = null))
        }
    }

    return changes
}

@Composable
fun AuditTrailDialog(
    productId: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val productDao = remember { AppDatabase.getInstance(context).productDao() }
    var auditList by remember { mutableStateOf<List<Pair<ProductAuditTrailEntity, String>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(productId) {
        withContext(Dispatchers.IO) {
            val list = productDao.getAuditTrailForProduct(productId)
            val result = list.map { audit ->
                val userObj = productDao.getUserById(audit.userId)
                val userName = userObj?.userName ?: "System"
                audit to userName
            }
            withContext(Dispatchers.Main) {
                auditList = result
                isLoading = false
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Product Change History",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (auditList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No change history found.", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    val dateFormat = remember { SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()) }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(auditList) { (audit, userName) ->
                            val changes = remember(audit.changeDetailsJson) {
                                AuditJsonConverter.fromJson(audit.changeDetailsJson)
                            }
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = dateFormat.format(Date(audit.date)),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "By: $userName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                    changes.forEach { change ->
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = change.fieldName,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (change.prevValue != null) {
                                                    Text(
                                                        text = change.prevValue,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textDecoration = TextDecoration.LineThrough,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                        contentDescription = "to",
                                                        modifier = Modifier.size(14.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                    if (change.newValue != null) {
                                                        Text(
                                                            text = change.newValue,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                } else {
                                                    if (change.newValue != null) {
                                                        Text(
                                                            text = change.newValue,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
fun VariantDetailCard(
    variant: ProductVariantEntity,
    onShowSupplierHistory: () -> Unit,
    onShowSellingHistory: () -> Unit,
    onShowCustomerPriceHistory: (String, String, String) -> Unit
) {
    val context = LocalContext.current
    val productDao = remember { AppDatabase.getInstance(context).productDao() }
    var customPricesList by remember { mutableStateOf<List<Triple<String, String, Double>>>(emptyList()) }

    LaunchedEffect(variant.id) {
        withContext(Dispatchers.IO) {
            val histList = productDao.getCustomerPriceHistoryForVariant(variant.id)
            val latestCustPrices = mutableMapOf<String, Double>()
            for (h in histList) {
                if (h.customerId != null && !latestCustPrices.containsKey(h.customerId)) {
                    if (h.isDeleted == 0) {
                        latestCustPrices[h.customerId] = h.price
                    }
                }
            }
            val result = latestCustPrices.mapNotNull { (custId, price) ->
                val cust = productDao.getCustomerById(custId)
                if (cust != null) Triple(custId, cust.name, price) else null
            }
            withContext(Dispatchers.Main) {
                customPricesList = result
            }
        }
    }

    val numberFormat = remember {
        NumberFormat.getNumberInstance(Locale.getDefault()).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp, 8.dp, 12.dp, 8.dp)
        ) {
            // Variant Name & Unit
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = variant.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(8.dp))

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Supplier Price
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Supplier Price",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "₱${numberFormat.format(variant.supplierPrice)}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        IconButton(onClick = onShowSupplierHistory) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Supplier Price History",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    // Right: Default Selling Price
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Selling Price (Default)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "₱${numberFormat.format(variant.sellingPrice)}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val defaultMarkup = if (variant.supplierPrice > 0.0) (variant.sellingPrice - variant.supplierPrice) / variant.supplierPrice else null
                            MarkupLabel(markup = defaultMarkup)
                        }

                        IconButton(onClick = onShowSellingHistory) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Selling Price History",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            } else {
                // Portrait mode: dedicated rows
                // 1. Supplier Price Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Supplier Price",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "₱${numberFormat.format(variant.supplierPrice)}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    IconButton(onClick = onShowSupplierHistory) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Supplier Price History",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 2. Selling Price Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Selling Price (Default)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "₱${numberFormat.format(variant.sellingPrice)}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val defaultMarkup = if (variant.supplierPrice > 0.0) (variant.sellingPrice - variant.supplierPrice) / variant.supplierPrice else null
                        MarkupLabel(markup = defaultMarkup)
                    }

                    IconButton(onClick = onShowSellingHistory) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Selling Price History",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // 3. Custom Prices Section in Read Only mode
            if (customPricesList.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Custom Prices",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(3.dp))
                customPricesList.forEach { (custId, custName, price) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = custName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "₱${numberFormat.format(price)}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val cpMarkup = if (variant.supplierPrice > 0.0) (price - variant.supplierPrice) / variant.supplierPrice else null
                            MarkupLabel(markup = cpMarkup)
                        }

                        IconButton(onClick = { onShowCustomerPriceHistory(variant.id, custId, custName) }) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Customer Price History",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                }
            }
        }
    }
}

@Composable
fun SupplierPriceHistoryDialog(
    variantId: String,
    variantName: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val productDao = remember { AppDatabase.getInstance(context).productDao() }
    var historyList by remember { mutableStateOf<List<Pair<SupplierPriceHistEntity, String>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(variantId) {
        withContext(Dispatchers.IO) {
            val list = productDao.getSupplierPriceHistoryForVariant(variantId).filter { it.price > 0.0 }
            val result = list.map { hist ->
                val userObj = productDao.getUserById(hist.userId)
                val userName = userObj?.userName ?: "System"
                hist to userName
            }
            withContext(Dispatchers.Main) {
                historyList = result
                isLoading = false
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.7f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Supplier Price History ($variantName)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (historyList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No price history found.", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    val dateFormat = remember { SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()) }
                    val numberFormat = remember {
                        NumberFormat.getNumberInstance(Locale.getDefault()).apply {
                            minimumFractionDigits = 2
                            maximumFractionDigits = 2
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(historyList) { (hist, userName) ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = dateFormat.format(Date(hist.date)),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "By: $userName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Text(
                                        text = "₱${numberFormat.format(hist.price)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
fun SellingPriceHistoryDialog(
    variantId: String,
    variantName: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val productDao = remember { AppDatabase.getInstance(context).productDao() }
    var historyList by remember { mutableStateOf<List<Triple<CustomerPriceHistEntity, String, String?>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(variantId) {
        withContext(Dispatchers.IO) {
            val list = productDao.getCustomerPriceHistoryForVariant(variantId)
                .filter { (it.isDefaultPrice == 1 || it.customerId == null) && it.price > 0.0 }
            val result = list.map { hist ->
                val userObj = productDao.getUserById(hist.userId)
                val userName = userObj?.userName ?: "System"
                Triple(hist, userName, null)
            }
            withContext(Dispatchers.Main) {
                historyList = result
                isLoading = false
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.75f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Selling Price History ($variantName)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (historyList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No selling price history found.", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    val dateFormat = remember { SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()) }
                    val numberFormat = remember {
                        NumberFormat.getNumberInstance(Locale.getDefault()).apply {
                            minimumFractionDigits = 2
                            maximumFractionDigits = 2
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(historyList) { (hist, userName, _) ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = dateFormat.format(Date(hist.date)),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "By: $userName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Default Selling Price",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }

                                    Text(
                                        text = "₱${numberFormat.format(hist.price)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
fun CustomerPriceHistoryDialog(
    variantId: String,
    customerId: String,
    variantName: String,
    customerName: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val productDao = remember { AppDatabase.getInstance(context).productDao() }
    var historyList by remember { mutableStateOf<List<Pair<CustomerPriceHistEntity, String>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(variantId, customerId) {
        withContext(Dispatchers.IO) {
            val list = productDao.getCustomerPriceHistoryForVariant(variantId)
                .filter { it.customerId == customerId && it.isDeleted == 0 && it.price > 0.0 }
            val result = list.map { hist ->
                val userObj = productDao.getUserById(hist.userId)
                val userName = userObj?.userName ?: "System"
                hist to userName
            }
            withContext(Dispatchers.Main) {
                historyList = result
                isLoading = false
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.7f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Customer Price History ($customerName - $variantName)",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (historyList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No customer price history found.", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    val dateFormat = remember { SimpleDateFormat("yyyy-MMM-dd HH:mm", Locale.getDefault()) }
                    val numberFormat = remember {
                        NumberFormat.getNumberInstance(Locale.getDefault()).apply {
                            minimumFractionDigits = 2
                            maximumFractionDigits = 2
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(historyList) { (hist, userName) ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = dateFormat.format(Date(hist.date)),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "By: $userName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Text(
                                        text = "₱${numberFormat.format(hist.price)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Close")
                }
            }
        }
    }
}
