package com.example.droidmentor.ui.chat.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.example.droidmentor.R

/**
 * Top app bar composable for the chat screen, displaying the screen [title] and a back
 * navigation icon button.
 *
 * Styled with Material 3 `primaryContainer` colors and uses an auto-mirrored back arrow
 * to support both left-to-right and right-to-left layouts.
 *
 * @param title Text displayed as the title of the top app bar.
 * @param onNavigateBack Callback invoked when the user taps the back navigation icon.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBarBanner(title: String, onNavigateBack: () -> Unit ) {
    TopAppBar(
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        navigationIcon = {
            IconButton(
                onClick = { onNavigateBack() }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.back_button_desc)
                )
            }
        }
    )
}