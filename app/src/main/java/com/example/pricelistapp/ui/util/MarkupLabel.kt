package com.example.pricelistapp.ui.util

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun MarkupLabel(
    markup: Double?,
    modifier: Modifier = Modifier
) {
    if (markup == null) return
    val isLower = markup < 0
    val icon = if (isLower) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward
    val color = if (isLower) MaterialTheme.colorScheme.error else Color(0xFF2E7D32)
    val text = String.format(Locale.getDefault(), "%.2f%%", markup * 100)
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
