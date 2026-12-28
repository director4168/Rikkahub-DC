/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.pages.home

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Fullscreen
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.datastore.findModelById
import com.re.rikkahub.DCarter.data.model.Assistant
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupRole
import com.re.rikkahub.DCarter.ui.components.ai.ModelList
import com.re.rikkahub.DCarter.ui.components.ui.UIAvatar
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import kotlin.uuid.Uuid

private enum class GroupAgentSource { MODEL, ASSISTANT }

// 群聊模型选择框的高度上限，和对话界面的模型选择（ModelList）一致
private val GroupModelBoxHeight = 240.dp

/** 新建对话前先选模式：普通对话或群聊对话 */
@Composable
fun NewConversationModeDialog(
    onNormalChat: () -> Unit,
    onGroupChat: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_page_new_conversation)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ListItem(
                    onClick = onNormalChat,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    supportingContent = { Text(stringResource(R.string.group_chat_mode_normal_desc)) },
                ) {
                    Text(stringResource(R.string.group_chat_mode_normal))
                }
                ListItem(
                    onClick = onGroupChat,
                    shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    supportingContent = { Text(stringResource(R.string.group_chat_mode_group_desc)) },
                ) {
                    Text(stringResource(R.string.group_chat_mode_group))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.group_chat_cancel))
            }
        },
    )
}

/**
 * 新建群聊：选主 Agent（必选）、审查 Agent（可选）和子 Agent（可多选）。
 * 每个角色默认选模型（复用对话界面的模型选择，放在有高度上限的框内），也可以切换成选助手。
 */
@Composable
fun NewGroupChatSheet(
    settings: Settings,
    onConfirm: (members: List<GroupMember>) -> Unit,
    onDismiss: () -> Unit,
    onDeleteTemplate: (String) -> Unit = {},
    onRenameTemplate: (String, String) -> Unit = { _, _ -> },
) {
    var showManageTemplates by remember { mutableStateOf(false) }
    var renamingTemplate by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val assistants = settings.assistants
    val chatProviders = remember(settings.providers) {
        settings.providers.filter { provider ->
            provider.enabled && provider.models.any { model -> model.type == ModelType.CHAT }
        }
    }
    val defaultModelId = remember(chatProviders, settings.chatModelId) {
        chatProviders.flatMap { it.models }.firstOrNull { it.id == settings.chatModelId }?.id
            ?: chatProviders.flatMap { it.models }.firstOrNull { it.type == ModelType.CHAT }?.id
    }

    // 主 Agent 默认用当前普通对话选中的助手，跟随它的模型、工作区等设置
    val currentAssistant = assistants.firstOrNull { it.id == settings.assistantId }
    var mainSource by remember {
        mutableStateOf(if (currentAssistant != null) GroupAgentSource.ASSISTANT else GroupAgentSource.MODEL)
    }
    var mainModelId by remember { mutableStateOf(defaultModelId) }
    var mainAssistantId by remember { mutableStateOf(currentAssistant?.id ?: assistants.firstOrNull()?.id) }

    var reviewerSource by remember { mutableStateOf(GroupAgentSource.MODEL) }
    var reviewerModelId by remember { mutableStateOf<Uuid?>(null) }
    var reviewerAssistantId by remember { mutableStateOf<Uuid?>(null) }

    var subSource by remember { mutableStateOf(GroupAgentSource.MODEL) }
    var subModelIds by remember { mutableStateOf(setOf<Uuid>()) }
    var subAssistantIds by remember { mutableStateOf(setOf<Uuid>()) }

    val members = buildList {
        if (mainSource == GroupAgentSource.MODEL) {
            mainModelId?.let { add(GroupMember(role = GroupRole.MAIN, modelId = it)) }
        } else {
            mainAssistantId?.let { add(GroupMember(role = GroupRole.MAIN, assistantId = it)) }
        }
        if (reviewerSource == GroupAgentSource.MODEL) {
            reviewerModelId?.let { add(GroupMember(role = GroupRole.REVIEWER, modelId = it)) }
        } else {
            reviewerAssistantId?.let { add(GroupMember(role = GroupRole.REVIEWER, assistantId = it)) }
        }
        subModelIds.forEach { add(GroupMember(role = GroupRole.SUB, modelId = it)) }
        subAssistantIds.forEach { add(GroupMember(role = GroupRole.SUB, assistantId = it)) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item {
                Text(
                    text = stringResource(R.string.group_chat_new),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            if (settings.groupTemplates.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.group_chat_templates),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { showManageTemplates = true }) {
                                Text(stringResource(R.string.group_chat_manage_templates))
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            settings.groupTemplates.forEach { template ->
                                AssistChip(
                                    onClick = {
                                        val main = template.members.firstOrNull { it.role == GroupRole.MAIN }
                                        if (main != null) {
                                            if (main.isModelBased) {
                                                mainSource = GroupAgentSource.MODEL
                                                main.modelId?.let { mainModelId = it }
                                            } else {
                                                mainSource = GroupAgentSource.ASSISTANT
                                                main.assistantId?.let { mainAssistantId = it }
                                            }
                                        }
                                        val reviewer = template.members.firstOrNull { it.role == GroupRole.REVIEWER }
                                        if (reviewer == null) {
                                            reviewerModelId = null
                                            reviewerAssistantId = null
                                        } else if (reviewer.isModelBased) {
                                            reviewerSource = GroupAgentSource.MODEL
                                            reviewerModelId = reviewer.modelId
                                            reviewerAssistantId = null
                                        } else {
                                            reviewerSource = GroupAgentSource.ASSISTANT
                                            reviewerAssistantId = reviewer.assistantId
                                            reviewerModelId = null
                                        }
                                        val subs = template.members.filter { it.role == GroupRole.SUB }
                                        val modelSubs = subs.filter { it.isModelBased }.mapNotNull { it.modelId }
                                        val assistantSubs = subs.filter { !it.isModelBased }.mapNotNull { it.assistantId }
                                        subModelIds = modelSubs.toSet()
                                        subAssistantIds = assistantSubs.toSet()
                                        subSource = if (modelSubs.isNotEmpty() || assistantSubs.isEmpty()) {
                                            GroupAgentSource.MODEL
                                        } else {
                                            GroupAgentSource.ASSISTANT
                                        }
                                    },
                                    label = { Text(template.name) },
                                )
                            }
                        }
                    }
                }
            }

            item {
                val selectedName = if (mainSource == GroupAgentSource.MODEL) {
                    mainModelId?.let { settings.findModelById(it)?.displayName }
                } else {
                    assistants.firstOrNull { it.id == mainAssistantId }?.name
                }
                GroupSectionHeader(
                    title = stringResource(R.string.group_chat_choose_main),
                    selectedName = selectedName,
                    source = mainSource,
                    onSourceChange = { mainSource = it },
                )
            }
            if (mainSource == GroupAgentSource.MODEL) {
                item(key = "main-model") {
                    GroupModelPickerBox(
                        providers = chatProviders,
                        currentModel = mainModelId,
                        selectedIds = null,
                        multiSelect = false,
                        onSelect = { mainModelId = it.id },
                    )
                }
            } else {
                items(assistants, key = { "main-assistant-${it.id}" }) { assistant ->
                    GroupAssistantRow(
                        assistant = assistant,
                        selected = mainAssistantId == assistant.id,
                        trailing = { RadioButton(selected = mainAssistantId == assistant.id, onClick = null) },
                        onClick = {
                            mainAssistantId = assistant.id
                            if (reviewerAssistantId == assistant.id) reviewerAssistantId = null
                            subAssistantIds = subAssistantIds - assistant.id
                        },
                    )
                }
            }

            item {
                val selectedName = if (reviewerSource == GroupAgentSource.MODEL) {
                    reviewerModelId?.let { settings.findModelById(it)?.displayName }
                } else {
                    assistants.firstOrNull { it.id == reviewerAssistantId }?.name
                } ?: stringResource(R.string.group_chat_reviewer_none)
                GroupSectionHeader(
                    title = stringResource(R.string.group_chat_choose_reviewer),
                    selectedName = selectedName,
                    source = reviewerSource,
                    onSourceChange = { reviewerSource = it },
                )
            }
            item {
                val noneSelected = if (reviewerSource == GroupAgentSource.MODEL) {
                    reviewerModelId == null
                } else {
                    reviewerAssistantId == null
                }
                ListItem(
                    onClick = {
                        reviewerModelId = null
                        reviewerAssistantId = null
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                    selected = noneSelected,
                    trailingContent = { RadioButton(selected = noneSelected, onClick = null) },
                ) {
                    Text(stringResource(R.string.group_chat_reviewer_none))
                }
            }
            if (reviewerSource == GroupAgentSource.MODEL) {
                item(key = "reviewer-model") {
                    GroupModelPickerBox(
                        providers = chatProviders,
                        currentModel = reviewerModelId,
                        selectedIds = null,
                        multiSelect = false,
                        onSelect = { model ->
                            reviewerModelId = if (reviewerModelId == model.id) null else model.id
                        },
                    )
                }
            } else {
                items(
                    assistants.filter { it.id != mainAssistantId || mainSource == GroupAgentSource.MODEL },
                    key = { "reviewer-assistant-${it.id}" },
                ) { assistant ->
                    GroupAssistantRow(
                        assistant = assistant,
                        selected = reviewerAssistantId == assistant.id,
                        trailing = { RadioButton(selected = reviewerAssistantId == assistant.id, onClick = null) },
                        onClick = {
                            reviewerAssistantId = if (reviewerAssistantId == assistant.id) null else assistant.id
                            subAssistantIds = subAssistantIds - assistant.id
                        },
                    )
                }
            }

            item {
                val selectedName = (
                    subModelIds.mapNotNull { id -> settings.findModelById(id)?.displayName } +
                        subAssistantIds.mapNotNull { id -> assistants.firstOrNull { it.id == id }?.name }
                    ).joinToString("、").takeIf { it.isNotBlank() }
                GroupSectionHeader(
                    title = stringResource(R.string.group_chat_choose_subs),
                    selectedName = selectedName,
                    source = subSource,
                    onSourceChange = { subSource = it },
                )
            }
            if (subSource == GroupAgentSource.MODEL) {
                item(key = "sub-model") {
                    GroupModelPickerBox(
                        providers = chatProviders,
                        currentModel = null,
                        selectedIds = subModelIds,
                        multiSelect = true,
                        onSelect = { model ->
                            subModelIds = if (model.id in subModelIds) {
                                subModelIds - model.id
                            } else {
                                subModelIds + model.id
                            }
                        },
                    )
                }
            } else {
                val unavailable = buildSet {
                    if (mainSource == GroupAgentSource.ASSISTANT) mainAssistantId?.let(::add)
                    if (reviewerSource == GroupAgentSource.ASSISTANT) reviewerAssistantId?.let(::add)
                }
                items(assistants.filter { it.id !in unavailable }, key = { "sub-assistant-${it.id}" }) { assistant ->
                    GroupAssistantRow(
                        assistant = assistant,
                        selected = assistant.id in subAssistantIds,
                        trailing = { Checkbox(checked = assistant.id in subAssistantIds, onCheckedChange = null) },
                        onClick = {
                            subAssistantIds = if (assistant.id in subAssistantIds) {
                                subAssistantIds - assistant.id
                            } else {
                                subAssistantIds + assistant.id
                            }
                        },
                    )
                }
            }

            item {
                Button(
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            onConfirm(members)
                        }
                    },
                    enabled = members.any { it.role == GroupRole.MAIN },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                ) {
                    Text(stringResource(R.string.group_chat_create))
                }
            }
        }
    }
    if (showManageTemplates) {
        AlertDialog(
            onDismissRequest = { showManageTemplates = false },
            title = { Text(stringResource(R.string.group_chat_manage_templates)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    settings.groupTemplates.forEach { template ->
                        ListItem(
                            onClick = {
                                showManageTemplates = false
                                renamingTemplate = template.name
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            trailingContent = {
                                IconButton(onClick = { onDeleteTemplate(template.name) }) {
                                    Icon(
                                        HugeIcons.Delete01,
                                        contentDescription = stringResource(R.string.delete),
                                    )
                                }
                            },
                        ) {
                            Text(template.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageTemplates = false }) {
                    Text(stringResource(R.string.group_chat_cancel))
                }
            },
        )
    }

    renamingTemplate?.let { old ->
        var name by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renamingTemplate = null },
            title = { Text(stringResource(R.string.group_chat_rename_template)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.group_chat_template_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renamingTemplate = null
                        if (name.isNotBlank()) onRenameTemplate(old, name.trim())
                    },
                    enabled = name.isNotBlank(),
                ) {
                    Text(stringResource(R.string.group_chat_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTemplate = null }) {
                    Text(stringResource(R.string.group_chat_cancel))
                }
            },
        )
    }
}
/** 复用对话界面的模型选择，放在有高度上限的框内，点放大按钮弹出更大的选择面板 */
@Composable
internal fun GroupModelPickerBox(
    providers: List<ProviderSetting>,
    currentModel: Uuid?,
    selectedIds: Set<Uuid>?,
    multiSelect: Boolean,
    onSelect: (Model) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(GroupModelBoxHeight)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { expanded = true }) {
                Icon(HugeIcons.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.group_chat_expand_model_list))
            }
        }
        ModelList(
            currentModel = currentModel,
            providers = providers,
            modelType = ModelType.CHAT,
            onSelect = onSelect,
            onDismiss = {},
            selectedIds = selectedIds,
            showProviderChips = false,
        )
    }
    if (expanded) {
        ModalBottomSheet(onDismissRequest = { expanded = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
                    .padding(8.dp),
            ) {
                ModelList(
                    currentModel = currentModel,
                    providers = providers,
                    modelType = ModelType.CHAT,
                    onSelect = { model ->
                        onSelect(model)
                        if (!multiSelect) expanded = false
                    },
                    onDismiss = { expanded = false },
                    selectedIds = selectedIds,
                )
            }
        }
    }
}

@Composable
private fun GroupSectionHeader(
    title: String,
    selectedName: String?,
    source: GroupAgentSource,
    onSourceChange: (GroupAgentSource) -> Unit,
) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier.padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (!selectedName.isNullOrBlank()) {
                Text(
                    text = " · $selectedName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            GroupAgentSource.entries.forEachIndexed { index, item ->
                SegmentedButton(
                    selected = source == item,
                    onClick = { onSourceChange(item) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = GroupAgentSource.entries.size),
                ) {
                    Text(
                        stringResource(
                            when (item) {
                                GroupAgentSource.MODEL -> R.string.group_chat_source_model
                                GroupAgentSource.ASSISTANT -> R.string.group_chat_source_assistant
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupAssistantRow(
    assistant: Assistant,
    selected: Boolean,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val name = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
    ListItem(
        onClick = onClick,
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        selected = selected,
        leadingContent = {
            UIAvatar(
                name = name,
                value = assistant.avatar,
                onClick = onClick,
                modifier = Modifier.size(36.dp),
            )
        },
        trailingContent = trailing,
    ) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
