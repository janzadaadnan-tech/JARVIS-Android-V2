package com.jarvis.assistant.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.ContactMatch
import com.jarvis.assistant.data.model.PendingConfirmation
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder

@Composable
fun ConfirmationDialog(
    confirmation: PendingConfirmation,
    onConfirm: (editedMessage: String?) -> Unit,
    onSelectContact: (ContactMatch) -> Unit = {},
    onDismiss: () -> Unit
) {
    val isDestructive = confirmation is PendingConfirmation.ClearHistory ||
        confirmation is PendingConfirmation.ClearMemory

    val isWhatsApp = confirmation is PendingConfirmation.SendWhatsApp
    val isContactPicker = confirmation is PendingConfirmation.SelectWhatsAppContact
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
                if (confirmation is PendingConfirmation.SelectWhatsAppContact) {
                    confirmation.matches.forEachIndexed { index, contact ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, JarvisSurfaceBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelectContact(contact) }
                                .testTag("whatsapp_contact_option_$index")
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(contact.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    contact.phoneNumber,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (isWhatsApp) {
                    OutlinedTextField(
                        value = whatsappDraft,
                        onValueChange = { whatsappDraft = it },
                        label = { Text("Message to prefill in WhatsApp") },
                        placeholder = { Text("Type your message or leave empty to write in WhatsApp") },
                        minLines = 2,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("whatsapp_draft_input")
                    )
                }
            }
        },
        confirmButton = {
            if (!isContactPicker) {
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
