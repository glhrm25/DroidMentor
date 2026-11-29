package com.example.droidmentor.ui.chat.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.droidmentor.R
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/**
 * Replaces a user's message bubble with a text field, to write its new text.
 *
 * @param text The text currently in the field.
 * @param onTextChange Callback triggered whenever the text changes.
 * @param onConfirm Callback triggered when the user confirms the edit.
 * @param onCancel Callback triggered when the user gives up editing.
 * @param confirmEnabled Whether the edit can be confirmed (e.g. not blank).
 */
@Composable
fun EditMessageBubble(
    text: String,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    confirmEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }

    // Opens the keyboard as soon as the field appears
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .focusRequester(focusRequester),
            shape = RoundedCornerShape(20.dp),
            maxLines = 6
        )

        Row {
            IconButton(onClick = onCancel) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.message_edit_cancel_desc)
                )
            }
            IconButton(onClick = onConfirm, enabled = confirmEnabled) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = stringResource(R.string.message_edit_confirm_desc)
                )
            }
        }
    }
}