/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.pages.chat

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.analytics.FirebaseAnalytics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.isEmptyInputMessage
import com.re.rikkahub.DCarter.AppScope
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.datastore.SettingsStore
import com.re.rikkahub.DCarter.data.files.ChatDraftStore
import com.re.rikkahub.DCarter.data.files.FilesManager
import com.re.rikkahub.DCarter.data.model.Assistant
import com.re.rikkahub.DCarter.data.model.Avatar
import com.re.rikkahub.DCarter.data.model.ChatDraft
import com.re.rikkahub.DCarter.data.model.Conversation
import com.re.rikkahub.DCarter.data.model.GroupChat
import com.re.rikkahub.DCarter.data.model.GroupCommand
import com.re.rikkahub.DCarter.data.model.GroupTemplate
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupRole
import com.re.rikkahub.DCarter.data.model.GroupTask
import com.re.rikkahub.DCarter.data.model.MessageNode
import com.re.rikkahub.DCarter.data.model.NodeFavoriteTarget
import com.re.rikkahub.DCarter.data.model.getAssistantOf
import com.re.rikkahub.DCarter.data.model.getChatModelOf
import com.re.rikkahub.DCarter.data.model.parseGroupCommand
import com.re.rikkahub.DCarter.data.model.resolveAssistant
import com.re.rikkahub.DCarter.data.repository.FavoriteRepository
import com.re.rikkahub.DCarter.service.BackgroundShellManager
import com.re.rikkahub.DCarter.service.BackgroundShellTask
import com.re.rikkahub.DCarter.service.ChatError
import com.re.rikkahub.DCarter.service.ChatService
import com.re.rikkahub.DCarter.service.SessionActivity
import com.re.rikkahub.DCarter.IM_MODE_PREFERENCE
import com.re.rikkahub.DCarter.ui.hooks.ChatInputState
import com.re.rikkahub.DCarter.ui.hooks.readBooleanPreference
import com.re.rikkahub.DCarter.ui.hooks.readStringPreference
import com.re.rikkahub.DCarter.ui.hooks.writeStringPreference
import com.re.rikkahub.DCarter.utils.UiState
import com.re.rikkahub.DCarter.utils.UpdateChecker
import com.re.rikkahub.DCarter.web.ApiException
import java.util.Locale
import kotlin.uuid.Uuid

private const val TAG = "ChatVM"
private const val DRAFT_SAVE_DEBOUNCE_MS = 300L

class ChatVM(
    id: String,
    // 会话还不存在时用这个助手新建，为空则用当前助手
    private val assistantId: String?,
    private val context: Application,
    private val settingsStore: SettingsStore,
    private val chatService: ChatService,
    val updateChecker: UpdateChecker,
    private val analytics: FirebaseAnalytics,
    private val filesManager: FilesManager,
    private val favoriteRepository: FavoriteRepository,
    private val backgroundShellManager: BackgroundShellManager,
    private val draftStore: ChatDraftStore,
    private val appScope: AppScope,
) : ViewModel() {
    private val _conversationId: Uuid = Uuid.parse(id)
    val conversation: StateFlow<Conversation> = chatService.getConversationFlow(_conversationId)
    var chatListInitialized by mutableStateOf(false) // 聊天列表是否已经滚动到底部

    // 聊天输入状态 - 保存在 ViewModel 中避免 TransactionTooLargeException
    val inputState = ChatInputState()

    // 草稿恢复完成前不保存，否则空输入框会覆盖掉磁盘上的草稿；值为是否恢复出了草稿
    private val draftRestored = CompletableDeferred<Boolean>()
    private var savedDraft = ChatDraft()
    private var incomingContentHandled = false

    val voiceSession = VoiceSessionController(viewModelScope, context::getString) {
        chatService.enqueueVoiceMessage(_conversationId, it)
    }

    // 异步任务 (从ChatService获取，响应式)
    val conversationJob: StateFlow<Job?> =
        chatService
            .getGenerationJobStateFlow(_conversationId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val sessionActivity: StateFlow<SessionActivity?> =
        chatService
            .getActivityFlow(_conversationId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val processingStatus: StateFlow<String?> =
        chatService
            .getProcessingStatusFlow(_conversationId)

    val conversationJobs = chatService
        .getConversationJobs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    @OptIn(FlowPreview::class)
    private fun launchDraftSync() = viewModelScope.launch {
        chatService.initializeConversation(_conversationId, assistantId?.let { Uuid.parse(it) })
        draftRestored.complete(restoreDraft())
        launch {
            chatService.conversationDeletedFlow.collect { id ->
                if (id != _conversationId) return@collect
                // 草稿文件和附件已经随会话删掉了，这里只清内存
                savedDraft = ChatDraft()
                inputState.clearInput()
            }
        }
        snapshotFlow { inputState.toDraft() }
            .debounce(DRAFT_SAVE_DEBOUNCE_MS)
            .collect { saveDraft(it) }
    }

    init {
        // 添加对话引用
        chatService.addConversationReference(_conversationId)

        // 初始化对话，之后恢复并持续保存输入草稿
        launchDraftSync()

        // 记住对话ID, 方便下次启动恢复
        context.writeStringPreference("lastConversationId", _conversationId.toString())
    }

    override fun onCleared() {
        voiceSession.stop()
        flushDraft()
        super.onCleared()
        // 移除对话引用
        chatService.removeConversationReference(_conversationId)
    }

    /** 返回是否恢复出了草稿 */
    private suspend fun restoreDraft(): Boolean {
        val draft = draftStore.load(_conversationId) ?: return false
        if (!inputState.isEmpty() || inputState.isEditing()) return false
        val editingId = draft.editingMessageId
        // 被编辑的消息不在了或者内容已经变了（比如在网页端改过），按原内容合并会覆盖掉新内容
        val editingStale = editingId != null && conversation.value.getMessageNodeByMessageId(editingId)
            ?.messages?.firstOrNull { it.id == editingId }?.parts != draft.editingParts
        inputState.restoreDraft(if (editingStale) draft.withoutEditing() else draft)
        savedDraft = draft
        return true
    }

    /**
     * 分享/快捷方式带进来的文字和文件。每个 VM 只处理一次，避免旋转屏幕时重复填入；
     * 已经恢复出草稿时以草稿为准：进程被杀后重建页面，路由参数还在，但用户在草稿里可能已经改过了。
     */
    fun applyIncomingContent(files: List<Uri>, text: String?) {
        if (incomingContentHandled) return
        incomingContentHandled = true
        if (files.isEmpty() && text.isNullOrEmpty()) return
        viewModelScope.launch {
            if (draftRestored.await()) return@launch
            if (files.isNotEmpty()) {
                inputState.messageContent = withContext(Dispatchers.IO) { createIncomingParts(files) }
            }
            if (!text.isNullOrEmpty()) inputState.setMessageText(text)
        }
    }

    private fun createIncomingParts(files: List<Uri>): List<UIMessagePart> {
        val localFiles = filesManager.createChatFilesByContents(files)
        val contentTypes = files.mapNotNull { file -> filesManager.getFileMimeType(file) }
        return buildList {
            localFiles.forEachIndexed { index, file ->
                val type = contentTypes.getOrNull(index)
                when {
                    type?.startsWith("image/") == true -> add(UIMessagePart.Image(url = file.toString()))
                    type?.startsWith("video/") == true -> add(UIMessagePart.Video(url = file.toString()))
                    type?.startsWith("audio/") == true -> add(UIMessagePart.Audio(url = file.toString()))
                }
            }
        }
    }

    private suspend fun saveDraft(draft: ChatDraft) {
        if (draft == savedDraft) return
        draftStore.save(_conversationId, draft)
        savedDraft = draft
    }

    // viewModelScope 已经取消，防抖中还没写盘的改动放到 appScope 里写
    private fun flushDraft() {
        if (!draftRestored.isCompleted) return
        val draft = inputState.toDraft()
        // 没落库的新会话只有“启动时打开上次的会话”才回得去；IM 模式启动进首页，列表里也没有它
        val reachable = chatService.isConversationPersisted(_conversationId) ||
            (
                !context.readBooleanPreference(IM_MODE_PREFERENCE, false) &&
                    !context.readBooleanPreference("create_new_conversation_on_start", true) &&
                    context.readStringPreference("lastConversationId") == _conversationId.toString()
                )
        appScope.launch {
            if (reachable) {
                saveDraft(draft)
            } else {
                // 没落库的新会话离开后就找不回来了，草稿和它的附件一起清掉
                draftStore.discard(_conversationId, draft)
            }
        }
    }

    // 用户设置
    val settings: StateFlow<Settings> =
        settingsStore.settingsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings.dummy())

    // 流式输出时会话每个 chunk 都在变，助手和模型只取决于下面这几个字段
    private val configuredConversation = conversation.distinctUntilChanged { old, new ->
        old.assistantId == new.assistantId && old.config == new.config &&
            old.modeInjectionIds == new.modeInjectionIds && old.lorebookIds == new.lorebookIds
    }

    // 会话视角下的助手：会话开始后，模型、思考级别、搜索等以会话上固定的配置为准
    val assistant: StateFlow<Assistant> = combine(settings, configuredConversation) { settings, conversation ->
        settings.getAssistantOf(conversation)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, settings.value.getAssistantOf(conversation.value))

    // 当前模型
    val currentChatModel: StateFlow<Model?> = combine(settings, configuredConversation) { settings, conversation ->
        settings.getChatModelOf(conversation)
    }.stateIn(viewModelScope, SharingStarted.Lazily, settings.value.getChatModelOf(conversation.value))

    // 错误状态
    val errors: StateFlow<List<ChatError>> = chatService.errors

    fun dismissError(id: Uuid) = chatService.dismissError(id)

    fun clearAllErrors() = chatService.clearAllErrors()

    val messageQueue = chatService.getInboxFlow(_conversationId)

    fun removeQueuedMessage(id: Uuid) = chatService.removeInboxItem(_conversationId, id)

    fun beginEditQueuedMessage(id: Uuid) = chatService.beginEditQueuedMessage(_conversationId, id)

    fun finishEditQueuedMessage(id: Uuid, parts: List<UIMessagePart>?) =
        chatService.finishEditQueuedMessage(_conversationId, id, parts)

    fun resumeMessageQueue() = chatService.resumeInbox(_conversationId)

    // 这个会话启动的后台命令，按启动时间排序
    val backgroundTasks: StateFlow<List<BackgroundShellTask>> = backgroundShellManager.tasks
        .map { tasks -> tasks.values.filter { it.conversationId == _conversationId }.sortedBy { it.startedAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun stopBackgroundTask(id: String) = backgroundShellManager.stop(id)

    // 生成完成
    val generationDoneFlow: SharedFlow<Uuid> = chatService.generationDoneFlow

    // MCP管理器
    val mcpManager = chatService.mcpManager

    // 更新设置
    fun updateSettings(fn: (Settings) -> Settings): Job {
        return viewModelScope.launch {
            var oldSettings: Settings? = null
            var newSettings: Settings? = null
            settingsStore.update { old ->
                fn(old).also { new ->
                    oldSettings = old
                    newSettings = new
                }
            }
            // 检查用户头像是否有变化，如果有则删除旧头像
            checkUserAvatarDelete(oldSettings ?: return@launch, newSettings ?: return@launch)
        }
    }

    // 检查用户头像删除
    private fun checkUserAvatarDelete(oldSettings: Settings, newSettings: Settings) {
        val oldAvatar = oldSettings.displaySetting.userAvatar
        val newAvatar = newSettings.displaySetting.userAvatar

        if (oldAvatar is Avatar.Image && oldAvatar != newAvatar) {
            filesManager.deleteChatFiles(listOf(oldAvatar.url.toUri()))
        }
    }

    // 聊天页对助手的修改：新会话直接改助手，会话开始后只改当前会话
    fun updateAssistant(assistant: Assistant) {
        viewModelScope.launch {
            chatService.updateChatAssistant(_conversationId) { assistant }
        }
    }

    // 新会话开始前归入抽屉里选中的文件夹
    suspend fun updateDraftFolder(folderId: Uuid?) {
        chatService.updateDraftConversationFolder(_conversationId, folderId)
    }

    // 设置聊天模型
    fun setChatModel(model: Model) {
        viewModelScope.launch {
            chatService.updateChatAssistant(_conversationId) { it.copy(chatModelId = model.id) }
        }
    }

    // 切换搜索方式
    fun updateSearch(enableWebSearch: Boolean, builtInSearch: Boolean) {
        viewModelScope.launch {
            chatService.updateChatSearch(_conversationId, enableWebSearch, builtInSearch)
        }
    }

    // Update checker
    val updateState = updateChecker.visibleUpdateState(settingsStore.settingsFlow)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            UiState.Loading,
        )

    /**
     * 处理消息发送
     *
     * @param content 消息内容
     * @param answer 是否触发消息生成，如果为false，则仅添加消息到消息列表中
     */
    fun handleMessageSend(content: List<UIMessagePart>,answer: Boolean = true) {
        if (content.isEmptyInputMessage()) return
        if (answer && handleGroupCommand(content)) return
        analytics.logEvent("ai_send_message", null)

        chatService.sendMessage(_conversationId, content, answer)
    }

    // 群聊里的 / 命令，处理了就不当消息发送
    private fun handleGroupCommand(content: List<UIMessagePart>): Boolean {
        val group = conversation.value.group ?: return false
        val text = content.filterIsInstance<UIMessagePart.Text>().joinToString(" ") { it.text }
        val command = parseGroupCommand(text) ?: return false
        when (command) {
            GroupCommand.Stop -> viewModelScope.launch { chatService.stopGeneration(_conversationId) }
            GroupCommand.Plan -> chatService.replanGroup(_conversationId)
            GroupCommand.Clear -> viewModelScope.launch { chatService.clearGroupPlan(_conversationId) }
            GroupCommand.Retry -> chatService.retryFailedSubAgents(_conversationId)
            GroupCommand.Tasks -> _showGroupTasks.value = true
            is GroupCommand.Pause -> {
                val member = findMemberByName(group, command.name)
                if (member != null) {
                    viewModelScope.launch { chatService.pauseSubAgent(_conversationId, member.id) }
                } else {
                    chatService.addError(IllegalStateException("找不到成员：${command.name}"), _conversationId)
                }
            }
            is GroupCommand.Resume -> {
                val member = findMemberByName(group, command.name)
                if (member != null) {
                    updateGroupChat { g ->
                        g.copy(members = g.members.map { if (it.id == member.id) it.copy(paused = false) else it })
                    }
                } else {
                    chatService.addError(IllegalStateException("找不到成员：${command.name}"), _conversationId)
                }
            }
        }
        return true
    }

    private fun findMemberByName(group: GroupChat, name: String): GroupMember? {
        val settings = settings.value
        return group.members.firstOrNull { member ->
            member.resolveAssistant(settings)?.name?.trim()?.equals(name.trim(), ignoreCase = true) == true
        }
    }

    private val _showGroupTasks = MutableStateFlow(false)
    val showGroupTasks: StateFlow<Boolean> = _showGroupTasks.asStateFlow()

    fun dismissGroupTasks() {
        _showGroupTasks.value = false
    }

    // 按模型加任务：已有同模型的子 Agent 就复用它，没有就自动加一个子 Agent
    fun addGroupTask(modelId: Uuid, task: String) {
        if (task.isBlank()) return
        val settings = settings.value
        viewModelScope.launch {
            chatService.updateGroupChat(_conversationId) { g ->
                val existing = g.subs.firstOrNull { member ->
                    if (member.isModelBased) {
                        member.modelId == modelId
                    } else {
                        member.resolveAssistant(settings)?.chatModelId == modelId
                    }
                }
                val member = existing ?: GroupMember(role = GroupRole.SUB, modelId = modelId)
                g.copy(
                    members = if (existing == null) g.members + member else g.members,
                    tasks = g.tasks + GroupTask(agentId = member.id, task = task.trim()),
                )
            }
        }
    }

    val runningGroupAgents: StateFlow<Set<Uuid>> =
        chatService.getRunningGroupAgentsFlow(_conversationId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun removeGroupTask(index: Int) {
        viewModelScope.launch {
            chatService.updateGroupChat(_conversationId) { g ->
                g.copy(tasks = g.tasks.filterIndexed { i, _ -> i != index })
            }
        }
    }

    fun runGroupTasks() {
        chatService.runGroupTasksNow(_conversationId)
    }

    fun duplicateGroupConversation(onCreated: (Conversation) -> Unit) {
        viewModelScope.launch {
            val created = chatService.duplicateGroupConversation(_conversationId)
            if (created != null) onCreated(created)
        }
    }

    fun saveGroupTemplate(name: String) {
        val group = conversation.value.group ?: return
        if (name.isBlank()) return
        // 模板只记成员和角色，不带启用/暂停状态
        val members = group.members.map { it.copy(enabled = true, paused = false) }
        viewModelScope.launch {
            settingsStore.update { settings ->
                val templates = settings.groupTemplates.filterNot { it.name == name.trim() } +
                    GroupTemplate(name = name.trim(), members = members)
                settings.copy(groupTemplates = templates)
            }
        }
    }

    fun deleteGroupTemplate(name: String) {
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(groupTemplates = settings.groupTemplates.filterNot { it.name == name })
            }
        }
    }

    fun renameGroupTemplate(oldName: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(groupTemplates = settings.groupTemplates.map { template ->
                    if (template.name == oldName) template.copy(name = newName.trim()) else template
                })
            }
        }
    }

    fun updateGroupTask(index: Int, task: GroupTask) {
        viewModelScope.launch {
            chatService.updateGroupChat(_conversationId) { g ->
                if (index !in g.tasks.indices) return@updateGroupChat g
                g.copy(tasks = g.tasks.toMutableList().also { it[index] = task })
            }
        }
    }

    fun moveGroupTask(from: Int, to: Int) {
        viewModelScope.launch {
            chatService.updateGroupChat(_conversationId) { g ->
                if (from !in g.tasks.indices || to !in g.tasks.indices || from == to) return@updateGroupChat g
                val tasks = g.tasks.toMutableList()
                tasks.add(to, tasks.removeAt(from))
                g.copy(tasks = tasks)
            }
        }
    }

    fun handleMessageEdit(parts: List<UIMessagePart>, messageId: Uuid) {
        if (parts.isEmptyInputMessage()) return
        analytics.logEvent("ai_edit_message", null)

        viewModelScope.launch {
            chatService.editMessage(_conversationId, messageId, parts)
        }
    }

    fun handleCompressContext(additionalPrompt: String, keepRecentMessages: Int) {
        viewModelScope.launch {
            chatService.compressConversation(_conversationId, additionalPrompt, keepRecentMessages).onFailure {
                chatService.addError(
                    it,
                    _conversationId,
                    title = context.getString(R.string.error_title_compress_conversation)
                )
            }
        }
    }

    suspend fun forkMessage(message: UIMessage): Conversation {
        return chatService.forkConversationAtMessage(_conversationId, message.id)
    }

    fun deleteMessage(message: UIMessage) {
        viewModelScope.launch {
            chatService.deleteMessage(_conversationId, message)
        }
    }

    fun showDeleteBlockedWhileGeneratingError() {
        chatService.addError(
            error = IllegalStateException("请先停止生成再删除消息"),
            conversationId = _conversationId,
            title = context.getString(R.string.error_title_operation)
        )
    }

    fun regenerateAtMessage(message: UIMessage) {
        analytics.logEvent("ai_regenerate_at_message", null)
        chatService.regenerateAtMessage(_conversationId, message.id)
    }

    fun createGroupConversation(members: List<GroupMember>, onCreated: (Conversation) -> Unit) {
        viewModelScope.launch {
            val conversation = chatService.createGroupConversation(members)
            onCreated(conversation)
        }
    }

    // 群聊：更新群聊配置（成员启用/暂停/增删、审查规划开关等）
    fun updateGroupChat(transform: (GroupChat) -> GroupChat) {
        viewModelScope.launch {
            chatService.updateGroupChat(_conversationId, transform)
        }
    }

    // 群聊：暂停正在跑的子 Agent，本轮回到空闲
    fun pauseSubAgent(agentId: Uuid) {
        viewModelScope.launch {
            chatService.pauseSubAgent(_conversationId, agentId)
        }
    }

    // 群聊：用户确认（或修改后确认）工作规划与任务分配，开始执行
    fun confirmGroupPlan(editedPlan: String? = null, tasks: List<GroupTask>? = null) {
        chatService.confirmGroupPlan(_conversationId, editedPlan, tasks)
    }

    fun handleToolApproval(
        toolCallId: String,
        approved: Boolean,
        reason: String = ""
    ) {
        analytics.logEvent("ai_tool_approval", null)
        chatService.handleToolApproval(_conversationId, toolCallId, approved, reason)
    }

    fun handleToolAnswer(
        toolCallId: String,
        answer: String,
    ) {
        analytics.logEvent("ai_tool_answer", null)
        chatService.handleToolApproval(_conversationId, toolCallId, approved = true, answer = answer)
    }

    fun stopGeneration() {
        viewModelScope.launch {
            chatService.stopGeneration(_conversationId)
        }
    }

    fun updateTitle(title: String) {
        viewModelScope.launch {
            chatService.updateTitle(_conversationId, title)
        }
    }

    fun deleteConversation(conversation: Conversation): Job =
        viewModelScope.launch {
            chatService.deleteConversation(conversation.id)
        }

    fun updatePinnedStatus(conversation: Conversation) {
        viewModelScope.launch {
            chatService.toggleConversationPinned(conversation.id)
        }
    }

    fun moveConversationToAssistant(conversation: Conversation, targetAssistantId: Uuid) {
        viewModelScope.launch {
            chatService.moveConversationToAssistant(conversation.id, targetAssistantId)
            if (conversation.id == _conversationId) {
                settingsStore.selectAssistant(targetAssistantId)
            }
        }
    }

    fun translateMessage(message: UIMessage, targetLanguage: Locale) {
        chatService.translateMessage(_conversationId, message, targetLanguage)
    }

    fun generateTitle(conversation: Conversation, force: Boolean = false) {
        viewModelScope.launch {
            chatService.generateTitle(conversation.id, force)
        }
    }

    fun clearTranslationField(messageId: Uuid) {
        viewModelScope.launch {
            chatService.clearTranslationField(_conversationId, messageId)
        }
    }

    fun selectMessageNode(nodeId: Uuid, selectIndex: Int) {
        viewModelScope.launch {
            try {
                chatService.selectMessageNode(_conversationId, nodeId, selectIndex)
            } catch (e: ApiException) {
                // 界面上的分支已经过时（比如刚被清理掉），切换不了就算了
                Log.w(TAG, "selectMessageNode: ${e.message}")
            }
        }
    }

    fun updateConversationSystemPrompt(systemPrompt: String?) {
        viewModelScope.launch {
            chatService.updateConversationSystemPrompt(_conversationId, systemPrompt)
        }
    }

    fun updateWorkspaceCwd(workspaceCwd: String?) {
        viewModelScope.launch {
            chatService.updateWorkspaceCwd(_conversationId, workspaceCwd)
        }
    }

    fun toggleMessageFavorite(node: MessageNode) {
        viewModelScope.launch {
            val currentlyFavorited = favoriteRepository.isNodeFavorited(_conversationId, node.id)
            if (currentlyFavorited) {
                favoriteRepository.removeNodeFavorite(_conversationId, node.id)
            } else {
                favoriteRepository.addNodeFavorite(
                    NodeFavoriteTarget(
                        conversationId = _conversationId,
                        conversationTitle = conversation.value.title,
                        nodeId = node.id,
                        node = node
                    )
                )
            }

            chatService.setNodeFavorite(_conversationId, node.id, favorite = !currentlyFavorited)
        }
    }

}
