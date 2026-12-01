package com.yangtang.moneyledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yangtang.moneyledger.data.Category

/** 分类按钮组：每类一个色点，「未分类」放最后。 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CategoryChips(
    categories: List<Category>,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    compact: Boolean = false
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        categories.forEach { c ->
            val color = categoryColor(categories, c.id)
            FilterChip(
                selected = selected == c.id,
                onClick = { onSelect(c.id) },
                label = { Text(c.name, fontSize = if (compact) 12.sp else 13.sp) },
                leadingIcon = { Box(Modifier.size(8.dp).background(color, CircleShape)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = color.copy(alpha = 0.18f),
                    selectedLabelColor = Graphite,
                    labelColor = Graphite
                )
            )
        }
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("未分类", fontSize = if (compact) 12.sp else 13.sp) },
            leadingIcon = { Box(Modifier.size(8.dp).background(UncategorizedColor, CircleShape)) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = UncategorizedColor.copy(alpha = 0.25f),
                selectedLabelColor = Graphite,
                labelColor = Graphite
            )
        )
    }
}
