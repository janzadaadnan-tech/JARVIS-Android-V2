package com.jarvis.assistant.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.ui.theme.JarvisRose

@Composable
fun ConfirmationDialog(
    confirmation: PendingConfirmation,
    onConfirm: (editedMessage: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val isDestructive = confirmation is PendingConfirmation.ClearHistory ||
        confirmation is PendingConfirmation.ClearMemory

    val isWhatsApp = confirmation is PendingConfirmation.SendWhatsApp
    var whatsappDraft by remember(confirmation) {
        mutableStateOf(
            if (confirmation is PendingConfirmation.SendWhatsApp) confirmation.messageBody else ""
        )
    }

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
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(confirmation.description, style = MaterialTheme.typography.bodyMedium)
                if (isWhatsApp) {
                    OutlinedTextField(
                        value = whatsappDraft,
                        onValueChange = { whatsappDraft = it },
                        label = { Text("Message to prefill in WhatsApp") },
                        placeholder = { Text("Type your message or leave empty to write in WhatsApp") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("whatsapp_draft_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(if (isWhatsApp) whatsappDraft.trim() else null)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) JarvisRose else MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("confirm_action_button")
            ) {
                Text(
                    when {
                        isDestructive -> "Clear"
                        isWhatsApp -> "Open WhatsApp"
                        else -> "Confirm"
                    }
                )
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
