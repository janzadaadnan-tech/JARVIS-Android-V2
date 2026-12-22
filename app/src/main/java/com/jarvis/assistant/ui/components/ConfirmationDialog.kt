package com.jarvis.assistant.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.ui.theme.JarvisRose

@Composable
fun ConfirmationDialog(
    confirmation: PendingConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDestructive = confirmation is PendingConfirmation.ClearHistory ||
        confirmation is PendingConfirmation.ClearMemory

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = if (isDestructive) JarvisRose else MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(confirmation.title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(confirmation.description, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) JarvisRose else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("confirm_action_button")
            ) {
                Text(if (isDestructive) "Clear" else "Confirm")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_action_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
