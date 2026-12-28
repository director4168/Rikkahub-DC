/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.components.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.Delete01
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.model.Conversation
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupTask
import com.re.rikkahub.DCarter.ui.pages.home.GroupModelPickerBox
import me.rerere.ai.provider.ModelType
import com.re.rikkahub.DCarter.data.model.resolveAssistant
import com.re.rikkahub.DCarter.ui.components.ui.UIAvatar
import com.re.rikkahub.DCarter.ui.components.ui.longPressReorder
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

/** 群聊任务管理页：查看/删除任务、手动追加任务、执行任务 */
@Composable
internal fun GroupTasksPage(
    conversation: Conversation,
    settings: Settings,
    onAddTask: (modelId: Uuid, task: String) -> Unit,
    onRemoveTask: (index: Int) -> Unit,
    onUpdateTask: (index: Int, task: GroupTask) -> Unit = { _, _ -> },
    onMoveTask: (from: Int, to: Int) -> Unit = { _, _ -> },
    onRunTasks: () -> Unit,
    onBack: () -> Unit,
) {
    val group = conversation.group ?: return
    var showAddDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<Pair<Int, GroupTask>?>(null) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        if (from.index != to.index) onMoveTask(from.index, to.index)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.7f)
            .padding(horizontal = 16.dp),
    ) {
        SheetHeader(
            title = stringResource(R.string.group_chat_tasks_title),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
                }
            },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (group.tasks.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.group_chat_tasks_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            itemsIndexed(group.tasks, key = { _, task -> task.id }) { index, task ->
                ReorderableItem(state = reorderState, key = task.id) { isDragging ->
                    val member = group.members.firstOrNull { it.id == task.agentId }
                    val assistant = member?.resolveAssistant(settings)
                    val name = assistant?.name?.takeIf { it.isNotBlank() }
                        ?: member?.assistantId?.toString()?.take(8)
                        ?: "?"
                    val status = when {
                        task.failed -> stringResource(R.string.group_chat_status_failed)
                        task.skipped -> stringResource(R.string.group_chat_task_skipped)
                        else -> null
                    }
                    ListItem(
                        modifier = longPressReorder(isDragging),
                        onClick = { editingTask = index to task },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        leadingContent = {
                            UIAvatar(
                                name = name,
                                value = assistant?.avatar ?: com.re.rikkahub.DCarter.data.model.Avatar.Dummy,
                                modifier = Modifier.size(32.dp),
                            )
                        },
                        supportingContent = {
                            Column {
                                Text(task.task, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (status != null) {
                                    Text(
                                        text = status,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = !task.skipped,
                                    onCheckedChange = { checked ->
                                        onUpdateTask(index, task.copy(skipped = !checked))
                                    },
                                )
                                IconButton(onClick = { onRemoveTask(index) }) {
                                    Icon(HugeIcons.Delete01, contentDescription = stringResource(R.string.delete))
                                }
                            }
                        },
                    ) {
                        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(HugeIcons.Add01, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.group_chat_add_task),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                    FilledTonalButton(
                        onClick = onRunTasks,
                        enabled = group.tasks.any { !it.skipped },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.group_chat_run_tasks))
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddGroupTaskDialog(
            settings = settings,
            onConfirm = { modelId, text ->
                showAddDialog = false
                onAddTask(modelId, text)
            },
            onDismiss = { showAddDialog = false },
        )
    }

    editingTask?.let { (index, task) ->
        var text by remember(index, task.task) { mutableStateOf(task.task) }
        AlertDialog(
            onDismissRequest = { editingTask = null },
            title = { Text(stringResource(R.string.group_chat_edit_task)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editingTask = null
                        if (text.isNotBlank()) onUpdateTask(index, task.copy(task = text.trim()))
                    },
                    enabled = text.isNotBlank(),
                ) {
                    Text(stringResource(R.string.group_chat_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTask = null }) {
                    Text(stringResource(R.string.group_chat_cancel))
                }
            },
        )
    }
}

@Composable
private fun AddGroupTaskDialog(
    settings: Settings,
    onConfirm: (modelId: Uuid, task: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val chatProviders = remember(settings.providers) {
        settings.providers.filter { provider ->
            provider.enabled && provider.models.any { model -> model.type == ModelType.CHAT }
        }
    }
    val defaultModelId = remember(chatProviders, settings.chatModelId) {
        chatProviders.flatMap { it.models }.firstOrNull { it.id == settings.chatModelId }?.id
            ?: chatProviders.flatMap { it.models }.firstOrNull { it.type == ModelType.CHAT }?.id
    }
    var selectedModelId by remember { mutableStateOf(defaultModelId) }
    var taskText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_chat_add_task)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = taskText,
                    onValueChange = { taskText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.group_chat_task_content)) },
                    minLines = 3,
                    maxLines = 8,
                )
                Text(
                    text = stringResource(R.string.group_chat_task_agent_model),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GroupModelPickerBox(
                    providers = chatProviders,
                    currentModel = selectedModelId,
                    selectedIds = null,
                    multiSelect = false,
                    onSelect = { selectedModelId = it.id },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val modelId = selectedModelId ?: return@TextButton
                    onConfirm(modelId, taskText)
                },
                enabled = selectedModelId != null && taskText.isNotBlank(),
            ) {
                Text(stringResource(R.string.group_chat_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.group_chat_cancel))
            }
        },
    )
}
