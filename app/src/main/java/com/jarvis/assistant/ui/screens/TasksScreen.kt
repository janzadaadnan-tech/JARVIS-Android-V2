package com.jarvis.assistant.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.model.ReminderItem
import com.jarvis.assistant.data.model.RepeatInterval
import com.jarvis.assistant.ui.components.HoloBackdrop
import com.jarvis.assistant.ui.components.HoloCard
import com.jarvis.assistant.ui.components.HoloHeader
import com.jarvis.assistant.ui.components.HoloStatusBadge
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.LocalJarvisHudStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun TasksScreen(
    reminders: List<ReminderItem>,
    onAddReminder: (ReminderItem) -> Unit,
    onUpdateReminder: (ReminderItem) -> Unit,
    onToggleCompleted: (String) -> Unit,
    onDeleteReminder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hud = LocalJarvisHudStyle.current
    var showCompleted by remember { mutableStateOf(false) }
    var editingReminder by remember { mutableStateOf<ReminderItem?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    val activeCount = remember(reminders) { reminders.count { !it.isCompleted } }
    val doneCount = remember(reminders) { reminders.count { it.isCompleted } }
    val displayed = remember(reminders, showCompleted) {
        if (showCompleted) reminders.filter { it.isCompleted }.sortedByDescending { it.triggerAtMillis }
        else reminders.filter { !it.isCompleted }.sortedBy { it.triggerAtMillis }
    }

    HoloBackdrop(modifier = modifier) {
        Scaffold(
            containerColor = Color.Transparent,
            floatingActionButton = {
                FloatingActionButton(
                    onClick = {
                        editingReminder = null
                        showDialog = true
                    },
                    containerColor = hud.primary,
                    modifier = Modifier.testTag("add_reminder_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add reminder", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                HoloHeader(
                    title = "Reminders & Tasks",
                    subtitle = "Scheduled reminders & alarms",
                    trailing = {
                        HoloStatusBadge(
                            label = "$activeCount ACTIVE",
                            accentColor = if (activeCount > 0) hud.goldAccent else JarvisEmerald
                        )
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showCompleted,
                        onClick = { showCompleted = false },
                        label = { Text("Active ($activeCount)") },
                        modifier = Modifier.testTag("active_reminders_chip")
                    )
                    FilterChip(
                        selected = showCompleted,
                        onClick = { showCompleted = true },
                        label = { Text("History ($doneCount)") },
                        modifier = Modifier.testTag("history_reminders_chip")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                if (displayed.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = hud.primary.copy(alpha = 0.65f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            if (showCompleted) "No completed reminders yet" else "No active reminders",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Tap + or say \"Remind me in 15 min to drink water\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(displayed, key = { it.id }) { item ->
                            ReminderCard(
                                item = item,
                                onToggle = { onToggleCompleted(item.id) },
                                onEdit = {
                                    editingReminder = item
                                    showDialog = true
                                },
                                onDelete = { onDeleteReminder(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        ReminderEditorDialog(
            initial = editingReminder,
            onDismiss = { showDialog = false },
            onSave = { item ->
                if (editingReminder == null) onAddReminder(item) else onUpdateReminder(item)
                showDialog = false
            }
        )
    }
}

@Composable
private fun ReminderCard(
    item: ReminderItem,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val hud = LocalJarvisHudStyle.current
    val formattedDate = remember(item.triggerAtMillis) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(item.triggerAtMillis))
    }
    val accent = when {
        item.isCompleted -> JarvisEmerald
        item.isAlarm -> JarvisAmber
        else -> hud.primary
    }

    HoloCard(accentColor = accent, cornerLength = 10.dp, contentPadding = 8.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (item.isCompleted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = if (item.isCompleted) "Mark pending" else "Mark completed",
                    tint = if (item.isCompleted) JarvisEmerald else hud.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    textDecoration = if (item.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (item.isAlarm) Icons.Filled.Alarm else Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "$formattedDate • ${item.repeatInterval.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.notes.isNotBlank()) {
                    Text(
                        text = item.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit reminder", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete reminder", tint = JarvisRose)
            }
        }
    }
}

@Composable
private fun ReminderEditorDialog(
    initial: ReminderItem?,
    onDismiss: () -> Unit,
    onSave: (ReminderItem) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var repeat by remember { mutableStateOf(initial?.repeatInterval ?: RepeatInterval.ONCE) }
    var isAlarm by remember { mutableStateOf(initial?.isAlarm ?: false) }
    var triggerMillis by remember {
        mutableLongStateOf(initial?.triggerAtMillis ?: (System.currentTimeMillis() + 30 * 60_000L))
    }

    val preview = remember(triggerMillis) {
        SimpleDateFormat("EEE, MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(triggerMillis))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Reminder" else "Edit Reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = triggerMillis }
                        DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                cal.set(year, month, day)
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute ->
                                        cal.set(Calendar.HOUR_OF_DAY, hour)
                                        cal.set(Calendar.MINUTE, minute)
                                        cal.set(Calendar.SECOND, 0)
                                        triggerMillis = cal.timeInMillis
                                    },
                                    cal.get(Calendar.HOUR_OF_DAY),
                                    cal.get(Calendar.MINUTE),
                                    false
                                ).show()
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(preview)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(RepeatInterval.entries) { option ->
                        FilterChip(
                            selected = repeat == option,
                            onClick = { repeat = option },
                            label = { Text(option.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Alarm sound", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isAlarm, onCheckedChange = { isAlarm = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = (initial ?: ReminderItem(
                        title = title.trim(),
                        triggerAtMillis = triggerMillis
                    )).copy(
                        title = title.trim(),
                        notes = notes.trim(),
                        triggerAtMillis = triggerMillis,
                        repeatInterval = repeat,
                        isAlarm = isAlarm
                    )
                    onSave(result)
                },
                enabled = title.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
