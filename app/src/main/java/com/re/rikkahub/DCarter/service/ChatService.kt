/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.service

import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.agent.AgentEvent
import me.rerere.ai.agent.AgentFinishReason
import me.rerere.ai.agent.RetryAttempt
import me.rerere.ai.agent.isAdmissionTimeout
import me.rerere.ai.agent.runAgent
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.isEmptyInputMessage
import me.rerere.common.android.Logging
import com.re.rikkahub.DCarter.AppScope
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.ai.ChatRequestFactory
import com.re.rikkahub.DCarter.data.ai.ChatTurnContext
import com.re.rikkahub.DCarter.data.ai.GroupTurnInfo
import com.re.rikkahub.DCarter.data.ai.isReviewPass
import com.re.rikkahub.DCarter.data.ai.parseAssignedTasks
import com.re.rikkahub.DCarter.data.ai.parsePausedAgents
import com.re.rikkahub.DCarter.data.ai.ConversationMetaGenerator
import com.re.rikkahub.DCarter.data.ai.MemoryConsolidationScheduler
import com.re.rikkahub.DCarter.data.ai.TranslationHandler
import com.re.rikkahub.DCarter.data.ai.mcp.McpManager
import com.re.rikkahub.DCarter.data.ai.prompts.buildCompressPrompt
import com.re.rikkahub.DCarter.data.ai.tools.InvalidMcpServerNamesException
import com.re.rikkahub.DCarter.data.ai.tools.buildAssignTaskTool
import com.re.rikkahub.DCarter.data.ai.tools.buildPauseAgentTool
import com.re.rikkahub.DCarter.data.ai.tools.shouldUseExternalWebSearch
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.datastore.SettingsStore
import com.re.rikkahub.DCarter.data.datastore.findModelById
import com.re.rikkahub.DCarter.data.datastore.getAssistantById
import com.re.rikkahub.DCarter.data.datastore.getCurrentAssistant
import com.re.rikkahub.DCarter.data.event.AppEvent
import com.re.rikkahub.DCarter.data.event.AppEventBus
import com.re.rikkahub.DCarter.data.files.ChatDraftStore
import com.re.rikkahub.DCarter.data.files.FilesManager
import com.re.rikkahub.DCarter.data.model.Assistant
import com.re.rikkahub.DCarter.data.model.Conversation
import com.re.rikkahub.DCarter.data.model.ConversationConfig
import com.re.rikkahub.DCarter.data.model.GroupChat
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupPhase
import com.re.rikkahub.DCarter.data.model.renderGroupPrompt
import com.re.rikkahub.DCarter.data.model.GroupRole
import com.re.rikkahub.DCarter.data.model.GroupTask
import com.re.rikkahub.DCarter.data.model.bindConfig
import com.re.rikkahub.DCarter.data.model.cancelInterruptedTools
import com.re.rikkahub.DCarter.data.model.deleteMessage
import com.re.rikkahub.DCarter.data.model.editMessage
import com.re.rikkahub.DCarter.data.model.fillModelSnapshots
import com.re.rikkahub.DCarter.data.model.fork
import com.re.rikkahub.DCarter.data.model.getAssistantOf
import com.re.rikkahub.DCarter.data.model.getChatModelOf
import com.re.rikkahub.DCarter.data.model.getStoredAssistantOf
import com.re.rikkahub.DCarter.data.model.insertContextCheckpoint
import com.re.rikkahub.DCarter.data.model.isAwaitingToolApproval
import com.re.rikkahub.DCarter.data.model.lastContextTokens
import com.re.rikkahub.DCarter.data.model.localFileUrls
import com.re.rikkahub.DCarter.data.model.pendingToolCalls
import com.re.rikkahub.DCarter.data.model.replaceUserRegexes
import com.re.rikkahub.DCarter.data.model.resolveAssistant
import com.re.rikkahub.DCarter.data.model.selectBranch
import com.re.rikkahub.DCarter.data.model.toMessageNode
import com.re.rikkahub.DCarter.data.model.updateMessageParts
import com.re.rikkahub.DCarter.data.model.withAssistantUpdate
import com.re.rikkahub.DCarter.data.model.withNodeFavorite
import com.re.rikkahub.DCarter.data.model.withGroupChat
import com.re.rikkahub.DCarter.data.model.withToolApproval
import com.re.rikkahub.DCarter.data.model.withTranslation
import com.re.rikkahub.DCarter.data.model.withoutConversationFields
import com.re.rikkahub.DCarter.data.model.withoutUnresumableToolCalls
import com.re.rikkahub.DCarter.data.repository.ConversationRepository
import com.re.rikkahub.DCarter.data.repository.FolderRepository
import com.re.rikkahub.DCarter.web.BadRequestException
import com.re.rikkahub.DCarter.web.NotFoundException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

private const val TAG = "ChatService"

// 群聊：审查 Agent 最多审查/修改几轮、主 Agent 最多要求返工几轮
private const val MAX_REVIEW_ROUNDS = 2
private const val MAX_REWORK_ROUNDS = 2

// 一轮回复里连续调用工具可以跑很久，每隔这么久把已经执行完的步骤落一次库
private val TurnCheckpointInterval = 30.seconds

data class ChatError(
    val id: Uuid = Uuid.random(),
    val title: String? = null,
    val error: Throwable,
    val conversationId: Uuid? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val solution: ChatErrorSolution? = null,
)

enum class ChatErrorSolution {
    CheckFastModelSettings,
}

class ChatService(
    private val context: Application,
    private val appScope: AppScope,
    private val appEventBus: AppEventBus,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val requestFactory: ChatRequestFactory,
    private val memoryConsolidationScheduler: MemoryConsolidationScheduler,
    private val translationHandler: TranslationHandler,
    private val metaGenerator: ConversationMetaGenerator,
    val mcpManager: McpManager,
    private val filesManager: FilesManager,
    private val folderRepository: FolderRepository,
    private val backgroundShellManager: BackgroundShellManager,
    private val draftStore: ChatDraftStore,
) {
    /** 一次 agent 运行发给模型的消息，和回复要写进的节点 */
    private class ReplyTarget(val history: List<UIMessage>, val nodeId: Uuid) {
        /** 接着已有的助手消息写时是它的 id，新开回复时为空 */
        val continuedMessageId: Uuid? get() = history.lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT }?.id
    }

    private fun replyTargetOf(conversation: Conversation, regenerateNodeId: Uuid?): ReplyTarget {
        val nodes = conversation.messageNodes
        val history = if (regenerateNodeId != null) {
            val index = nodes.indexOfFirst { it.id == regenerateNodeId }
            check(index != -1) { "Message node $regenerateNodeId not found" }
            conversation.currentMessages.take(index)
        } else {
            conversation.currentMessages
        }
        val nodeId = when {
            history.lastOrNull()?.role == MessageRole.ASSISTANT -> nodes[history.lastIndex].id
            regenerateNodeId != null -> regenerateNodeId
            else -> Uuid.random()
        }
        return ReplyTarget(history, nodeId)
    }

    /** 一轮生成的结果 */
    private sealed interface TurnResult {
        data class Finished(val reason: AgentFinishReason) : TurnResult

        /** 没能完成：错误已经报告给用户，消息队列也已暂停 */
        data object Failed : TurnResult
    }

    private val conversationStore = object : ConversationStore {
        override suspend fun prepareWrite(): (Conversation) -> Conversation {
            // 会话落库即视为开始，此时把助手的配置固定到会话上
            val settings = settingsStore.awaitLoaded()
            return { it.bindConfig(settings).fillModelSnapshots(settings) }
        }

        override suspend fun write(previous: Conversation?, current: Conversation) {
            if (previous == null && !conversationRepo.existsConversationById(current.id)) {
                conversationRepo.insertConversation(current)
            } else {
                conversationRepo.updateConversation(current)
            }
            if (previous != null && previous.messageNodes !== current.messageNodes) {
                withContext(Dispatchers.IO) { deleteUnreferencedFiles(previous, current) }
                val currentNodeIds = current.messageNodes.mapTo(HashSet()) { it.id }
                val removedNodeIds = previous.messageNodes.map { it.id }.filterNot { it in currentNodeIds }
                if (removedNodeIds.isNotEmpty()) conversationRepo.deleteNodeFavorites(current.id, removedNodeIds)
            }
        }
    }

    private val sessionManager = ConversationSessionManager(
        scope = appScope,
        store = conversationStore,
        createInitialConversation = { id ->
            Conversation.ofId(id, assistantId = settingsStore.settingsFlow.value.getCurrentAssistant().id)
        },
        onGenerationFinished = ::onSessionGenerationFinished,
        onSessionRemoved = memoryConsolidationScheduler::onConversationLeft,
    )

    private val _errors = MutableStateFlow<List<ChatError>>(emptyList())
    val errors: StateFlow<List<ChatError>> = _errors.asStateFlow()

    fun addError(
        error: Throwable,
        conversationId: Uuid? = null,
        title: String? = null,
        solution: ChatErrorSolution? = null,
    ) {
        if (error is CancellationException) return
        _errors.update {
            it + ChatError(title = title, error = error, conversationId = conversationId, solution = solution)
        }
    }

    fun dismissError(id: Uuid) {
        _errors.update { list -> list.filter { it.id != id } }
    }

    fun clearAllErrors() {
        _errors.value = emptyList()
    }

    private val _generationDoneFlow = MutableSharedFlow<Uuid>()
    val generationDoneFlow: SharedFlow<Uuid> = _generationDoneFlow.asSharedFlow()

    // 会话被删除后发出，还开着这个会话的页面据此清空输入框（草稿和附件已经删掉了）
    private val _conversationDeletedFlow = MutableSharedFlow<Uuid>(extraBufferCapacity = 16)
    val conversationDeletedFlow: SharedFlow<Uuid> = _conversationDeletedFlow.asSharedFlow()

    fun cleanup() = runCatching { sessionManager.cleanup() }

    init {
        appScope.launch {
            backgroundShellManager.noticeEvents.collect { event ->
                when (event) {
                    is BackgroundShellNoticeEvent.Posted -> postNotice(event.conversationId, event.key, event.notice)
                    is BackgroundShellNoticeEvent.Withdrawn ->
                        sessionManager.get(event.conversationId)?.inbox?.withdraw(event.key)
                }
            }
        }
    }

    private fun onSessionGenerationFinished(session: ConversationSession, cause: Throwable?) {
        // 取消只来自停止（已自行暂停）或删除，这里再暂停会盖掉停止后用户发送时恢复的队列
        if (cause != null && cause !is CancellationException) session.inbox.pause()
        if (session.state.value.isAwaitingToolApproval) {
            session.inbox.failReplyWaiters(context.getString(R.string.chat_page_voice_tool_approval))
        }
        appScope.launch {
            // 先压缩再处理收件箱：压缩任务结束时会再回到这里
            if (cause == null && launchAutoCompressIfNeeded(session) != null) return@launch
            dispatchInbox(session.id)
        }
    }

    // 保留 UI/Web 的入口，生命周期和状态查询统一交给 SessionManager。
    fun addConversationReference(conversationId: Uuid) {
        sessionManager.acquire(conversationId)
    }

    fun removeConversationReference(conversationId: Uuid) {
        sessionManager.release(conversationId)
    }

    fun getConversationFlow(conversationId: Uuid): StateFlow<Conversation> =
        sessionManager.getConversationFlow(conversationId)

    /** 会话的最新内容：已加载的以内存为准，否则读数据库 */
    suspend fun getConversation(conversationId: Uuid): Conversation? =
        sessionManager.get(conversationId)?.takeIf { it.isInitialized }?.state?.value
            ?: conversationRepo.getConversationById(conversationId)

    fun getGenerationJobStateFlow(conversationId: Uuid): Flow<Job?> =
        sessionManager.getGenerationJobStateFlow(conversationId)

    fun getProcessingStatusFlow(conversationId: Uuid): StateFlow<String?> =
        sessionManager.getProcessingStatusFlow(conversationId)

    fun getReplyMessageIdFlow(conversationId: Uuid): StateFlow<Uuid?> =
        sessionManager.getReplyMessageIdFlow(conversationId)

    fun getGenerationStartedAtFlow(conversationId: Uuid): StateFlow<Long?> =
        sessionManager.getGenerationStartedAtFlow(conversationId)

    fun getConversationJobs(): Flow<Map<Uuid, Job?>> = sessionManager.getConversationJobs()

    /** 任务槽里的任务在做什么，槽空着时是 null */
    fun getActivityFlow(conversationId: Uuid): Flow<SessionActivity?> =
        sessionManager.getActivityFlow(conversationId)

    private fun launchGenerationJob(
        conversationId: Uuid,
        keepAliveInBackground: Boolean = true,
        activity: SessionActivity = SessionActivity.Generating,
        block: suspend () -> Unit,
    ): Job {
        if (!keepAliveInBackground) return appScope.launch(start = CoroutineStart.LAZY) { block() }

        return appScope.launch(start = CoroutineStart.LAZY) {
            val generationId = Uuid.random()
            val foregroundStarted = ChatGenerationForegroundService.acquire(
                context = context,
                generationId = generationId,
                conversationId = conversationId,
                activity = activity,
            )
            try {
                block()
            } finally {
                if (foregroundStarted) {
                    ChatGenerationForegroundService.release(context, generationId)
                }
            }
        }
    }

    // ---- 初始化对话 ----

    /** 会话是否已经落库；内存里没有这个会话时按已落库处理 */
    fun isConversationPersisted(conversationId: Uuid): Boolean =
        sessionManager.snapshot().firstOrNull { it.id == conversationId }?.existsInDatabase ?: true

    /**
     * 加载会话并把当前助手切成会话所属的助手。
     * 会话还不存在时用 [assistantId] 新建（为空则用当前助手）：显式传入，避免其他会话初始化时并发改了当前助手。
     */
    suspend fun initializeConversation(conversationId: Uuid, assistantId: Uuid? = null) {
        withLoadedSession(conversationId, newConversationAssistantId = assistantId) { session ->
            settingsStore.selectAssistant(session.state.value.assistantId)
        }
    }

    private suspend fun ensureInitialized(session: ConversationSession) {
        session.initialize(
            load = { loadConversation(session.id) },
            create = { newConversation(session.id) },
        )
    }

    /** 持有会话引用并确保已加载后执行 [block]；[createIfMissing] 为 false 时数据库里没有就抛 NotFoundException */
    private suspend fun <T> withLoadedSession(
        conversationId: Uuid,
        createIfMissing: Boolean = true,
        newConversationAssistantId: Uuid? = null,
        block: suspend (ConversationSession) -> T,
    ): T = sessionManager.withSession(conversationId) { session ->
        session.initialize(
            load = { loadConversation(conversationId) },
            create = {
                if (!createIfMissing) throw NotFoundException("Conversation not found")
                newConversation(conversationId, newConversationAssistantId)
            },
        )
        block(session)
    }

    // 带上助手的预设消息；[assistantId] 为空或助手已被删除时用当前助手
    private suspend fun newConversation(conversationId: Uuid, assistantId: Uuid? = null): Conversation {
        val settings = settingsStore.awaitLoaded()
        val assistant = assistantId?.let { settings.getAssistantById(it) } ?: settings.getCurrentAssistant()
        return Conversation.ofId(
            id = conversationId,
            assistantId = assistant.id,
            newConversation = true
        ).updateCurrentMessages(assistant.presetMessages)
    }

    // 引入会话配置之前创建的会话没有固定配置，加载时按助手当前的值补上，之后不再随助手变化。
    private suspend fun loadConversation(conversationId: Uuid): Conversation? {
        val conversation = conversationRepo.getConversationById(conversationId) ?: return null
        // settingsFlow 在启动初期还是占位值，固定配置必须基于真实设置
        val bound = conversation.bindConfig(settingsStore.awaitLoaded())
        if (bound !== conversation) conversationRepo.updateConversationConfig(bound)
        return bound
    }

    /**
     * 加载会话后在最新状态上修改并落库。
     * 删除消息或切换分支也可能解除工具审批阻塞，落库后重新检查队列。
     */
    private suspend fun mutate(conversationId: Uuid, transform: (Conversation) -> Conversation): Conversation =
        withLoadedSession(conversationId) { session ->
            session.update(transform)
            session.flush().also { dispatchInbox(conversationId) }
        }

    // 只删上次落库时引用、这次落库不再引用的文件；只在内存里出现过的文件宁可漏删也不误删
    private fun deleteUnreferencedFiles(previous: Conversation, current: Conversation) {
        val session = sessionManager.get(current.id)
        val queuedFiles = (session?.inbox?.state?.value?.messages.orEmpty() +
            listOfNotNull(session?.submittingMessage))
            .flatMap { it.parts }.localFileUrls().map { it.toUri() }
        val retainedFiles = (current.files + queuedFiles).toSet()
        val deletedFiles = previous.files.filter { it !in retainedFiles }
        if (deletedFiles.isNotEmpty()) {
            filesManager.deleteChatFiles(deletedFiles)
            Log.w(TAG, "deleteUnreferencedFiles: $deletedFiles")
        }
    }

    // ---- 发送消息 ----

    fun getInboxFlow(conversationId: Uuid): StateFlow<InboxState> =
        sessionManager.getInboxFlow(conversationId)

    /** 删除收件箱里的一项：用户输入连同只被它引用的附件一起删，通知直接丢弃 */
    fun removeInboxItem(conversationId: Uuid, itemId: Uuid) {
        (sessionManager.get(conversationId)?.inbox?.remove(itemId) as? QueuedMessage)
            ?.let(::cleanupQueuedAttachments)
        dispatchInbox(conversationId)
    }

    fun beginEditQueuedMessage(conversationId: Uuid, messageId: Uuid): QueuedMessage? =
        sessionManager.get(conversationId)?.inbox?.beginEdit(messageId)

    fun finishEditQueuedMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>? = null
    ) {
        sessionManager.get(conversationId)?.inbox?.finishEdit(messageId, parts)
            ?.let(::cleanupQueuedAttachments)
        dispatchInbox(conversationId)
    }

    private fun cleanupQueuedAttachments(previous: QueuedMessage) {
        val candidates = previous.parts.localFileUrls()
        if (candidates.isEmpty()) return
        appScope.launch {
            try {
                // 未打开的会话及未选中的分支也可能引用同一附件。
                val persistedReferences =
                    candidates.filter { conversationRepo.hasFileReference(it) }.toSet()
                // 数据库查询挂起期间队列可能已推进，删除前重新读取内存引用。
                val currentSessions = sessionManager.snapshot()
                val unusedFiles = unreferencedQueuedAttachmentUrls(
                    previous = previous,
                    conversations = currentSessions.map { it.state.value },
                    pendingMessages = currentSessions.flatMap {
                        it.inbox.state.value.messages + listOfNotNull(it.submittingMessage)
                    },
                ) - persistedReferences
                if (unusedFiles.isNotEmpty()) {
                    filesManager.deleteChatFiles(unusedFiles.map { it.toUri() })
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // 无法确认引用时保留文件，避免误删。
                Log.w(TAG, "Failed to clean queued attachments", e)
            }
        }
    }

    fun resumeInbox(conversationId: Uuid) {
        sessionManager.get(conversationId)?.inbox?.resume()
        dispatchInbox(conversationId)
    }

    fun sendMessage(conversationId: Uuid, content: List<UIMessagePart>, answer: Boolean = true) {
        if (content.isEmptyInputMessage()) return
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            // 没有排队的用户输入时，新消息就是用户要继续的意思；等待中的通知跟着这一轮发出
            if (session.inbox.state.value.messages.isEmpty()) session.inbox.resume()
            session.inbox.enqueue(content, answer)
            dispatchInbox(conversationId)
        }
    }

    /** Enqueue immediately; the result belongs to this item even after edits or later turns. */
    fun enqueueVoiceMessage(conversationId: Uuid, text: String): Deferred<String?> {
        val session = sessionManager.getOrCreate(conversationId)
        val reply = CompletableDeferred<String?>()
        synchronized(session) {
            check(text.isNotBlank()) { context.getString(R.string.chat_page_voice_empty) }
            check(!session.inbox.state.value.paused || session.inbox.state.value.messages.isEmpty()) {
                context.getString(R.string.chat_page_voice_resume_queue)
            }
            check(!session.state.value.isAwaitingToolApproval) {
                context.getString(R.string.chat_page_voice_tools_before_resume)
            }
            if (session.inbox.state.value.messages.isEmpty()) session.inbox.resume()
            session.inbox.enqueue(listOf(UIMessagePart.Text(text)), reply = reply)
            dispatchInbox(conversationId)
        }
        return reply
    }

    /**
     * 放入一条运行时通知，例如后台命令结束。
     * 正在生成时这一轮在下一步请求模型前取走；空闲时主动开一轮，不用等用户再发消息。
     */
    fun postNotice(conversationId: Uuid, key: String, notice: UIMessagePart.Notice) {
        sessionManager.getOrCreate(conversationId).inbox.post(key, notice)
        dispatchInbox(conversationId)
    }

    /** 会话空闲时从收件箱开始下一轮：先发用户输入，只剩通知时单独开一轮 */
    private fun dispatchInbox(conversationId: Uuid): Job? {
        val session = sessionManager.get(conversationId) ?: return null
        synchronized(session) {
            if (!session.canStartNextTurn) return null
            return when (val next = session.inbox.takeNext() ?: return null) {
                is InboxTurn.Message -> {
                    session.submittingMessage = next.message
                    sendQueuedMessage(session, next.message)
                }

                InboxTurn.Notices -> sendQueuedNotices(session)
            }
        }
    }

    private fun sendQueuedMessage(session: ConversationSession, queued: QueuedMessage): Job {
        val conversationId = session.id
        // 新消息开始初始化前就清掉旧回复，初始化失败或任务启动前取消也不能留下旧预览。
        session.replyMessageId.value = null
        val job = launchGenerationJob(
            conversationId = conversationId,
            keepAliveInBackground = queued.answer,
        ) {
            try {
                ensureInitialized(session)
                finishInterruptedPendingTools(session)

                val assistant = settingsStore.awaitLoaded().getStoredAssistantOf(session.state.value)
                val processedContent = queued.parts.replaceUserRegexes(assistant)

                val previousIds = session.state.value.currentMessages.mapTo(HashSet()) { it.id }
                // 等待中的通知存成用户消息之前的节点：写进回复的话，重新生成时就丢了。
                // 不回复时留在收件箱，这一轮结束后单独开一轮
                val notices = if (queued.answer) session.inbox.takeNotices() else emptyList()
                session.update {
                    it.copy(
                        messageNodes = it.messageNodes +
                            listOfNotNull(notices.takeIf { n -> n.isNotEmpty() }?.toNoticeNode()) +
                            UIMessage(
                                role = MessageRole.USER,
                                parts = processedContent,
                            ).toMessageNode(),
                    )
                }
                session.flush()
                session.submittingMessage = null

                val result = if (queued.answer) {
                    val group = session.state.value.group
                    if (group != null) {
                        val settings = settingsStore.awaitLoaded()
                        val mentioned = findDirectMentionMember(group, settings, processedContent)
                        if (mentioned != null) {
                            runGroupDirectAgentTurn(session, settings, group, mentioned)
                        } else {
                            runGroupTurn(session)
                        }
                    } else {
                        runTurn(session)
                    }
                } else null

                queued.reply?.completeWith(runCatching {
                    check(result != TurnResult.Failed) { context.getString(R.string.chat_page_voice_generation_failed) }
                    check((result as? TurnResult.Finished)?.reason !is AgentFinishReason.AwaitingApproval) {
                        context.getString(R.string.chat_page_voice_tool_approval)
                    }
                    session.state.value.currentMessages
                        .filter { it.id !in previousIds && it.role == MessageRole.ASSISTANT }
                        .joinToString("\n") { it.toText() }
                })
                // Voice owns playback, including when its observer has already left the page.
                // The ordinary autoplay collector must not read a late voice reply again.
                if (queued.reply == null) _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                queued.reply?.completeExceptionally(e)
                e.printStackTrace()
                reportFailure(session, e, R.string.error_title_send_message)
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) queued.reply?.completeExceptionally(cause)
            synchronized(session) {
                if (session.submittingMessage?.id == queued.id) session.submittingMessage = null
            }
        }
        session.setJob(job)
        return job
    }

    /** 只有通知在等时开的一轮：通知存成一个 user 节点，模型的回复是它的下一个节点 */
    private fun sendQueuedNotices(session: ConversationSession): Job {
        val conversationId = session.id
        session.replyMessageId.value = null
        val job = launchGenerationJob(conversationId = conversationId) {
            try {
                // 通知来自已经开始过的会话；会话刚被删除时不能重新创建
                session.initialize(
                    load = { loadConversation(conversationId) },
                    create = { throw NotFoundException("Conversation not found") },
                )
                // 加载前不知道是否在等审批；审批后执行完工具，这一轮会自己取走通知
                if (session.state.value.isAwaitingToolApproval) return@launchGenerationJob
                val notices = session.inbox.takeNotices()
                if (notices.isEmpty()) return@launchGenerationJob
                // 存成 user 节点：重新生成和分支都和普通消息一样
                session.update { it.copy(messageNodes = it.messageNodes + notices.toNoticeNode()) }
                session.flush()
                runTurn(session)
                _generationDoneFlow.emit(conversationId)
            } catch (e: NotFoundException) {
                Log.w(TAG, "sendQueuedNotices: conversation $conversationId not found, dropping notices")
                session.inbox.takeNotices()
            } catch (e: Exception) {
                reportFailure(session, e, R.string.error_title_generation)
            }
        }
        session.setJob(job)
        return job
    }

    private fun List<UIMessagePart.Notice>.toNoticeNode() =
        UIMessage(role = MessageRole.USER, parts = this).toMessageNode()

    // 发送、重新生成和审批失败时报告错误并暂停队列，排队的消息等用户处理完再继续
    private fun reportFailure(session: ConversationSession, error: Exception, @StringRes title: Int) {
        if (error is CancellationException) throw error
        session.inbox.pause()
        addError(error, session.id, title = context.getString(title))
    }

    // ---- 重新生成消息 ----

    /** 重新生成用户消息时去掉它之后的节点再回复；重新生成助手消息时在它的节点上新开一个分支 */
    fun regenerateAtMessage(conversationId: Uuid, messageId: Uuid) {
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            val previousJob = session.getJob()
            val job = launchGenerationJob(conversationId = conversationId) {
                try {
                    previousJob?.join()
                    session.replyMessageId.value = null
                    ensureInitialized(session)
                    val node = session.state.value.getMessageNodeByMessageId(messageId)
                        ?: return@launchGenerationJob

                    if (node.role == MessageRole.USER) {
                        session.tryUpdate { conversation ->
                            val index = conversation.messageNodes.indexOfFirst { it.id == node.id }
                            // 查找之后这条消息被删掉了
                            if (index == -1) return@tryUpdate null
                            conversation.copy(messageNodes = conversation.messageNodes.take(index + 1))
                        } ?: return@launchGenerationJob
                        session.flush()
                        if (session.state.value.group != null) runGroupTurn(session) else runTurn(session)
                    } else {
                        val conv = session.state.value
                        val group = conv.group
                        if (group != null) {
                            val message = node.currentMessage
                            val member = group.memberOf(message.agentId)
                            val settings = settingsStore.awaitLoaded()
                            val memberAssistant = member?.resolveAssistant(settings)
                            if (member != null && member.role == GroupRole.SUB && memberAssistant != null) {
                                // 子 Agent 的消息：只重跑它那个任务，作为这个节点的新分支
                                val task = group.tasks.firstOrNull { it.agentId == member.id }
                                val mainAssistant = group.main?.resolveAssistant(settings) ?: memberAssistant
                                val spec = GroupAgentSpec(
                                    assistant = memberAssistant.followMainWorkspace(mainAssistant).let { assistant ->
                                        task?.reasoningLevel?.let { level -> assistant.copy(reasoningLevel = level) }
                                            ?: assistant
                                    },
                                    agentId = member.id,
                                    agentName = groupAgentName(memberAssistant, "子 Agent"),
                                    labels = buildGroupLabels(settings, group),
                                    extraSystemPrompt = buildSubSystemPrompt(settings, group, memberAssistant),
                                    enableTools = true,
                                    directive = UIMessage(
                                        role = MessageRole.USER,
                                        parts = listOf(
                                            UIMessagePart.Text(
                                                "Please redo the task assigned to you by the Main Agent:\n" +
                                                    (task?.task ?: message.toText().take(2000))
                                            )
                                        ),
                                        isSynthetic = true,
                                    ),
                                    replyNodeId = node.id,
                                    startNodeCount = conv.messageNodes.size,
                                )
                                runGroupAgentTurn(session, spec)
                            } else {
                                runGroupTurn(session)
                            }
                        } else {
                            runTurn(session, regenerateNodeId = node.id)
                        }
                    }

                    _generationDoneFlow.emit(conversationId)
                } catch (e: Exception) {
                    reportFailure(session, e, R.string.error_title_regenerate_message)
                }
            }

            session.setJob(job)
        }
    }

    // ---- 处理工具调用审批 ----

    fun handleToolApproval(
        conversationId: Uuid,
        toolCallId: String,
        approved: Boolean,
        reason: String = "",
        answer: String? = null,
    ) {
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            val previousJob = session.getJob()

            val hasOtherPendingTools = session.state.value.currentMessages.any { message ->
                message.getTools().any { it.isPending && it.toolCallId != toolCallId }
            }

            val job = launchGenerationJob(
                conversationId = conversationId,
                keepAliveInBackground = !hasOtherPendingTools,
            ) {
                try {
                    afterPreviousGeneration(previousJob) {
                        ensureInitialized(session)
                        val newApprovalState = when {
                            answer != null -> ToolApprovalState.Answered(answer)
                            approved -> ToolApprovalState.Approved
                            else -> ToolApprovalState.Denied(reason)
                        }

                        val updated = session.tryUpdate { it.withToolApproval(toolCallId, newApprovalState) }
                            ?: return@afterPreviousGeneration
                        session.flush()

                        // Only continue generation when all pending tools are handled
                        if (!updated.isAwaitingToolApproval) {
                            runTurn(session)
                        }

                        _generationDoneFlow.emit(conversationId)
                    }
                } catch (e: Exception) {
                    reportFailure(session, e, R.string.error_title_tool_approval)
                }
            }

            session.setJob(job, cancelPrevious = false)
        }
    }

    // ---- 生成回复 ----

    /**
     * 生成一轮回复：请求模型、执行工具，直到模型不再调用工具、有工具需要审批或达到步数上限。
     *
     * 默认接着当前分支的末尾回复；[regenerateNodeId] 不为空时只发送这个节点之前的消息，回复作为它的新分支。
     * 发送的最后一条是助手消息时从它继续（比如审批之后），回复写回那条消息。
     * 开了自动压缩时，工具执行完发现上下文占用达到阈值就在这里压缩，之后的步骤写进检查点后面新的一条回复。
     * 失败时报告错误、暂停消息队列并返回 [TurnResult.Failed]；取消时直接抛出。
     */
    private suspend fun runTurn(
        session: ConversationSession,
        regenerateNodeId: Uuid? = null,
        groupTurn: GroupAgentSpec? = null,
    ): TurnResult {
        val conversationId = session.id
        // 先清理上一轮状态；确定历史后，仅为真正的续写恢复消息 ID。
        session.replyMessageId.value = null
        // 生成开始前失败时通知只用来取消 Live Update，用不到发送者名称
        var senderName = ""
        try {
            val settings = settingsStore.awaitLoaded()
            // 清掉上一轮的建议；没法继续执行的工具调用发给模型会被拒绝，先去掉。
            // 重新生成时只清理要发给模型的节点，被重新生成的节点保持原样，旧回复留作分支
            val conversation = session.update { latest ->
                val untilNode = if (groupTurn != null) {
                    // 并行执行时只清理这一轮开始前就有的节点，别动其他成员正在生成的消息
                    groupTurn.startNodeCount.coerceAtMost(latest.messageNodes.size)
                } else {
                    regenerateNodeId
                        ?.let { nodeId -> latest.messageNodes.indexOfFirst { it.id == nodeId } }
                        ?.takeIf { it != -1 }
                        ?: latest.messageNodes.size
                }
                latest.copy(chatSuggestions = emptyList()).withoutUnresumableToolCalls(untilNode)
            }

            var target = if (groupTurn != null) {
                groupReplyTargetOf(conversation, groupTurn)
            } else {
                replyTargetOf(conversation, regenerateNodeId)
            }
            // 接着上一条助手消息写时就是它，否则等第一次输出。要在 createContext 之前换掉，
            // 它会挂起也可能失败，期间或失败后不能还指着上一轮的回复
            session.replyMessageId.value = target.continuedMessageId
            // 中途压缩把检查点插在回复之后；重新生成较早的消息时后面还有别的节点，不压缩
            val canCompress = groupTurn == null &&
                (regenerateNodeId == null || conversation.messageNodes.lastOrNull()?.id == regenerateNodeId)

            val turn = if (groupTurn != null) {
                requestFactory.createGroupContext(
                    settings = settings,
                    conversation = conversation,
                    assistant = groupTurn.assistant,
                    group = GroupTurnInfo(
                        agentId = groupTurn.agentId,
                        labels = groupTurn.labels,
                        extraSystemPrompt = groupTurn.extraSystemPrompt,
                    ),
                    enableTools = groupTurn.enableTools,
                    toolsOverride = groupTurn.toolsOverride,
                    maxSteps = groupTurn.maxSteps,
                )
            } else {
                requestFactory.createContext(settings, conversation)
            }
            senderName = if (groupTurn != null) {
                groupTurn.agentName
            } else if (turn.assistant.useAssistantAvatar) {
                turn.assistant.name.ifEmpty { context.getString(R.string.assistant_page_default_assistant) }
            } else {
                turn.model.displayName
            }
            if (groupTurn == null || groupTurn.enableTools) {
                warnIfToolsUnavailable(turn, conversationId)
            }

            var finishReason: AgentFinishReason? = null
            // 上一段是压缩后新开的；摘要加系统提示词本身就超过阈值时再压也没用，这一轮不再压缩
            var afterCompression = false
            var compressionUseless = false
            var lastCheckpoint = TimeSource.Monotonic.markNow()
            try {
                while (true) {
                    val replyNodeId = target.nodeId
                    val freshReply = afterCompression
                    val (request, hooks) = requestFactory.createAgent(
                        turn = turn,
                        messages = target.history,
                        processingStatus = session.processingStatus,
                        takePendingParts = session.inbox::takeNotices,
                        pauseAfterTools = pause@{ message ->
                            if (!canCompress || compressionUseless) return@pause false
                            // 同一条回复只试一次，压缩失败后接着它写时不再重试
                            if (message.id == session.autoCompressedReplyId) return@pause false
                            if (!reachesAutoCompressThreshold(turn.model, message.contextTokens())) return@pause false
                            if (freshReply && (message.stepCount ?: 0) <= 1) {
                                compressionUseless = true
                                return@pause false
                            }
                            true
                        },
                    )
                    finishReason = null
                    runAgent(request, hooks).flowOn(Dispatchers.IO).collect { event ->
                        when (event) {
                            is AgentEvent.MessageUpdated -> {
                                // 生成过程中只有网络重试的提示会留着，收到新内容说明重试已经成功
                                session.processingStatus.value = null
                                val updatedMessage = if (groupTurn != null) {
                                    event.message.copy(
                                        agentId = groupTurn.agentId,
                                        agentName = groupTurn.agentName,
                                    )
                                } else {
                                    event.message
                                }
                                session.update { it.upsertMessage(replyNodeId, updatedMessage) }
                                session.replyMessageId.value = updatedMessage.id
                                // 通知等边缘副作用由 ChatNotificationManager 消费；
                                // tryEmit 不挂起，事件丢失只影响单次通知更新，不能反压生成链
                                appEventBus.tryEmit(
                                    AppEvent.ChatGenerationUpdate(conversationId, updatedMessage, senderName)
                                )
                                // 平时等这一轮结束才落库，中途进程崩溃或被杀时整轮的操作都没了 (#2377)。
                                // 工具执行完是完整的一步，只在这里存，不会把生成到一半的内容写进库
                                if (updatedMessage.endsWithExecutedTool() &&
                                    lastCheckpoint.elapsedNow() >= TurnCheckpointInterval
                                ) {
                                    lastCheckpoint = TimeSource.Monotonic.markNow()
                                    saveTurnCheckpoint(session)
                                }
                            }

                            is AgentEvent.Retrying -> {
                                logRetry(event.attempt)
                                session.processingStatus.value = retryStatus(event.attempt)
                            }

                            is AgentEvent.Finished -> {
                                Log.i(TAG, "runTurn: finished (${event.reason})")
                                finishReason = event.reason
                            }
                        }
                    }
                    if (finishReason != AgentFinishReason.Paused) break

                    afterCompression = compressMidTurn(session)
                    // 压缩成功：检查点在末尾，新开一条回复；失败：接着刚才那条回复写
                    target = replyTargetOf(session.state.value, regenerateNodeId = null)
                    session.replyMessageId.value = target.continuedMessageId
                }
            } finally {
                withContext(NonCancellable) {
                    session.processingStatus.value = null
                    // 可能被取消了，或者意外结束，兜底保存
                    val finished = session.finishGeneration()
                    // 生成结束：取消 Live Update 通知，后台时发送完成通知
                    appEventBus.emit(
                        AppEvent.ChatGenerationEnded(
                            conversationId = conversationId,
                            senderName = senderName,
                            contentPreview = finished.currentMessages.lastOrNull()
                                ?.toText()?.take(50)?.trim() ?: "",
                        )
                    )
                }
            }

            val reason = checkNotNull(finishReason)
            // 等待审批时这一轮还没结束，标题、建议和记忆整理等审批之后再做
            if (reason !is AgentFinishReason.AwaitingApproval) {
                if (groupTurn == null) {
                    sessionManager.launchWithSession(conversationId) { generateTitle(conversationId) }
                    sessionManager.launchWithSession(conversationId) { generateSuggestion(conversationId) }
                    if (turn.assistant.enableMemory) memoryConsolidationScheduler.onTurnFinished(session.state.value)
                } else if (session.state.value.title.isBlank()) {
                    sessionManager.launchWithSession(conversationId) { generateTitle(conversationId) }
                }
            }
            return TurnResult.Finished(reason)
        } catch (e: CancellationException) {
            appEventBus.tryEmit(AppEvent.ChatGenerationEnded(conversationId, senderName, null))
            throw e
        } catch (e: InvalidMcpServerNamesException) {
            session.inbox.pause()
            addError(
                error = IllegalStateException(
                    context.getString(R.string.error_mcp_invalid_server_name, e.names.joinToString(", "))
                ),
                conversationId = conversationId,
            )
            return TurnResult.Failed
        } catch (e: Exception) {
            // 兜底取消 Live Update 通知（生成开始前失败时上面的 finally 不会执行）
            appEventBus.tryEmit(AppEvent.ChatGenerationEnded(conversationId, senderName, null))
            session.inbox.pause()
            e.printStackTrace()
            addError(e, conversationId, title = context.getString(R.string.error_title_generation))
            Logging.log(TAG, "runTurn: $e")
            Logging.log(TAG, e.stackTraceToString())
            return TurnResult.Failed
        } catch (e: OutOfMemoryError) {
            // 组装请求体时一次性分配上百 MB（多张大图的 base64）会 OOM。它不是 Exception，
            // 不接住就只会落到 AppScope 打日志，界面看不到任何错误 (#2365)。
            // 抛出后那块大分配已随栈展开释放，可以继续运行
            appEventBus.tryEmit(AppEvent.ChatGenerationEnded(conversationId, senderName, null))
            session.inbox.pause()
            Log.e(TAG, "runTurn: out of memory", e)
            Logging.log(TAG, "runTurn: $e")
            addError(
                IllegalStateException(
                    "Out of memory while building the request. The conversation likely contains too many " +
                        "or too large images; remove some of them or start a new conversation.",
                    e
                ),
                conversationId,
                title = context.getString(R.string.error_title_generation)
            )
            return TurnResult.Failed
        }
    }

    // ---- 群聊 ----

    /** 群聊里一轮发言的成员配置；[directive] 是不落库的临时指令，追加在历史末尾 */
    private data class GroupAgentSpec(
        val assistant: Assistant,
        val agentId: Uuid,
        val agentName: String,
        val labels: Map<Uuid, String>,
        val extraSystemPrompt: String,
        val enableTools: Boolean,
        val directive: UIMessage?,
        // 这一轮写进哪个节点；并行执行时靠它定位自己的消息，不用「最后一条」
        val replyNodeId: Uuid = Uuid.random(),
        // 开始时已有的节点数，清理不可续写工具时不动这之后的节点（并行时别删了别人正在生成的消息）
        val startNodeCount: Int = 0,
        val toolsOverride: List<Tool>? = null,
        // 最多请求模型的次数；主 Agent 调 assign_task 的轮次设 1，执行完工具就停，不再重复规划
        val maxSteps: Int = 256,
    )

    /**
     * 新建群聊会话：主 Agent 必须有一个，审查 Agent 可选，子 Agent 可以有多个。
     * 成员可以是助手，也可以直接选模型（按模型合成一个只用该模型的助手）。
     */
    suspend fun createGroupConversation(members: List<GroupMember>): Conversation {
        val settings = settingsStore.awaitLoaded()
        val valid = members.filter { it.resolveAssistant(settings) != null }
        val main = valid.firstOrNull { it.role == GroupRole.MAIN }
            ?: throw IllegalArgumentException("Main agent required")
        val reviewer = valid.firstOrNull { it.role == GroupRole.REVIEWER }
        val subs = valid.filter { it.role == GroupRole.SUB }
        val normalized = buildList {
            add(main)
            reviewer?.let { add(it) }
            subs.forEach { add(it) }
        }
        val mainAssistant = main.resolveAssistant(settings)
            ?: throw IllegalArgumentException("Main agent not found")
        var conversation = Conversation.ofId(
            id = Uuid.random(),
            assistantId = mainAssistant.id,
            newConversation = true,
        ).copy(group = GroupChat(members = normalized))
        conversation = if (main.assistantId != null) {
            conversation.bindConfig(settings)
        } else {
            val mainModel = settings.findModelById(mainAssistant.chatModelId ?: settings.chatModelId)
            conversation.copy(config = ConversationConfig(chatModelId = mainModel?.id))
        }
        val saved = conversationStore.prepareWrite()(conversation)
        conversationRepo.insertConversation(saved)
        return saved
    }

    /** 更新群聊成员（启用/停用、暂停、增删、调整顺序） */
    suspend fun updateGroupMembers(conversationId: Uuid, members: List<GroupMember>) {
        updateGroupChat(conversationId) { g -> g.copy(members = members) }
    }

    /** 更新群聊配置（成员、审查规划开关等） */
    suspend fun updateGroupChat(conversationId: Uuid, transform: (GroupChat) -> GroupChat) {
        withLoadedSession(conversationId) { session ->
            session.update { it.withGroupChat(transform) }
            session.flush()
        }
    }

    /**
     * 暂停某个正在跑的子 Agent：标记为暂停并停止当前这一轮（本轮群聊回到空闲），
     * 之后可在群聊 Agents 管理页里恢复。
     */
    suspend fun pauseSubAgent(conversationId: Uuid, agentId: Uuid) {
        val session = sessionManager.getOrCreate(conversationId)
        ensureInitialized(session)
        session.update { conv ->
            conv.withGroupChat { g ->
                g.copy(members = g.members.map { member ->
                    if (member.role == GroupRole.SUB && member.id == agentId) {
                        member.copy(paused = true)
                    } else {
                        member
                    }
                })
            }
        }
        session.flush()
        // 只取消这个子 Agent 正在跑的任务，其他成员继续
        cancelGroupTaskJobs(conversationId, agentId)
    }

    /** 重新制定工作规划（/plan）：直接重新跑一遍规划流程 */
    fun replanGroup(conversationId: Uuid) {
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            if (session.getJob() != null) return
            val job = launchGenerationJob(conversationId = conversationId) {
                try {
                    ensureInitialized(session)
                    if (session.state.value.group == null) return@launchGenerationJob
                    runGroupTurn(session)
                    _generationDoneFlow.emit(conversationId)
                } catch (e: Exception) {
                    reportFailure(session, e, R.string.error_title_generation)
                }
            }
            session.setJob(job)
        }
    }

    /** 清空当前规划状态（/clear）：先停掉正在跑的任务再清 */
    suspend fun clearGroupPlan(conversationId: Uuid) {
        val session = sessionManager.get(conversationId)
        if (session != null) {
            val jobs = synchronized(session) { session.cancelJobs() }
            jobs.forEach { it.join() }
        }
        withLoadedSession(conversationId) { s ->
            s.update {
                it.withGroupChat { g -> g.copy(phase = GroupPhase.IDLE, planMessageId = null, tasks = emptyList()) }
            }
            s.flush()
        }
    }

    /** 重新执行失败的子 Agent 任务（/retry） */
    fun retryFailedSubAgents(conversationId: Uuid) {
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            if (session.getJob() != null) return
            val job = launchGenerationJob(conversationId = conversationId) {
                try {
                    ensureInitialized(session)
                    val group = session.state.value.group ?: return@launchGenerationJob
                    if (group.tasks.none { it.failed }) return@launchGenerationJob
                    session.update { conv ->
                        conv.withGroupChat { g ->
                            g.copy(
                                phase = GroupPhase.EXECUTING,
                                tasks = g.tasks.map { if (it.failed) it.copy(failed = false) else it },
                            )
                        }
                    }
                    session.flush()
                    runGroupExecution(session)
                    _generationDoneFlow.emit(conversationId)
                } catch (e: Exception) {
                    reportFailure(session, e, R.string.error_title_generation)
                }
            }
            session.setJob(job)
        }
    }

    /** 执行当前群聊任务列表（手动添加任务后点执行） */
    fun runGroupTasksNow(conversationId: Uuid) {
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            if (session.getJob() != null) return
            val job = launchGenerationJob(conversationId = conversationId) {
                try {
                    ensureInitialized(session)
                    val group = session.state.value.group ?: return@launchGenerationJob
                    if (group.tasks.none { !it.skipped }) return@launchGenerationJob
                    session.update { conv ->
                        conv.withGroupChat { g -> g.copy(phase = GroupPhase.EXECUTING) }
                    }
                    session.flush()
                    runGroupExecution(session)
                    _generationDoneFlow.emit(conversationId)
                } catch (e: Exception) {
                    reportFailure(session, e, R.string.error_title_generation)
                }
            }
            session.setJob(job)
        }
    }

    /** 复制群聊：按当前成员配置新建一个相同群聊（不带消息） */
    suspend fun duplicateGroupConversation(conversationId: Uuid): Conversation? {
        val source = getConversation(conversationId) ?: return null
        val group = source.group ?: return null
        val copy = Conversation.ofId(
            id = Uuid.random(),
            assistantId = source.assistantId,
            newConversation = true,
        ).copy(
            group = group.copy(phase = GroupPhase.IDLE, planMessageId = null, tasks = emptyList()),
            config = source.config,
        )
        val saved = conversationStore.prepareWrite()(copy)
        conversationRepo.insertConversation(saved)
        return saved
    }

    /**
     * 用户确认工作规划后开始执行：子 Agent 按任务并行执行，主 Agent 检查结果并按需要求返工；
     * 没有子 Agent 时由主 Agent 自己按规划完成工作。执行结束后回到空闲状态。
     */
    fun confirmGroupPlan(
        conversationId: Uuid,
        editedPlan: String? = null,
        tasks: List<GroupTask>? = null,
    ) {
        val session = sessionManager.getOrCreate(conversationId)
        synchronized(session) {
            if (session.getJob() != null) return
            val job = launchGenerationJob(conversationId = conversationId) {
                try {
                    ensureInitialized(session)
                    val conversation = session.state.value
                    val group = conversation.group ?: return@launchGenerationJob
                    if (group.phase != GroupPhase.AWAITING_PLAN) return@launchGenerationJob
                    if (editedPlan != null) {
                        val planId = group.planMessageId ?: return@launchGenerationJob
                        session.update { it.updateMessageParts(planId, listOf(UIMessagePart.Text(editedPlan))) }
                    }
                    session.update {
                        it.withGroupChat { g ->
                            g.copy(
                                phase = GroupPhase.EXECUTING,
                                tasks = tasks ?: g.tasks,
                            )
                        }
                    }
                    session.flush()
                    runGroupExecution(session)
                    _generationDoneFlow.emit(conversationId)
                } catch (e: Exception) {
                    reportFailure(session, e, R.string.error_title_generation)
                }
            }
            session.setJob(job)
        }
    }

    /** 群聊收到用户消息后的第一步：主 Agent 制定工作规划并分配任务，审查 Agent 审查通过后等用户确认 */
    private suspend fun runGroupTurn(session: ConversationSession): TurnResult {
        val settings = settingsStore.awaitLoaded()
        val conversation = session.update { latest ->
            latest.copy(chatSuggestions = emptyList()).withoutUnresumableToolCalls()
        }
        val group = conversation.group ?: return runTurn(session)
        val mainMember = group.main
        val mainAssistant = mainMember?.resolveAssistant(settings)
        if (mainMember == null || mainAssistant == null) {
            session.inbox.pause()
            addError(
                error = IllegalStateException("群聊缺少主 Agent，或主 Agent 对应的助手已被删除"),
                conversationId = session.id,
            )
            return TurnResult.Failed
        }
        session.update {
            it.withGroupChat { g ->
                g.copy(phase = GroupPhase.PLANNING, planMessageId = null, tasks = emptyList())
            }
        }
        session.flush()

        val labels = buildGroupLabels(settings, group)
        val reviewerMember = group.activeReviewer
        val reviewerAssistant = reviewerMember?.resolveAssistant(settings)
        var directiveText = if (group.hasActiveSubs) {
            "Please first make a work plan for my request and use assign_task to assign tasks to the sub agents. Wait for my confirmation before executing."
        } else {
            "Please first make a work plan for my request. Wait for my confirmation before executing."
        }
        var reviewRound = 0
        var result: TurnResult = TurnResult.Failed
        while (true) {
            val planSpec = GroupAgentSpec(
                assistant = mainAssistant,
                agentId = mainMember.id,
                agentName = groupAgentName(mainAssistant, "主 Agent"),
                labels = labels,
                extraSystemPrompt = buildPlanSystemPrompt(settings, group, mainAssistant),
                enableTools = false,
                directive = UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Text(directiveText)),
                    isSynthetic = true,
                ),
                startNodeCount = session.state.value.messageNodes.size,
                toolsOverride = if (group.hasActiveSubs) listOf(buildAssignTaskTool(), buildPauseAgentTool()) else emptyList(),
                maxSteps = 1,
            )
            result = runGroupAgentTurn(session, planSpec)
            if (result is TurnResult.Failed) {
                session.update { it.withGroupChat { g -> g.copy(phase = GroupPhase.IDLE, planMessageId = null) } }
                session.flush()
                return result
            }
            // 开启「审查 Agent 审查规划」时先审查规划，不通过就让主 Agent 按意见修改（最多两轮）
            if (reviewerAssistant == null || reviewerMember == null || !group.reviewerReviewsPlan || reviewRound >= MAX_REVIEW_ROUNDS) break
            val reviewSpec = GroupAgentSpec(
                assistant = reviewerAssistant.followMainWorkspace(mainAssistant),
                agentId = reviewerMember.id,
                agentName = groupAgentName(reviewerAssistant, "审查 Agent"),
                labels = labels,
                extraSystemPrompt = buildReviewSystemPrompt(settings, group, reviewerAssistant),
                enableTools = false,
                directive = UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Text("Please review the Main Agent's work plan and task assignment.")),
                    isSynthetic = true,
                ),
                startNodeCount = session.state.value.messageNodes.size,
            )
            val reviewResult = runGroupAgentTurn(session, reviewSpec)
            if (reviewResult is TurnResult.Failed) {
                session.update { it.withGroupChat { g -> g.copy(phase = GroupPhase.IDLE, planMessageId = null) } }
                session.flush()
                return reviewResult
            }
            val reviewText = session.state.value.currentMessages
                .lastOrNull { it.role == MessageRole.ASSISTANT && it.agentId == reviewerMember.id }
                ?.toText()
                .orEmpty()
            if (isReviewPass(reviewText)) break
            reviewRound++
            directiveText = "Reviewer Agent's revision suggestions:\n$reviewText\nPlease adjust the work plan and task assignment accordingly."
        }

        val currentMessages = session.state.value.currentMessages
        val planMessageId = currentMessages
            .lastOrNull { it.role == MessageRole.ASSISTANT && it.agentId == mainMember.id }?.id
        if (planMessageId == null) {
            session.update {
                it.withGroupChat { g -> g.copy(phase = GroupPhase.IDLE, planMessageId = null, tasks = emptyList()) }
            }
            session.flush()
            addError(IllegalStateException("群聊规划没有生成有效回复"), session.id)
            return result
        }
        val planMessage = session.state.value.getMessageNodeByMessageId(planMessageId)?.currentMessage
        // 主 Agent 可能在规划里调用了 pause_agent，先应用暂停再解析任务分配
        val pausedIds = planMessage?.let { parsePausedAgents(it, group.subs, settings) }.orEmpty()
        if (pausedIds.isNotEmpty()) {
            session.update { conv ->
                conv.withGroupChat { g ->
                    g.copy(members = g.members.map { member ->
                        if (member.role == GroupRole.SUB && member.id in pausedIds) {
                            member.copy(paused = true)
                        } else {
                            member
                        }
                    })
                }
            }
        }
        val latestGroup = session.state.value.group ?: group
        val tasks = if (latestGroup.hasActiveSubs && planMessage != null) {
            parseAssignedTasks(planMessage, latestGroup.activeSubs, settings)
                .ifEmpty { fallbackGroupTasks(settings, latestGroup) }
        } else {
            emptyList()
        }
        session.update {
            it.withGroupChat { g ->
                g.copy(phase = GroupPhase.AWAITING_PLAN, planMessageId = planMessageId, tasks = tasks)
            }
        }
        session.flush()
        _generationDoneFlow.emit(session.id)
        return result
    }

    /** 主 Agent 没调用 assign_task 时兜底：每个子 Agent 按规划自行完成自己负责的部分 */
    private fun fallbackGroupTasks(settings: Settings, group: GroupChat): List<GroupTask> =
        group.activeSubs.map { member ->
            GroupTask(agentId = member.id, task = "根据主 Agent 的工作规划，完成你负责的部分。")
        }

    /** 按群聊配置执行：子 Agent 并行工作，主 Agent 检查并可按需要求返工；没有子 Agent 时主 Agent 自己完成 */
    private suspend fun runGroupExecution(session: ConversationSession) {
        val settings = settingsStore.awaitLoaded()
        val conversation = session.state.value
        val group = conversation.group ?: return
        val mainMember = group.main ?: return
        val mainAssistant = mainMember.resolveAssistant(settings) ?: return
        val labels = buildGroupLabels(settings, group)
        try {
            if (group.hasActiveSubs) {
                var tasks = group.tasks.filter { task ->
                    !task.skipped && group.activeSubs.any { it.id == task.agentId }
                }
                if (tasks.isEmpty()) {
                    // 任务全被跳过：直接让主 Agent 回复
                    runMainSummaryTurn(session, settings, group, mainAssistant, labels)
                    return
                }
                var reworkRound = 0
                while (true) {
                    val baseNodeCount = session.state.value.messageNodes.size
                    // supervisorScope：暂停单个子 Agent 时只取消它自己的任务，其他成员继续
                    val results = supervisorScope {
                        val deferredList = tasks.map { task ->
                            val deferred = async {
                                runCatching {
                                    runSubAgentTask(
                                        session = session,
                                        settings = settings,
                                        group = group,
                                        mainAssistant = mainAssistant,
                                        labels = labels,
                                        task = task,
                                        isRework = reworkRound > 0,
                                        startNodeCount = baseNodeCount,
                                    )
                                }.getOrElse { e ->
                                    if (e is CancellationException) throw e
                                    TurnResult.Failed
                                }
                            }
                            registerGroupTaskJob(session.id, task.agentId, deferred)
                            deferred.invokeOnCompletion {
                                unregisterGroupTaskJob(session.id, task.agentId, deferred)
                            }
                            deferred
                        }
                        deferredList.map { deferred ->
                            try {
                                deferred.await()
                            } catch (e: CancellationException) {
                                if (!currentCoroutineContext().isActive) throw e
                                TurnResult.Failed
                            }
                        }
                    }
                    // 失败的任务记下来并告诉主 Agent，由它决定重派还是跳过；被暂停的成员不算失败
                    val pausedMemberIds = session.state.value.group?.members
                        ?.filter { it.role == GroupRole.SUB && it.paused }
                        ?.mapTo(mutableSetOf()) { it.id }
                        .orEmpty()
                    val failedTaskIds = tasks.filterIndexed { index, task ->
                        results[index] is TurnResult.Failed && task.agentId !in pausedMemberIds
                    }.mapTo(mutableSetOf()) { it.agentId }
                    session.update { conv ->
                        conv.withGroupChat { g ->
                            g.copy(tasks = g.tasks.map { task ->
                                when {
                                    task.agentId in failedTaskIds -> task.copy(failed = true)
                                    tasks.any { it.agentId == task.agentId } -> task.copy(failed = false)
                                    else -> task
                                }
                            })
                        }
                    }
                    val failedNames = tasks.filter { it.agentId in failedTaskIds }
                        .mapNotNull { task ->
                            group.activeSubs.firstOrNull { it.id == task.agentId }
                                ?.resolveAssistant(settings)?.name?.takeIf { it.isNotBlank() }
                        }
                    val checkPrompt = buildString {
                        append("The sub agents have finished. Please check the results: if all good, reply to me directly; if rework is needed, call assign_task.")
                        if (failedNames.isNotEmpty()) {
                            append(" Note: these sub agents failed: ${failedNames.joinToString(", ")}. You may call assign_task to reassign, or skip them.")
                        }
                    }
                    // 主 Agent 检查子 Agent 的结果：合格就输出最终回复，不合格用 assign_task 要求返工
                    val checkSpec = GroupAgentSpec(
                        assistant = mainAssistant,
                        agentId = mainMember.id,
                        agentName = groupAgentName(mainAssistant, "主 Agent"),
                        labels = labels,
                        extraSystemPrompt = buildCheckSystemPrompt(settings, group, mainAssistant),
                        enableTools = false,
                        directive = UIMessage(
                            role = MessageRole.USER,
                            parts = listOf(UIMessagePart.Text(checkPrompt)),
                            isSynthetic = true,
                        ),
                        startNodeCount = session.state.value.messageNodes.size,
                        toolsOverride = listOf(buildAssignTaskTool(), buildPauseAgentTool()),
                        maxSteps = 1,
                    )
                    val checkResult = runGroupAgentTurn(session, checkSpec)
                    if (checkResult is TurnResult.Failed) return
                    val checkMessage = session.state.value.currentMessages
                        .lastOrNull { it.role == MessageRole.ASSISTANT && it.agentId == mainMember.id }
                    val pausedIds = checkMessage?.let { parsePausedAgents(it, group.subs, settings) }.orEmpty()
                    if (pausedIds.isNotEmpty()) {
                        session.update { conv ->
                            conv.withGroupChat { g ->
                                g.copy(members = g.members.map { member ->
                                    if (member.role == GroupRole.SUB && member.id in pausedIds) {
                                        member.copy(paused = true)
                                    } else {
                                        member
                                    }
                                })
                            }
                        }
                    }
                    val latestGroup = session.state.value.group ?: group
                    val reworkTasks = checkMessage?.let { parseAssignedTasks(it, latestGroup.activeSubs, settings) }.orEmpty()
                    if (reworkTasks.isEmpty()) break
                    if (reworkRound >= MAX_REWORK_ROUNDS) {
                        runMainSummaryTurn(session, settings, group, mainAssistant, labels)
                        break
                    }
                    reworkRound++
                    tasks = reworkTasks
                }
            } else {
                // 没有子 Agent：主 Agent 自己制定规划、工作、审批
                val workSpec = GroupAgentSpec(
                    assistant = mainAssistant,
                    agentId = mainMember.id,
                    agentName = groupAgentName(mainAssistant, "主 Agent"),
                    labels = labels,
                    extraSystemPrompt = buildMainWorkSystemPrompt(settings, group, mainAssistant),
                    enableTools = true,
                    directive = UIMessage(
                        role = MessageRole.USER,
                        parts = listOf(UIMessagePart.Text("I have confirmed the work plan. Please start executing it and reply when done.")),
                        isSynthetic = true,
                    ),
                    startNodeCount = session.state.value.messageNodes.size,
                )
                runGroupAgentTurn(session, workSpec)
            }
        } finally {
            if (session.isInitialized) {
                session.update {
                    it.withGroupChat { g ->
                        // 保留失败的任务，/retry 和 /tasks 还要用；成功的任务清掉
                        g.copy(phase = GroupPhase.IDLE, planMessageId = null, tasks = g.tasks.filter { task -> task.failed })
                    }
                }
                session.flush()
            }
        }
    }

    /** 主 Agent 汇总回复（不带工具）：没有可执行任务或返工次数用完时用 */
    private suspend fun runMainSummaryTurn(
        session: ConversationSession,
        settings: Settings,
        group: GroupChat,
        mainAssistant: Assistant,
        labels: Map<Uuid, String>,
    ) {
        val summarySpec = GroupAgentSpec(
            assistant = mainAssistant,
            agentId = group.main?.id ?: mainAssistant.id,
            agentName = groupAgentName(mainAssistant, "主 Agent"),
            labels = labels,
            extraSystemPrompt = buildSummarySystemPrompt(settings, group, mainAssistant),
            enableTools = false,
            directive = UIMessage(
                role = MessageRole.USER,
                parts = listOf(UIMessagePart.Text("Please summarize the results and reply to me.")),
                isSynthetic = true,
            ),
            startNodeCount = session.state.value.messageNodes.size,
        )
        runGroupAgentTurn(session, summarySpec)
    }

    /** 执行一个子 Agent 的任务（并行调用，各自写自己的消息节点） */
    private suspend fun runSubAgentTask(
        session: ConversationSession,
        settings: Settings,
        group: GroupChat,
        mainAssistant: Assistant,
        labels: Map<Uuid, String>,
        task: GroupTask,
        isRework: Boolean,
        startNodeCount: Int,
    ): TurnResult {
        val subMember = group.activeSubs.firstOrNull { it.id == task.agentId } ?: return TurnResult.Failed
        val subAssistant = subMember.resolveAssistant(settings) ?: return TurnResult.Failed
        val name = groupAgentName(subAssistant, "子 Agent")
        val directiveText = buildString {
            if (isRework) {
                appendLine("The Main Agent asks you to rework. Please redo the work according to the requirements below:")
            } else {
                appendLine("It is your turn (Sub Agent \"$name\") to carry out the task assigned by the Main Agent:")
            }
            appendLine(task.task)
            if (task.extraRequirement.isNotBlank()) {
                appendLine()
                appendLine("User's additional requirement:")
                appendLine(task.extraRequirement)
            }
            appendLine()
            append("When done, briefly report the result.")
        }
        val spec = GroupAgentSpec(
            assistant = subAssistant.followMainWorkspace(mainAssistant).let { assistant ->
                task.reasoningLevel?.let { level -> assistant.copy(reasoningLevel = level) } ?: assistant
            },
            agentId = subMember.id,
            agentName = name,
            labels = labels,
            extraSystemPrompt = buildSubSystemPrompt(settings, group, subAssistant),
            enableTools = true,
            directive = UIMessage(
                role = MessageRole.USER,
                parts = listOf(UIMessagePart.Text(directiveText)),
                isSynthetic = true,
            ),
            startNodeCount = startNodeCount,
        )
        return runGroupAgentTurn(session, spec)
    }

    /**
     * 跑完一个群聊成员的一轮发言：需要审批的工具由审批 Agent 自动判断放行或拒绝，然后继续，
     * 直到这一轮真正结束（不再等待审批）。
     */
    private suspend fun runGroupAgentTurn(
        session: ConversationSession,
        spec: GroupAgentSpec,
    ): TurnResult {
        setGroupAgentRunning(session.id, spec.agentId, true)
        try {
            var directive = spec.directive
            while (true) {
                val result = runTurn(session, groupTurn = spec.copy(directive = directive))
                if (result !is TurnResult.Finished) return result
                val reason = result.reason
                if (reason !is AgentFinishReason.AwaitingApproval) return result
                val group = session.state.value.group
                if (group?.approver == null) return result
                autoApprovePendingTools(session, spec, group)
                directive = null
            }
        } finally {
            setGroupAgentRunning(session.id, spec.agentId, false)
        }
    }

    /** 当前正在跑的群聊成员（会话 -> 成员 id 集合），群聊管理页据此显示暂停按钮 */
    private val _runningGroupAgents = MutableStateFlow<Map<Uuid, Map<Uuid, Int>>>(emptyMap())

    fun getRunningGroupAgentsFlow(conversationId: Uuid): Flow<Set<Uuid>> =
        _runningGroupAgents.map { map ->
            map[conversationId].orEmpty().filterValues { it > 0 }.keys
        }

    private fun setGroupAgentRunning(conversationId: Uuid, agentId: Uuid, running: Boolean) {
        _runningGroupAgents.update { map ->
            val current = map[conversationId].orEmpty()
            val count = (current[agentId] ?: 0) + if (running) 1 else -1
            val next = if (count <= 0) current - agentId else current + (agentId to count)
            if (next.isEmpty()) map - conversationId else map + (conversationId to next)
        }
    }

    // 正在跑的子 Agent 任务（会话 -> 成员 -> Job），暂停单个子 Agent 时只取消它自己的任务
    private val runningGroupTaskJobs = mutableMapOf<Uuid, MutableMap<Uuid, MutableList<Job>>>()

    private fun registerGroupTaskJob(conversationId: Uuid, agentId: Uuid, job: Job) {
        synchronized(runningGroupTaskJobs) {
            runningGroupTaskJobs.getOrPut(conversationId) { mutableMapOf() }
                .getOrPut(agentId) { mutableListOf() }
                .add(job)
        }
    }

    private fun unregisterGroupTaskJob(conversationId: Uuid, agentId: Uuid, job: Job) {
        synchronized(runningGroupTaskJobs) {
            val byAgent = runningGroupTaskJobs[conversationId] ?: return
            val list = byAgent[agentId] ?: return
            list.remove(job)
            if (list.isEmpty()) byAgent.remove(agentId)
            if (byAgent.isEmpty()) runningGroupTaskJobs.remove(conversationId)
        }
    }

    private fun cancelGroupTaskJobs(conversationId: Uuid, agentId: Uuid) {
        val jobs = synchronized(runningGroupTaskJobs) {
            runningGroupTaskJobs[conversationId]?.get(agentId)?.toList()
        }.orEmpty()
        jobs.forEach { it.cancel() }
    }

    /** 让审批 Agent 逐个审批当前成员等待中的工具调用；审批 Agent 有审查 Agent 时是审查 Agent，否则是主 Agent */
    private suspend fun autoApprovePendingTools(
        session: ConversationSession,
        spec: GroupAgentSpec,
        group: GroupChat,
    ) {
        val node = session.state.value.messageNodes.firstOrNull { it.id == spec.replyNodeId }
        val pending = node?.currentMessage?.getTools()?.filter { it.isPending }.orEmpty()
        if (pending.isEmpty()) return
        val settings = settingsStore.awaitLoaded()
        val approver = group.approver?.resolveAssistant(settings) ?: spec.assistant
        val conversation = session.state.value
        val planText = conversation.group?.planMessageId
            ?.let { id -> conversation.getMessageNodeByMessageId(id)?.currentMessage?.toText() }
            .orEmpty()
        for (tool in pending) {
            val (approved, reason) = runCatching {
                requestFactory.decideToolApproval(
                    settings = settings,
                    approver = approver,
                    conversationId = session.id,
                    requesterName = spec.agentName,
                    planText = planText,
                    tool = tool,
                    systemPrompt = renderGroupPrompt(
                        settings.groupPrompts.reviewerApproval,
                        settings,
                        conversation.group ?: group,
                        approver,
                    ),
                )
            }.getOrElse { e ->
                if (e is CancellationException) throw e
                false to "审批 Agent 处理失败：${e.message.orEmpty()}"
            }
            val state = if (approved) ToolApprovalState.Approved else ToolApprovalState.Denied(reason)
            session.update { it.withToolApproval(tool.toolCallId, state) ?: it }
        }
        session.flush()
    }

    /** 群聊里一轮的回复目标：带指令时在历史末尾追加临时 user 指令并写入新节点（重新生成已有节点时历史取到该节点之前）；不带指令时接着自己那条消息继续 */
    private fun groupReplyTargetOf(conversation: Conversation, groupTurn: GroupAgentSpec): ReplyTarget {
        val directive = groupTurn.directive
        val index = conversation.messageNodes.indexOfFirst { it.id == groupTurn.replyNodeId }
        if (directive != null) {
            val history = if (index >= 0) {
                conversation.currentMessages.take(index)
            } else {
                conversation.currentMessages
            } + directive
            return ReplyTarget(history, groupTurn.replyNodeId)
        }
        val history = if (index >= 0) conversation.currentMessages.take(index + 1) else conversation.currentMessages
        return ReplyTarget(history, groupTurn.replyNodeId)
    }

    /** 群聊里用户以 @成员名 开头时，直接让这个成员回答，不经过主 Agent 规划 */
    private fun findDirectMentionMember(
        group: GroupChat,
        settings: Settings,
        parts: List<UIMessagePart>,
    ): GroupMember? {
        val text = parts.filterIsInstance<UIMessagePart.Text>().joinToString(" ") { it.text }.trimStart()
        if (!text.startsWith("@")) return null
        val name = text.removePrefix("@").takeWhile { !it.isWhitespace() }.trim()
        if (name.isEmpty()) return null
        return group.members.firstOrNull { member ->
            val displayName = member.resolveAssistant(settings)?.name?.trim().orEmpty()
            displayName.isNotEmpty() && displayName.equals(name, ignoreCase = true)
        }
    }

    /** 直接 @ 某个成员时的一轮发言：这个成员自己回答，不走主 Agent 规划 */
    private suspend fun runGroupDirectAgentTurn(
        session: ConversationSession,
        settings: Settings,
        group: GroupChat,
        member: GroupMember,
    ): TurnResult {
        val assistant = member.resolveAssistant(settings) ?: return TurnResult.Failed
        val mainAssistant = group.main?.resolveAssistant(settings) ?: assistant
        val labels = buildGroupLabels(settings, group)
        val roleLabel = when (member.role) {
            GroupRole.MAIN -> "Main Agent"
            GroupRole.REVIEWER -> "Reviewer Agent"
            GroupRole.SUB -> "Sub Agent"
        }
        val spec = GroupAgentSpec(
            assistant = assistant.followMainWorkspace(mainAssistant),
            agentId = member.id,
            agentName = groupAgentName(assistant, roleLabel),
            labels = labels,
            extraSystemPrompt = "## Group Chat\nYou are the ${roleLabel} \"${groupAgentName(assistant, roleLabel)}\" in a group chat. The user is asking you directly; reply directly.\n",
            enableTools = true,
            directive = null,
            startNodeCount = session.state.value.messageNodes.size,
        )
        val result = runGroupAgentTurn(session, spec)
        if (session.isInitialized) {
            session.update { it.withGroupChat { g -> g.copy(phase = GroupPhase.IDLE, planMessageId = null) } }
            session.flush()
        }
        _generationDoneFlow.emit(session.id)
        return result
    }

    private fun groupAgentName(assistant: Assistant, fallback: String): String =
        assistant.name.ifBlank { fallback }

    /** 成员标签：角色·名字，给模型看群聊记录时区分发言者 */
    private fun buildGroupLabels(settings: Settings, group: GroupChat): Map<Uuid, String> =
        group.members.mapNotNull { member ->
            val assistant = member.resolveAssistant(settings) ?: return@mapNotNull null
            val name = assistant.name.takeIf { it.isNotBlank() } ?: assistant.id.toString().take(8)
            val role = when (member.role) {
                GroupRole.MAIN -> "Main Agent"
                GroupRole.REVIEWER -> "Reviewer Agent"
                GroupRole.SUB -> "Sub Agent"
            }
            member.id to "$role: $name"
        }.toMap()

    private fun buildPlanSystemPrompt(settings: Settings, group: GroupChat, main: Assistant): String {
        val template = if (group.hasSubs) settings.groupPrompts.mainPlan else settings.groupPrompts.mainPlanSolo
        return renderGroupPrompt(template, settings, group, main)
    }

    private fun buildReviewSystemPrompt(settings: Settings, group: GroupChat, reviewer: Assistant): String =
        renderGroupPrompt(settings.groupPrompts.reviewerReview, settings, group, reviewer)

    private fun buildCheckSystemPrompt(settings: Settings, group: GroupChat, main: Assistant): String =
        renderGroupPrompt(settings.groupPrompts.mainCheck, settings, group, main)

    private fun buildSubSystemPrompt(settings: Settings, group: GroupChat, sub: Assistant): String =
        renderGroupPrompt(settings.groupPrompts.subWork, settings, group, sub)

    private fun buildSummarySystemPrompt(settings: Settings, group: GroupChat, main: Assistant): String =
        renderGroupPrompt(settings.groupPrompts.mainSummary, settings, group, main)

    private fun buildMainWorkSystemPrompt(settings: Settings, group: GroupChat, main: Assistant): String =
        renderGroupPrompt(settings.groupPrompts.mainWork, settings, group, main)

    // 群聊里工作区默认跟随主 Agent
    private fun Assistant.followMainWorkspace(main: Assistant): Assistant =
        if (workspaceId == null) copy(workspaceId = main.workspaceId) else this

    // 中途落库只是多一层保险，失败了不影响这一轮继续，结束时还会再存一次
    private suspend fun saveTurnCheckpoint(session: ConversationSession) {
        try {
            session.flush()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to save turn checkpoint for ${session.id}", e)
        }
    }

    // 模型不支持工具调用时，搜索和 MCP 工具都不会生效，提醒一下
    private fun warnIfToolsUnavailable(turn: ChatTurnContext, conversationId: Uuid) {
        if (ModelAbility.TOOL in turn.model.abilities) return
        if (shouldUseExternalWebSearch(turn.assistant, turn.model) ||
            mcpManager.getAllAvailableTools(turn.assistant).isNotEmpty()
        ) {
            addError(
                IllegalStateException(context.getString(R.string.tools_warning)),
                conversationId,
                title = context.getString(R.string.error_title_tool_unavailable)
            )
        }
    }

    private fun logRetry(attempt: RetryAttempt) {
        Log.w(
            TAG,
            "Provider request failed, retrying in ${attempt.delay} (${attempt.retry}/${attempt.maxRetries})",
            attempt.cause,
        )
    }

    private fun retryStatus(attempt: RetryAttempt): String {
        val cause = attempt.cause
        val reason = when {
            cause.isAdmissionTimeout() -> R.string.chat_generation_provider_busy
            cause is UnknownHostException -> R.string.chat_generation_network_unknown_host
            cause is SocketTimeoutException -> R.string.chat_generation_network_timeout
            cause is ConnectException || cause is NoRouteToHostException -> R.string.chat_generation_network_unreachable
            else -> R.string.chat_generation_network_disconnected
        }
        return context.getString(
            R.string.chat_generation_network_retrying,
            context.getString(reason),
            attempt.retry,
            attempt.maxRetries,
        )
    }

    private suspend fun finishInterruptedPendingTools(session: ConversationSession) {
        session.tryUpdate { it.cancelInterruptedTools() }
        session.flush()
    }

    // ---- 生成标题 ----

    suspend fun generateTitle(
        conversationId: Uuid,
        force: Boolean = false
    ): Unit = withContext(Dispatchers.IO) {
        withLoadedSession<Unit>(conversationId) { session ->
            val incarnation = session.incarnation
            val conversation = session.state.value
            if (!force && conversation.title.isNotBlank()) return@withLoadedSession

            val settings = settingsStore.awaitLoaded()
            // 关掉自动生成后只跳过对话结束时的自动调用，手动重新生成照常执行
            if (!force && !settings.enableAutoTitle) return@withLoadedSession

            runCatching {
                val title = metaGenerator.generateTitle(settings, conversation)
                // 只写标题这一列：这时可能已经在生成下一轮，不能把还没生成完的内容一起落库。
                // 生成期间会话被删除的话不写入
                session.updateMetadata(
                    transform = { it.copy(title = title) },
                    persist = { conversationRepo.updateTitle(conversationId, title) },
                    expectedIncarnation = incarnation,
                )
            }.onFailure {
                it.printStackTrace()
                addError(
                    error = it,
                    conversationId = conversationId,
                    title = context.getString(R.string.error_title_generate_title),
                    solution = ChatErrorSolution.CheckFastModelSettings,
                )
            }
        }
    }

    // ---- 生成建议 ----

    private suspend fun generateSuggestion(conversationId: Uuid): Unit = withContext(Dispatchers.IO) {
        sessionManager.withSession<Unit>(conversationId) { session ->
            runCatching {
                val settings = settingsStore.awaitLoaded()
                if (!settings.enableSuggestion) return@runCatching

                // 上一轮的建议在这一轮开始时已经清掉了
                ensureInitialized(session)
                val incarnation = session.incarnation
                val suggestions = metaGenerator.generateSuggestions(settings, session.state.value)
                    ?: return@runCatching

                // 只写建议这一列，理由同标题
                session.updateMetadata(
                    transform = { it.copy(chatSuggestions = suggestions) },
                    persist = { conversationRepo.updateChatSuggestions(conversationId, suggestions) },
                    expectedIncarnation = incarnation,
                )
            }.onFailure {
                it.printStackTrace()
            }
        }
    }

    // ---- 压缩对话历史 ----

    /**
     * 开始把上一个检查点之后的消息压缩成摘要检查点，不等它完成。
     *
     * 压缩和生成一样在会话的任务槽里跑：聊天页显示压缩中，切换对话、离开页面都不影响，停止生成可以取消；
     * 失败报告到这个对话的错误里。返回失败只表示没能开始，比如正在生成。
     *
     * [keepRecentMessages] 为 0 时压缩全部消息，请求和上一轮对话前缀一致，缓存命中最好；
     * 大于 0 时最近的这些消息不参与压缩、留在检查点之后，对话已经超出模型上下文、整段发不出去时用来缩小压缩请求。
     */
    suspend fun compressConversation(
        conversationId: Uuid,
        additionalPrompt: String,
        keepRecentMessages: Int = 0,
    ): Result<Unit> = runCatching {
        withLoadedSession(conversationId) { session ->
            synchronized(session) {
                // 生成中的回复还没写完，压缩不到它，检查点也不能插到它前面。
                // 等审批时允许压缩：保留区可以把待审批的工具留在检查点之后
                check(session.getJob() == null) { context.getString(R.string.chat_page_compress_blocked_generating) }
                launchCompressionJob(
                    session = session,
                    additionalPrompt = additionalPrompt,
                    keepRecentMessages = keepRecentMessages,
                    clearSuggestions = true,
                ) { result ->
                    // 停止生成取消的不算失败，addError 会忽略
                    result.onFailure { e ->
                        addError(e, session.id, title = context.getString(R.string.error_title_compress_conversation))
                    }
                }
            }
        }
    }

    /**
     * 回复结束后上下文占用达到设置的比例时开一个任务自动压缩，返回这个任务；不需要压缩时返回 null。
     * 上一轮失败或被停止时队列是暂停的，这时不压缩，等用户恢复队列、下一轮结束后再看。
     */
    private fun launchAutoCompressIfNeeded(session: ConversationSession): Job? {
        synchronized(session) {
            val settings = settingsStore.settingsFlow.value
            if (!settings.enableAutoCompress || !session.isInitialized) return null
            if (!session.canStartNextTurn || session.inbox.state.value.paused) return null
            val conversation = session.state.value
            // 群聊的多智能体消息不参与自动压缩
            if (conversation.group != null) return null
            val reply = conversation.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT } ?: return null
            if (reply.id == session.autoCompressedReplyId) return null
            // 已经压缩过的话检查点在回复之后，这里取到的是 null
            val model = settings.getChatModelOf(conversation) ?: return null
            if (!reachesAutoCompressThreshold(model, conversation.lastContextTokens())) return null

            session.autoCompressedReplyId = reply.id
            return launchCompressionJob(
                session = session,
                additionalPrompt = "",
                keepRecentMessages = 0,
                // 建议是这一轮刚生成的，自动压缩不清掉
                clearSuggestions = false,
            ) { result ->
                result.onFailure { e ->
                    Log.w(TAG, "Auto compression failed", e)
                    // 这一轮的回复已经完成，压缩失败不暂停队列；取消时 addError 会忽略
                    addError(e, session.id, title = context.getString(R.string.error_title_auto_compress))
                }
            }
        }
    }

    /**
     * 开一个压缩任务占住任务槽，调用方须持有会话锁并确认槽是空的。
     *
     * 和生成共用任务槽：期间界面显示加载中，新消息照常排队、压缩完再发，停止生成能取消它，
     * 重新生成会取消它，审批会排在它后面。[onResult] 恰好调用一次，取消时收到 CancellationException。
     * 失败只交给 [onResult]，任务本身正常结束，免得被当成生成失败暂停收件箱。
     */
    private fun launchCompressionJob(
        session: ConversationSession,
        additionalPrompt: String,
        keepRecentMessages: Int,
        clearSuggestions: Boolean,
        onResult: (Result<Unit>) -> Unit,
    ): Job {
        // 成功回调之后、任务结束之前被取消的话完成回调还会再报一次取消，只认第一次
        val delivered = AtomicBoolean(false)
        val deliver = { result: Result<Unit> -> if (delivered.compareAndSet(false, true)) onResult(result) }
        val job = launchGenerationJob(conversationId = session.id, activity = SessionActivity.Compressing) {
            session.processingStatus.value = context.getString(R.string.chat_page_compressing)
            try {
                insertCompressionCheckpoint(session, additionalPrompt, keepRecentMessages, clearSuggestions)
                deliver(Result.success(Unit))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                deliver(Result.failure(e))
            } finally {
                session.processingStatus.value = null
            }
        }
        // 包括任务还没进入函数体就被取消的情况
        job.invokeOnCompletion { cause -> if (cause != null) deliver(Result.failure(cause)) }
        session.setJob(job, activity = SessionActivity.Compressing)
        return job
    }

    private fun reachesAutoCompressThreshold(model: Model, contextTokens: Int?): Boolean {
        val settings = settingsStore.settingsFlow.value
        if (!settings.enableAutoCompress || contextTokens == null || model.contextLength <= 0) return false
        return contextTokens >= model.contextLength * settings.autoCompressThreshold
    }

    /**
     * 一轮回复的中途压缩上下文：这时回复里的工具都已经执行完，把到它为止的全部消息压成检查点。
     * 在生成任务里直接做，任务槽和前台服务一直占着，停止生成同样能取消。
     *
     * @return 是否压缩成功；失败时报告错误，这一轮照常继续
     */
    private suspend fun compressMidTurn(session: ConversationSession): Boolean {
        val reply = session.state.value.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
        session.autoCompressedReplyId = reply?.id
        // 压缩前把已经生成的内容存下来
        session.finishGeneration()
        session.setActivity(SessionActivity.Compressing)
        session.processingStatus.value = context.getString(R.string.chat_page_compressing)
        return try {
            insertCompressionCheckpoint(
                session = session,
                additionalPrompt = "",
                keepRecentMessages = 0,
                clearSuggestions = false,
                midTurn = true,
            )
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Mid-turn compression failed", e)
            addError(e, session.id, title = context.getString(R.string.error_title_auto_compress))
            false
        } finally {
            session.processingStatus.value = null
            // 被取消时任务槽可能已经换成别的任务，不能改它的状态
            if (currentCoroutineContext().isActive) session.setActivity(SessionActivity.Generating)
        }
    }

    /**
     * 把上一个检查点之后、最近 [keepRecentMessages] 条之前的消息压缩成摘要检查点。
     * 只在占着任务槽的任务里调用：期间别的生成开始时会先取消它，提交时不用再检查是否在生成。
     */
    private suspend fun insertCompressionCheckpoint(
        session: ConversationSession,
        additionalPrompt: String,
        keepRecentMessages: Int,
        clearSuggestions: Boolean,
        midTurn: Boolean = false,
    ) {
        val conversation = session.state.value
        val nodes = conversation.messageNodes
        val checkpointIndex = nodes.indexOfLast { it.currentMessage.isContextCheckpoint }
        // 压缩范围是 (checkpointIndex, endIndex)，之后的节点原样保留
        val endIndex = nodes.size - keepRecentMessages.coerceAtLeast(0)
        // 上一个检查点之后没有可压缩的消息
        if (endIndex <= checkpointIndex + 1) {
            throw IllegalStateException(
                context.getString(
                    if (keepRecentMessages > 0) {
                        R.string.chat_page_compress_not_enough_messages
                    } else {
                        R.string.chat_page_compress_nothing_to_compress
                    }
                )
            )
        }
        // 未完成的工具调用没有结果，请求会被服务端拒绝；压到检查点之前也再不会执行。
        // 保留区里的不发给压缩请求，压缩后照常留在检查点之后，不用检查
        check(nodes.subList(checkpointIndex + 1, endIndex).none { node ->
            node.currentMessage.getTools().any { it.isPending || it.canResumeExecution }
        }) { context.getString(R.string.chat_page_compress_handle_pending_tools) }

        // 必须和对话用同一个模型、同一套请求组装，才能命中提示词缓存
        val turn = requestFactory.createContext(settingsStore.awaitLoaded(), conversation)
        val summary = requestFactory.generateCompressionSummary(
            turn = turn,
            messages = conversation.currentMessages.take(endIndex),
            compressPrompt = buildCompressPrompt(
                additionalPrompt = additionalPrompt,
                locale = Locale.getDefault().displayName,
                midTurn = midTurn,
            ),
        )

        // 原消息原样保留，摘要插在压缩范围的最后一条消息之后。摘要生成期间对话可能已变化，
        // 因此按节点定位插入到最新状态。
        session.update { latest ->
            val updated = latest.insertContextCheckpoint(
                afterNodeId = nodes[endIndex - 1].id,
                summary = summary,
            ) ?: throw IllegalStateException(
                context.getString(R.string.chat_page_compress_conversation_changed)
            )
            if (clearSuggestions) updated.copy(chatSuggestions = emptyList()) else updated
        }
        session.flush()
    }

    // ---- 聊天页配置 ----

    /**
     * 聊天页对助手的修改：会话持有的字段只改当前会话，其余写回助手设置。
     *
     * @param update 接收会话视角下的助手，返回修改后的助手
     */
    suspend fun updateChatAssistant(conversationId: Uuid, update: (Assistant) -> Assistant) {
        withLoadedSession(conversationId) { session ->
            val settings = settingsStore.awaitLoaded()
            val conversation = session.state.value
            val stored = settings.getStoredAssistantOf(conversation)
            val updated = update(settings.getAssistantOf(conversation))
            val assistant = updated.withoutConversationFields(conversation, stored)
            session.updateMetadata(
                transform = { it.withAssistantUpdate(updated, settings) },
                persist = conversationRepo::updateConversationConfig,
            )
            if (assistant != stored) {
                settingsStore.update { latest ->
                    latest.copy(assistants = latest.assistants.map { if (it.id == assistant.id) assistant else it })
                }
            }
        }
    }

    /**
     * 切换搜索方式，传 null 的一项保持不变。
     * 模型内置搜索在会话开始前是模型自身的开关，开始后固定在会话上。
     */
    suspend fun updateChatSearch(
        conversationId: Uuid,
        enableWebSearch: Boolean? = null,
        builtInSearch: Boolean? = null,
    ) {
        withLoadedSession(conversationId) { session ->
            val conversation = session.state.value
            if (conversation.config != null) {
                session.updateMetadata(
                    transform = {
                        it.copy(
                            config = it.config?.let { config ->
                                config.copy(
                                    enableWebSearch = enableWebSearch ?: config.enableWebSearch,
                                    builtInSearch = builtInSearch ?: config.builtInSearch,
                                )
                            }
                        )
                    },
                    persist = conversationRepo::updateConversationConfig,
                )
                return@withLoadedSession
            }
            settingsStore.update { settings ->
                val assistant = settings.getAssistantOf(conversation)
                val model = settings.getChatModelOf(conversation)
                settings.copy(
                    assistants = if (enableWebSearch == null) {
                        settings.assistants
                    } else {
                        settings.assistants.map {
                            if (it.id == assistant.id) it.copy(enableWebSearch = enableWebSearch) else it
                        }
                    },
                    providers = if (builtInSearch == null || model == null) {
                        settings.providers
                    } else {
                        settings.providers.map { provider ->
                            provider.editModel(
                                model.copy(
                                    tools = if (builtInSearch) {
                                        model.tools + BuiltInTools.Search
                                    } else {
                                        model.tools - BuiltInTools.Search
                                    }
                                )
                            )
                        }
                    },
                )
            }
        }
    }

    // 工作目录和配置一起按列落库；还没落过库的新会话先留在内存里，发出第一条消息时一起写入
    suspend fun updateWorkspaceCwd(conversationId: Uuid, workspaceCwd: String?) {
        withLoadedSession(conversationId) { session ->
            session.updateMetadata(
                transform = { it.copy(workspaceCwd = workspaceCwd) },
                persist = conversationRepo::updateConversationConfig,
            )
        }
    }

    suspend fun updateConversationSystemPrompt(conversationId: Uuid, systemPrompt: String?) {
        updateColumn(
            conversationId = conversationId,
            transform = { it.copy(customSystemPrompt = systemPrompt) },
            persist = { conversationRepo.updateCustomSystemPrompt(conversationId, systemPrompt) },
        )
    }

    suspend fun updateTitle(conversationId: Uuid, title: String) {
        updateColumn(
            conversationId = conversationId,
            transform = { it.copy(title = title) },
            persist = { conversationRepo.updateTitle(conversationId, title) },
        )
    }

    /**
     * 用户在聊天页改的单列字段：已落库的会话只写这一列，生成中也不会顺带写入还没生成完的回复；
     * 还没落过库的新会话整份落库，留下记录（没有内容的新会话仍然不写）。
     */
    private suspend fun updateColumn(
        conversationId: Uuid,
        transform: (Conversation) -> Conversation,
        persist: suspend () -> Unit,
    ) {
        withLoadedSession(conversationId) { session ->
            session.updateMetadata(transform, persist = { persist() })
            if (!session.existsInDatabase) session.flush()
        }
    }

    // ---- 会话元数据 ----

    private suspend fun updateConversationMetadata(
        conversationId: Uuid,
        transform: (Conversation) -> Conversation,
        persist: suspend (Conversation) -> Unit,
    ) {
        withLoadedSession(conversationId, createIfMissing = false) { session ->
            session.updateMetadata(transform, persist)
        }
    }

    suspend fun toggleConversationPinned(conversationId: Uuid) {
        updateConversationMetadata(
            conversationId = conversationId,
            transform = { it.copy(isPinned = !it.isPinned) },
            persist = { conversationRepo.updatePinStatus(conversationId, it.isPinned) },
        )
    }

    suspend fun moveConversationToAssistant(conversationId: Uuid, assistantId: Uuid) {
        updateConversationMetadata(
            conversationId = conversationId,
            // 文件夹属于助手，移动后清除原助手的文件夹归属。
            transform = { it.copy(assistantId = assistantId, folderId = null) },
            persist = { conversationRepo.updateConversationAssistant(conversationId, it.assistantId) },
        )
    }

    /**
     * 移动会话到文件夹（folderId 为 null 表示移出到未归类）。
     * 有 session 的会话先改内存，免得之后整份落库时写回旧的文件夹；没有的只改这一列，不必加载整个会话。
     */
    suspend fun moveConversationToFolder(conversationId: Uuid, folderId: Uuid?) {
        if (sessionManager.get(conversationId) == null) {
            conversationRepo.updateConversationFolderId(conversationId, folderId)
            // 写库期间页面可能刚好打开了这个会话，加载时读到的可能是旧值，再同步一次内存
            if (sessionManager.get(conversationId) == null) return
        }
        updateConversationMetadata(
            conversationId = conversationId,
            transform = { it.copy(folderId = folderId) },
            persist = { conversationRepo.updateConversationFolderId(conversationId, folderId) },
        )
    }

    /**
     * 还没开始的新会话跟随抽屉里选中的文件夹，首次落库时归入；已经落库的会话不受影响，移动走 [moveConversationToFolder]。
     */
    suspend fun updateDraftConversationFolder(conversationId: Uuid, folderId: Uuid?) {
        val folder = folderId?.let { folderRepository.getFolderById(it) }
        withLoadedSession(conversationId) { session ->
            session.updateDraft { latest ->
                // 文件夹属于助手：已被删除或不属于会话的助手时不归入
                val target = folder?.takeIf { it.assistantId == latest.assistantId }?.id
                if (latest.folderId == target) latest else latest.copy(folderId = target)
            }
        }
    }

    /**
     * 文件夹内是否存在正在生成回复的会话。
     * 仅活跃 session 可能在生成；内存态 folderId 为权威（移动会先同步内存态）。
     */
    fun hasGeneratingConversationInFolder(folderId: Uuid): Boolean {
        return sessionManager.snapshot().any { it.isGenerating && it.state.value.folderId == folderId }
    }

    /**
     * 删除文件夹（folder_id 归属会被清空，会话本身保留）。
     * 已加载的会话先改内存再删库，之后落库不会写回已删除的文件夹。
     */
    suspend fun deleteFolder(folderId: Uuid) {
        sessionManager.snapshot()
            .filter { it.isInitialized && it.state.value.folderId == folderId }
            .forEach { session ->
                // 这一列由下面删文件夹时统一清空，这里只改内存，不让会话因此变成有未落库的修改
                session.updateMetadata(
                    transform = { if (it.folderId == folderId) it.copy(folderId = null) else it },
                    persist = {},
                )
            }
        folderRepository.deleteFolder(folderId)
    }

    // ---- 删除会话 ----

    /**
     * 删除会话：停掉生成后在会话的写锁内删库，内存换成一个还没落过库的新会话。
     * 还停在这个会话上的页面看到的是空会话，之后再发消息会新建记录，不会写回已删除的那条。
     */
    suspend fun deleteConversation(conversationId: Uuid) {
        val session = sessionManager.getOrCreate(conversationId)
        discardQueuedMessages(session)
        session.replace(newConversation(conversationId), existsInDatabase = false) { previous ->
            conversationRepo.getConversationById(conversationId)?.let { conversationRepo.deleteConversation(it) }
            // 数据库那份不知道只在内存里出现过的附件
            previous?.let { filesManager.deleteChatFiles(it.files) }
        }
        sessionManager.removeIfIdle(session)
        draftStore.discard(conversationId)
        _conversationDeletedFlow.emit(conversationId)
        // 后台命令随会话一起终止, 撤销删除也不会恢复; 终止要等宽限期, 不阻塞删除
        appScope.launch { backgroundShellManager.killConversation(conversationId) }
    }

    suspend fun deleteConversationsOfAssistant(assistantId: Uuid) {
        val persisted = conversationRepo.getConversationsOfAssistant(assistantId).first().map { it.id }
        val loaded = sessionManager.snapshot()
            .filter { it.isInitialized && it.state.value.assistantId == assistantId }
            .map { it.id }
        (persisted + loaded).distinct().forEach { deleteConversation(it) }
    }

    private fun discardQueuedMessages(session: ConversationSession) {
        session.inbox.pause()
        session.inbox.state.value.messages.forEach { queued ->
            (session.inbox.remove(queued.id) as? QueuedMessage)?.let(::cleanupQueuedAttachments)
        }
        session.inbox.takeNotices()
    }

    // ---- 翻译消息 ----

    fun translateMessage(
        conversationId: Uuid,
        message: UIMessage,
        targetLanguage: Locale
    ) {
        appScope.launch(Dispatchers.IO) {
            sessionManager.withSession<Unit>(conversationId) { session ->
                try {
                    ensureInitialized(session)
                    val settings = settingsStore.awaitLoaded()

                    val messageText = message.parts.filterIsInstance<UIMessagePart.Text>()
                        .joinToString("\n\n") { it.text }
                        .trim()

                    if (messageText.isBlank()) return@withSession

                    val loadingText = context.getString(R.string.translating)
                    session.update { it.withTranslation(message.id, loadingText) }

                    translationHandler.translateText(
                        settings = settings,
                        sourceText = messageText,
                        targetLanguage = targetLanguage
                    ) { translatedText ->
                        session.update { it.withTranslation(message.id, translatedText) }
                    }.collect()

                    session.flush()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (session.isInitialized) session.update { it.withTranslation(message.id, null) }
                    addError(e, conversationId, title = context.getString(R.string.error_title_translate_message))
                }
            }
        }
    }

    suspend fun clearTranslationField(conversationId: Uuid, messageId: Uuid) {
        mutate(conversationId) { it.withTranslation(messageId, null) }
    }

    // ---- 消息操作 ----

    suspend fun editMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>
    ) {
        if (parts.isEmptyInputMessage()) return
        val settings = settingsStore.awaitLoaded()

        mutate(conversationId) { conversation ->
            conversation.editMessage(messageId, parts.replaceUserRegexes(settings.getStoredAssistantOf(conversation)))
        }
    }

    suspend fun forkConversationAtMessage(
        conversationId: Uuid,
        messageId: Uuid
    ): Conversation {
        val source = withLoadedSession(conversationId) { it.state.value }
        val existingTitles = conversationRepo.getTitlesOfAssistant(source.assistantId)
        val fork = source.fork(messageId, existingTitles, copyFile = ::copyChatFile)
            ?: throw NotFoundException("Message not found")
        // 新会话直接落库，打开时再从数据库加载
        val forkConversation = conversationStore.prepareWrite()(fork)
        conversationRepo.insertConversation(forkConversation)
        memoryConsolidationScheduler.onConversationForked(forkConversation)
        return forkConversation
    }

    private fun copyChatFile(url: String): String =
        filesManager.createChatFilesByContents(listOf(url.toUri())).firstOrNull()?.toString() ?: url

    suspend fun selectMessageNode(
        conversationId: Uuid,
        nodeId: Uuid,
        selectIndex: Int
    ) {
        mutate(conversationId) { conversation ->
            val targetNode = conversation.messageNodes.firstOrNull { it.id == nodeId }
                ?: throw NotFoundException("Message node not found")
            if (selectIndex !in targetNode.messages.indices) {
                throw BadRequestException("Invalid selectIndex")
            }
            if (targetNode.selectIndex == selectIndex) return@mutate conversation
            conversation.selectBranch(nodeId, selectIndex)
        }
    }

    // 收藏记录在单独的表里，节点上的标记只用于显示，不需要落库
    suspend fun setNodeFavorite(conversationId: Uuid, nodeId: Uuid, favorite: Boolean) {
        val session = sessionManager.get(conversationId)?.takeIf { it.isInitialized } ?: return
        session.updateMetadata(transform = { it.withNodeFavorite(nodeId, favorite) }, persist = {})
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        messageId: Uuid,
        failIfMissing: Boolean = true,
    ) {
        mutate(conversationId) { conversation ->
            conversation.deleteMessage(messageId)
                ?: if (failIfMissing) throw NotFoundException("Message not found") else conversation
        }
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        message: UIMessage,
    ) {
        deleteMessage(conversationId, message.id, failIfMissing = false)
    }

    // 不清理会话缓存
    suspend fun stopGeneration(conversationId: Uuid) {
        val session = sessionManager.get(conversationId) ?: return
        val jobs = synchronized(session) {
            session.inbox.pause()
            session.cancelJobs()
        }
        if (jobs.isEmpty()) return
        jobs.forEach { it.join() }
        if (session.isInitialized) finishInterruptedPendingTools(session)
    }
}

// 一批工具按顺序执行，最后一个有了结果就是都执行完了；模型开始回复后末尾是新内容，不再成立
private fun UIMessage.endsWithExecutedTool(): Boolean =
    (parts.lastOrNull() as? UIMessagePart.Tool)?.isExecuted == true
