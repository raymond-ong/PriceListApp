package com.example.pricelistapp.ui.main

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.LastPage
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.pricelistapp.data.local.ProductWithVariants
import com.example.pricelistapp.data.local.User
import com.example.pricelistapp.ui.login.UserRole
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SearchTabContent(
    user: User,
    currentRole: UserRole,
    selectedProduct: ProductWithVariants? = null,
    onProductClick: (ProductWithVariants) -> Unit,
    viewModel: SearchViewModel = viewModel()
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTenInchTablet = configuration.smallestScreenWidthDp >= 720
    val searchQuery by viewModel.searchQuery.collectAsState()
    val paginatedProducts by viewModel.paginatedProducts.collectAsState()
    val currentPage by viewModel.currentPage.collectAsState()
    val totalPages by viewModel.totalPages.collectAsState()
    val totalRecords by viewModel.totalRecords.collectAsState()

    val listState = rememberLazyListState()

    LaunchedEffect(paginatedProducts, isTenInchTablet) {
        if (isTenInchTablet && selectedProduct == null && paginatedProducts.isNotEmpty()) {
            onProductClick(paginatedProducts.first())
        }
    }

    // Automatically scroll to the top of the list whenever the page changes
    LaunchedEffect(currentPage) {
        listState.scrollToItem(0)
    }

    // Refresh products when tab is displayed / resumed
    LaunchedEffect(Unit) {
        viewModel.loadProducts()
    }

    val coroutineScope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var pullOffset by remember { mutableStateOf(0f) }
    val maxPull = 150f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        if (PendingUploadState.productChanges.total > 0) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clickable {
                        viewModel.refresh()
                        viewModel.firstPage()
                        Toast.makeText(context, "Card list updated successfully", Toast.LENGTH_SHORT).show()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${PendingUploadState.productChanges.total} Product changes were made by ${PendingUploadState.clientUserName ?: "client"}. Pull down or tap here to refresh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Small label on top of the search textbox
        Text(
            text = "Search by product name, description, or variant",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))

        var isFocused by remember { mutableStateOf(false) }

        // 1. Textbox for Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.updateSearchQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { isFocused = it.isFocused },
            placeholder = {
                if (!isFocused) {
                    Text("Search products...")
                }
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search"
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Search"
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Top Paginator (Symmetrical)
        PaginatorBar(
            currentPage = currentPage,
            totalPages = totalPages,
            onFirst = { viewModel.firstPage() },
            onPrev = { viewModel.prevPage() },
            onNext = { viewModel.nextPage() },
            onLast = { viewModel.lastPage() }
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 2. Search Results List (LazyColumn with pull-to-refresh on list itself)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(listState) {
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        var currentDown = down
                        pullOffset = 0f
                        do {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull() ?: break
                            if (change.pressed) {
                                val dy = change.position.y - currentDown.position.y
                                val isAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                                if (dy > 0f && isAtTop) {
                                    pullOffset = (pullOffset + dy * 0.25f).coerceAtMost(maxPull)
                                    change.consume()
                                }
                                currentDown = change
                            } else {
                                if (pullOffset > 90f && !isRefreshing) {
                                    isRefreshing = true
                                    coroutineScope.launch {
                                        viewModel.refresh()
                                        viewModel.firstPage()
                                        Toast.makeText(context, "Card list updated successfully", Toast.LENGTH_SHORT).show()
                                        delay(400L)
                                        isRefreshing = false
                                    }
                                }
                                pullOffset = 0f
                                break
                            }
                        } while (true)
                    }
                }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Record count label placed at the bottom of the top paginator, scrolling together with cards
                item {
                    val countLabel = if (searchQuery.isBlank()) {
                        "Last $totalRecords modified products"
                    } else {
                        "$totalRecords records found"
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                if (paginatedProducts.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (searchQuery.isBlank()) "No recent modified products found." else "No products found matching '$searchQuery'.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    itemsIndexed(paginatedProducts) { index, item ->
                        val globalIndex = (currentPage - 1) * viewModel.pageSize + index + 1
                        val isSelected = selectedProduct?.product?.id == item.product.id
                        ProductCard(index = globalIndex, item = item, isSelected = isSelected, onClick = { onProductClick(item) })
                    }
                }

                // Bottom Paginator Bar as last item in list
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    PaginatorBar(
                        currentPage = currentPage,
                        totalPages = totalPages,
                        onFirst = { viewModel.firstPage() },
                        onPrev = { viewModel.prevPage() },
                        onNext = { viewModel.nextPage() },
                        onLast = { viewModel.lastPage() }
                    )
                }
            }

            if (isRefreshing || pullOffset > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    LinearProgressIndicator(
                        progress = { (pullOffset / maxPull).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun PaginatorBar(
    currentPage: Int,
    totalPages: Int,
    onFirst: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            IconButton(
                onClick = onFirst,
                enabled = currentPage > 1
            ) {
                Icon(Icons.Default.FirstPage, contentDescription = "First Page")
            }
            IconButton(
                onClick = onPrev,
                enabled = currentPage > 1
            ) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous Page")
            }
            Text(
                text = "Page $currentPage of $totalPages",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            IconButton(
                onClick = onNext,
                enabled = currentPage < totalPages
            ) {
                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next Page")
            }
            IconButton(
                onClick = onLast,
                enabled = currentPage < totalPages
            ) {
                Icon(Icons.AutoMirrored.Filled.LastPage, contentDescription = "Last Page")
            }
        }
    }
}

@Composable
fun ProductCard(index: Int, item: ProductWithVariants, isSelected: Boolean = false, onClick: () -> Unit) {
    val product = item.product
    val variants = item.variants

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
        ),
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 36.dp)
            ) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (!product.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = product.description ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Spacer(modifier = Modifier.height(4.dp))

                val numberFormat = remember {
                    java.text.NumberFormat.getNumberInstance(Locale.getDefault()).apply {
                        minimumFractionDigits = 2
                        maximumFractionDigits = 2
                    }
                }

                variants.forEachIndexed { vIndex, variant ->
                    if (vIndex > 0) {
                        Spacer(modifier = Modifier.height(2.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = variant.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Sup",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "₱${numberFormat.format(variant.supplierPrice)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Sell",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "₱${numberFormat.format(variant.sellingPrice)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier.align(Alignment.TopEnd),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "#$index",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
