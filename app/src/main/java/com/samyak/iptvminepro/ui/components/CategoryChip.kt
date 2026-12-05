package com.samyak.iptvminepro.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryChip(
    category: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = { Text(text = if (category == com.samyak.iptvminepro.model.Channel.DEFAULT_CATEGORY) androidx.compose.ui.res.stringResource(com.samyak.iptvminepro.R.string.i18n_uncategorized) else category) },
        modifier = modifier
    )
}
