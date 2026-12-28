/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.components.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.rerere.ai.provider.ModelType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Pause
import me.rerere.hugeicons.stroke.Play
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.model.Avatar
import com.re.rikkahub.DCarter.data.model.Conversation
import com.re.rikkahub.DCarter.data.model.GroupChat
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupRole
import com.re.rikkahub.DCarter.data.model.resolveAssistant
import com.re.rikkahub.DCarter.ui.components.ui.UIAvatar
import kotlin.uuid.Uuid

private enum class AddAgentSource { MODEL, ASSISTANT }

/** 群聊 Agents 管理页：启用/停用、暂停/恢复子 Agent、移除成员、添加子 Agent、审查规划开关 */
@Composable
internal fun GroupAgentsPickerPage(
    conversation: Conversation,
    settings: Settings,
    onUpdateGroupChat: ((GroupChat) -> GroupChat) -> Unit,
    onSaveTemplate: (String) -> Unit,
    runningAgents: Set<Uuid> = emptySet(),
    onBack: () -> Unit,
) {
    val group = conversation.group ?: return
    var showAddSheet by remember { mutableStateOf(false) }
    var showAddReviewerSheet by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }
    val sections = listOf(
        GroupRole.MAIN to stringResource(R.string.group_chat_main_agent),
        GroupRole.REVIEWER to stringResource(R.string.group_chat_reviewer_agent),
        GroupRole.SUB to stringResource(R.string.group_chat_sub_agent),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.7f)
            .padding(horizontal = 16.dp),
    ) {
        SheetHeader(
            title = stringResource(R.string.group_chat_agents_title),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
                }
            },
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            sections.forEach { (role, roleLabel) ->
                val members = group.members.filter { it.role == role }
                if (members.isEmpty()) return@forEach
                item(key = "header-${role.name}") {
                    Text(
                        text = roleLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
                items(members, key = { "member-${role.name}-${it.assistantId ?: it.modelId}" }) { member ->
                    GroupMemberRow(
                        member = member,
                        roleLabel = roleLabel,
                        settings = settings,
                        running = member.id in runningAgents,
                        onToggleEnabled = { checked ->
                            onUpdateGroupChat { g ->
                                g.copy(members = g.members.map { if (it == member) it.copy(enabled = checked) else it })
                            }
                        },
                        onTogglePaused = {
                            onUpdateGroupChat { g ->
                                g.copy(members = g.members.map { if (it == member) it.copy(paused = !it.paused) else it })
                            }
                        },
                        onRemove = {
                            onUpdateGroupChat { g -> g.copy(members = g.members.filterNot { it == member }) }
                        },
                    )
                }
            }
            item(key = "reviewer-reviews-plan") {
                ListItem(
                    onClick = {
                        onUpdateGroupChat { g -> g.copy(reviewerReviewsPlan = !g.reviewerReviewsPlan) }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    supportingContent = { Text(stringResource(R.string.group_chat_review_plan_desc)) },
                    trailingContent = {
                        Switch(
                            checked = group.reviewerReviewsPlan,
                            onCheckedChange = { checked ->
                                onUpdateGroupChat { g -> g.copy(reviewerReviewsPlan = checked) }
                            },
                        )
                    },
                ) {
                    Text(stringResource(R.string.group_chat_review_plan))
                }
            }
            item(key = "add-sub-agent") {
                FilledTonalButton(
                    onClick = { showAddSheet = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(HugeIcons.Add01, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.group_chat_add_sub_agent))
                }
            }
            if (group.reviewer == null) {
                item(key = "add-reviewer-agent") {
                    FilledTonalButton(
                        onClick = { showAddReviewerSheet = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(HugeIcons.Add01, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.group_chat_add_reviewer_agent))
                    }
                }
            }
            item(key = "save-group-template") {
                FilledTonalButton(
                    onClick = { showSaveTemplateDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.group_chat_save_template))
                }
            }
            item(key = "group-usage") {
                GroupUsageSection(conversation = conversation, settings = settings)
            }
        }
    }

    if (showAddSheet) {
        AddSubAgentSheet(
            settings = settings,
            existing = group.members,
            role = GroupRole.SUB,
            onSelect = { member ->
                showAddSheet = false
                onUpdateGroupChat { g -> g.copy(members = g.members + member) }
            },
            onDismiss = { showAddSheet = false },
        )
    }

    if (showAddReviewerSheet) {
        AddSubAgentSheet(
            settings = settings,
            existing = group.members,
            role = GroupRole.REVIEWER,
            onSelect = { member ->
                showAddReviewerSheet = false
                onUpdateGroupChat { g -> g.copy(members = g.members + member) }
            },
            onDismiss = { showAddReviewerSheet = false },
        )
    }

    if (showSaveTemplateDialog) {
        var templateName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text(stringResource(R.string.group_chat_save_template)) },
            text = {
                OutlinedTextField(
                    value = templateName,
                    onValueChange = { templateName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.group_chat_template_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveTemplateDialog = false
                        onSaveTemplate(templateName)
                    },
                    enabled = templateName.isNotBlank(),
                ) {
                    Text(stringResource(R.string.group_chat_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) {
                    Text(stringResource(R.string.group_chat_cancel))
                }
            },
        )
    }
}

/** 当前会话里各成员的用量统计（按消息上的 usage 累计） */
@Composable
private fun GroupUsageSection(
    conversation: Conversation,
    settings: Settings,
) {
    val group = conversation.group ?: return
    val messages = conversation.currentMessages
    Column(
        modifier = Modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.group_chat_usage_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        group.members.forEach { member ->
            val name = member.resolveAssistant(settings)?.name?.takeIf { it.isNotBlank() }
                ?: member.assistantId?.toString()?.take(8)
                ?: "?"
            var prompt = 0
            var completion = 0
            messages.forEach { message ->
                if (message.agentId == member.id) {
                    message.usage?.let { usage ->
                        prompt += usage.promptTokens
                        completion += usage.completionTokens
                    }
                }
            }
            Text(
                text = "$name  ${stringResource(R.string.group_chat_usage_line, prompt, completion)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GroupMemberRow(
    member: GroupMember,
    roleLabel: String,
    settings: Settings,
    running: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePaused: () -> Unit,
    onRemove: () -> Unit,
) {
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val assistant = member.resolveAssistant(settings)
    val name = assistant?.name?.takeIf { it.isNotBlank() }
        ?: member.assistantId?.toString()?.take(8)
        ?: "?"
    val isMain = member.role == GroupRole.MAIN
    val disabledLabel = stringResource(R.string.group_chat_agent_disabled)
    val pausedLabel = stringResource(R.string.group_chat_paused)
    val statusText = buildList {
        add(roleLabel)
        if (!member.enabled) add(disabledLabel)
        if (member.paused) add(pausedLabel)
    }.joinToString(" · ")
    SegmentedListItem(
        onClick = {},
        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
        leadingContent = {
            UIAvatar(
                name = name,
                value = assistant?.avatar ?: Avatar.Dummy,
                modifier = Modifier.size(32.dp),
            )
        },
        supportingContent = {
            Text(
                text = statusText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (member.role == GroupRole.SUB) {
                    when {
                        member.paused -> IconButton(onClick = onTogglePaused) {
                            Icon(
                                imageVector = HugeIcons.Play,
                                contentDescription = stringResource(R.string.group_chat_resume),
                            )
                        }

                        running -> IconButton(onClick = onTogglePaused) {
                            Icon(
                                imageVector = HugeIcons.Pause,
                                contentDescription = stringResource(R.string.group_chat_pause),
                            )
                        }

                        else -> IconButton(onClick = {}, enabled = false) {
                            Icon(
                                imageVector = HugeIcons.Pause,
                                contentDescription = stringResource(R.string.group_chat_agent_not_running),
                            )
                        }
                    }
                }
                if (!isMain) {
                    IconButton(onClick = { showRemoveConfirm = true }) {
                        Icon(HugeIcons.Delete01, contentDescription = stringResource(R.string.delete))
                    }
                }
                Switch(
                    checked = member.enabled,
                    onCheckedChange = onToggleEnabled,
                    enabled = !isMain,
                )
            }
        },
    ) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text(stringResource(R.string.group_chat_remove_agent_title)) },
            text = { Text(stringResource(R.string.group_chat_remove_agent_message, name)) },
            confirmButton = {
                TextButton(onClick = {
                    showRemoveConfirm = false
                    onRemove()
                }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text(stringResource(R.string.group_chat_cancel))
                }
            },
        )
    }
}

@Composable
private fun AddSubAgentSheet(
    settings: Settings,
    existing: List<GroupMember>,
    role: GroupRole,
    onSelect: (GroupMember) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var source by remember { mutableStateOf(AddAgentSource.MODEL) }
    val chatProviders = remember(settings.providers) {
        settings.providers.filter { provider ->
            provider.enabled && provider.models.any { model -> model.type == ModelType.CHAT }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(
                    if (role == GroupRole.REVIEWER) R.string.group_chat_add_reviewer_agent else R.string.group_chat_add_sub_agent
                ),
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                AddAgentSource.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = source == item,
                        onClick = { source = item },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = AddAgentSource.entries.size),
                    ) {
                        Text(
                            stringResource(
                                when (item) {
                                    AddAgentSource.MODEL -> R.string.group_chat_source_model
                                    AddAgentSource.ASSISTANT -> R.string.group_chat_source_assistant
                                }
                            )
                        )
                    }
                }
            }
            if (source == AddAgentSource.MODEL) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(360.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    ModelList(
                        currentModel = null,
                        providers = chatProviders,
                        modelType = ModelType.CHAT,
                        onSelect = { model ->
                            if (existing.none { it.role == role && it.modelId == model.id }) {
                                onSelect(GroupMember(role = role, modelId = model.id))
                            }
                        },
                        onDismiss = {},
                        showProviderChips = false,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    items(settings.assistants, key = { "add-assistant-${it.id}" }) { assistant ->
                        val exists = existing.any { it.role == role && it.assistantId == assistant.id }
                        val name = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
                        ListItem(
                            onClick = {
                                if (!exists) {
                                    onSelect(GroupMember(role = role, assistantId = assistant.id))
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            leadingContent = {
                                UIAvatar(
                                    name = name,
                                    value = assistant.avatar,
                                    modifier = Modifier.size(36.dp),
                                )
                            },
                            supportingContent = if (exists) {
                                { Text(stringResource(R.string.group_chat_agent_added)) }
                            } else {
                                null
                            },
                        ) {
                            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
