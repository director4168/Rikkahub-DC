/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.data.ai

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import me.rerere.ai.agent.AgentHooks
import me.rerere.ai.agent.AgentRequest
import me.rerere.ai.agent.RetryPolicy
import me.rerere.ai.agent.StepRequest
import me.rerere.ai.agent.expandNotices
import me.rerere.ai.agent.withRetry
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.limitContext
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.ai.prompts.buildMemoryPrompt
import com.re.rikkahub.DCarter.data.ai.tools.ChatToolFactory
import com.re.rikkahub.DCarter.data.ai.tools.local.ASK_USER_TOOL_NAME
import com.re.rikkahub.DCarter.data.ai.transformers.Base64ImageToLocalFileTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.DocumentAsPromptTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.InputMessageTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.OcrTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.OutputMessageTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.PlaceholderTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.PromptInjectionTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.RegexOutputTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.TemplateTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.ThinkTagTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.TimeReminderTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.WorkspaceReminderTransformer
import com.re.rikkahub.DCarter.data.ai.transformers.onGenerationFinish
import com.re.rikkahub.DCarter.data.ai.transformers.transformThinkTags
import com.re.rikkahub.DCarter.data.ai.transformers.transforms
import com.re.rikkahub.DCarter.data.ai.transformers.visualTransforms
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.datastore.findModelById
import com.re.rikkahub.DCarter.data.datastore.findProvider
import com.re.rikkahub.DCarter.data.model.Assistant
import com.re.rikkahub.DCarter.data.model.Conversation
import com.re.rikkahub.DCarter.data.model.MemoryFile
import com.re.rikkahub.DCarter.data.model.getAssistantOf
import com.re.rikkahub.DCarter.data.model.getChatModelOf
import com.re.rikkahub.DCarter.data.repository.MemoryRepository
import com.re.rikkahub.DCarter.data.repository.WorkspaceRepository
import com.re.rikkahub.DCarter.data.repository.memoryId
import kotlin.time.Clock
import kotlin.uuid.Uuid

private const val TAG = "ChatRequestFactory"

/**
 * 一轮对话的请求上下文，按会话固定的配置解析一次。
 *
 * 正常对话和压缩用同一份上下文组装请求，系统提示词、工具定义、参数和 sessionId 都相同，
 * 压缩请求的前缀才能和上一轮对话一致，命中提示词缓存。
 */
class ChatTurnContext(
    val settings: Settings,
    val assistant: Assistant,
    val model: Model,
    val providerSetting: ProviderSetting,
    val conversationId: Uuid,
    val conversationSystemPrompt: String?,
    val workspaceCwd: String?,
    val memories: List<MemoryFile>,
    val tools: List<Tool>,
    // 群聊请求的额外信息，普通对话为空
    val group: GroupTurnInfo? = null,
    // 最多请求模型的次数，群聊里主 Agent 用 assign_task 时设小一点，避免工具执行完又反复重新规划
    val maxSteps: Int = 256,
)

/** 群聊请求的额外信息：当前发言的成员、成员标签和角色提示词 */
class GroupTurnInfo(
    val agentId: Uuid,
    val labels: Map<Uuid, String>,
    val extraSystemPrompt: String,
)

/** 把会话变成发给模型的请求：系统提示词、上下文裁剪、输入输出转换都在这里 */
class ChatRequestFactory(
    private val context: Context,
    private val providerManager: ProviderManager,
    private val usageRecorder: UsageRecorder,
    private val chatToolFactory: ChatToolFactory,
    private val memoryRepository: MemoryRepository,
    templateTransformer: TemplateTransformer,
    workspaceRepository: WorkspaceRepository,
) {
    private val inputTransformers: List<InputMessageTransformer> = listOf(
        TimeReminderTransformer,
        PromptInjectionTransformer,
        PlaceholderTransformer,
        DocumentAsPromptTransformer,
        OcrTransformer,
        templateTransformer,
        WorkspaceReminderTransformer(workspaceRepository),
    )

    private val outputTransformers: List<OutputMessageTransformer> = listOf(
        ThinkTagTransformer,
        Base64ImageToLocalFileTransformer,
        RegexOutputTransformer,
    )

    /** 解析本轮的助手、模型、记忆和工具；MCP 服务名不合法时抛出 InvalidMcpServerNamesException */
    suspend fun createContext(settings: Settings, conversation: Conversation): ChatTurnContext {
        // 模型、思考级别、搜索、工具等以会话上固定的配置为准
        val assistant = settings.getAssistantOf(conversation)
        val model = settings.getChatModelOf(conversation)
            ?: throw IllegalStateException("No chat model selected")
        val provider = model.findProvider(settings.providers) ?: error("Provider not found")
        return ChatTurnContext(
            settings = settings,
            assistant = assistant,
            model = model,
            providerSetting = provider,
            conversationId = conversation.id,
            conversationSystemPrompt = conversation.customSystemPrompt,
            workspaceCwd = conversation.workspaceCwd,
            memories = if (assistant.enableMemory) memoryRepository.getFiles(assistant.memoryId) else emptyList(),
            tools = chatToolFactory.createTools(
                settings = settings,
                assistant = assistant,
                model = model,
                conversationId = conversation.id,
                workspaceCwd = conversation.workspaceCwd,
            ),
        )
    }

    /**
     * 群聊成员的一轮请求上下文：按成员助手自己的模型、提示词和工具组装，不受会话上固定的配置影响。
     * [enableTools] 为 false 时不提供工具（主 Agent 制定规划、汇总时只输出文字）。
     */
    suspend fun createGroupContext(
        settings: Settings,
        conversation: Conversation,
        assistant: Assistant,
        group: GroupTurnInfo,
        enableTools: Boolean,
        toolsOverride: List<Tool>? = null,
        maxSteps: Int = 256,
    ): ChatTurnContext {
        val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId)
            ?: throw IllegalStateException("No chat model selected")
        val provider = model.findProvider(settings.providers) ?: error("Provider not found")
        val tools = when {
            toolsOverride != null -> toolsOverride
            enableTools -> chatToolFactory.createTools(
                settings = settings,
                assistant = assistant,
                model = model,
                conversationId = conversation.id,
                workspaceCwd = conversation.workspaceCwd,
            ).filter { it.name != ASK_USER_TOOL_NAME }
            else -> emptyList()
        }
        // 这一轮没有工作区工具（规划/审查/检查/汇总等受限轮次）时清掉 workspaceId，
        // 避免 WorkspaceReminderTransformer 注入 workspace_* 工具说明让模型尝试调用不存在的工具
        val hasWorkspaceTools = tools.any { it.name.startsWith("workspace_") }
        val turnAssistant = if (hasWorkspaceTools) assistant else assistant.copy(workspaceId = null)
        return ChatTurnContext(
            settings = settings,
            assistant = turnAssistant,
            model = model,
            providerSetting = provider,
            conversationId = conversation.id,
            conversationSystemPrompt = null,
            workspaceCwd = conversation.workspaceCwd,
            memories = if (assistant.enableMemory) memoryRepository.getFiles(assistant.memoryId) else emptyList(),
            tools = tools,
            group = group,
            maxSteps = maxSteps,
        )
    }

    /**
     * 群聊里审批 Agent 判断一个需要审批的工具调用是否放行，返回是否批准和理由。
     *
     * 审批 Agent 用自己的助手配置的模型，只带工作规划、调用方和工具调用本身，不需要完整对话。
     */
    suspend fun decideToolApproval(
        settings: Settings,
        approver: Assistant,
        conversationId: Uuid,
        requesterName: String,
        planText: String,
        tool: UIMessagePart.Tool,
        systemPrompt: String = TOOL_APPROVAL_SYSTEM_PROMPT,
    ): Pair<Boolean, String> {
        val model = settings.findModelById(approver.chatModelId ?: settings.chatModelId)
            ?: return false to "审批 Agent 没有可用的模型"
        val provider = model.findProvider(settings.providers)
            ?: return false to "审批 Agent 的提供商不存在"
        val userPrompt = buildString {
            appendLine("Work plan:")
            appendLine(planText.ifBlank { "(none)" }.take(4000))
            appendLine()
            appendLine("Requesting member: $requesterName")
            appendLine("Tool name: ${tool.toolName}")
            appendLine("Arguments: ${tool.input.take(4000)}")
            appendLine()
            appendLine("Decide whether this tool call may run. Reply with one line only: APPROVE or DENY:reason")
        }
        val result = withRetry(
            policy = settings.retryPolicy(),
            onRetry = { Log.w(TAG, "Approval request failed, retrying in ${it.delay}", it.cause) },
        ) {
            usageRecorder.wrap(
                providerManager.getProviderByType(provider),
                UsageTag(UsageSource.APPROVAL, approver.id, conversationId),
            ).generateText(
                providerSetting = provider,
                messages = listOf(
                    UIMessage.system(systemPrompt),
                    UIMessage.user(userPrompt),
                ),
                params = backgroundTextGenerationParams(model, conversationId),
            )
        }
        return parseToolApprovalDecision(result.message.toText())
    }

    /**
     * 本轮交给 runAgent 的请求和钩子。[messages] 的最后一条是助手消息时从它继续，否则新建一条助手消息。
     * [processingStatus] 用来显示 OCR 这类输入转换的进度；[takePendingParts] 取出要在请求模型前写进助手消息的通知。
     * [pauseAfterTools] 在一批工具执行完之后调用，返回 true 时这次运行以 Paused 结束。
     */
    fun createAgent(
        turn: ChatTurnContext,
        messages: List<UIMessage>,
        processingStatus: MutableStateFlow<String?>,
        takePendingParts: suspend () -> List<UIMessagePart> = { emptyList() },
        pauseAfterTools: (UIMessage) -> Boolean = { false },
    ): Pair<AgentRequest, AgentHooks> {
        val request = AgentRequest(
            provider = usageRecorder.wrap(
                providerManager.getProviderByType(turn.providerSetting),
                UsageTag(UsageSource.CHAT, turn.assistant.id, turn.conversationId),
            ),
            providerSetting = turn.providerSetting,
            messages = messages,
            tools = turn.tools,
            stream = turn.assistant.streamOutput,
            maxSteps = turn.maxSteps,
            retry = turn.settings.retryPolicy(),
        )
        val hooks = object : AgentHooks {
            override suspend fun prepareStep(messages: List<UIMessage>): StepRequest {
                Log.i(TAG, "prepareStep: ${turn.model.id}")
                return buildStep(turn, messages, processingStatus)
            }

            override suspend fun previewStep(message: UIMessage, newPartsFrom: Int) =
                message.transformNewParts(newPartsFrom) {
                    it.visualTransforms(outputTransformers, context, turn.model, turn.assistant, turn.settings)
                }

            override suspend fun finishStep(message: UIMessage, newPartsFrom: Int) =
                message.transformNewParts(newPartsFrom) {
                    it.transforms(outputTransformers, context, turn.model, turn.assistant, turn.settings)
                        .visualTransforms(outputTransformers, context, turn.model, turn.assistant, turn.settings)
                        .onGenerationFinish(outputTransformers, context, turn.model, turn.assistant, turn.settings)
                }

            override suspend fun pendingParts() = takePendingParts()

            override suspend fun shouldPause(message: UIMessage) = pauseAfterTools(message)
        }
        return request to hooks
    }

    /**
     * 生成压缩摘要。
     *
     * 请求按正常对话组装（系统提示词、工具定义、参数和 sessionId 都相同），只在末尾追加压缩指令，
     * 前缀与上一轮对话一致，可以命中提示词缓存，模型也能看到工具调用和结果。
     * 工具定义必须保留：它属于请求前缀，去掉或改动 tool_choice 都会让缓存失效。
     */
    suspend fun generateCompressionSummary(
        turn: ChatTurnContext,
        messages: List<UIMessage>,
        compressPrompt: String,
    ): String {
        // 组装请求要把全部历史过一遍输入转换器，长对话要算好几秒：不能放在调用方的主线程上，
        // 这段纯计算里也检查不到取消。放进独立的协程，调用方取消时 await 立刻返回、不用等它算完；
        // 没算完的那份同时被取消，在下一个挂起点停下，最迟在发出请求之前
        val work = CoroutineScope(Dispatchers.IO).async { requestCompressionSummary(turn, messages, compressPrompt) }
        return try {
            work.await()
        } finally {
            work.cancel()
        }
    }

    private suspend fun requestCompressionSummary(
        turn: ChatTurnContext,
        messages: List<UIMessage>,
        compressPrompt: String,
    ): String {
        val (requestMessages, params) = buildStep(turn, messages)
        // 压缩指令不经过输入转换器，模板转换器会把其中的花括号当成模板语法
        val result = withRetry(
            policy = turn.settings.retryPolicy(),
            onRetry = { Log.w(TAG, "Compression request failed, retrying in ${it.delay}", it.cause) },
        ) {
            usageRecorder.wrap(
                providerManager.getProviderByType(turn.providerSetting),
                UsageTag(UsageSource.COMPRESSION, turn.assistant.id, turn.conversationId),
            ).generateText(
                providerSetting = turn.providerSetting,
                messages = requestMessages + UIMessage.user(compressPrompt),
                // 助手的输出上限是给聊天回复定的，结构化摘要写不完会被截断；max_tokens 不属于请求前缀，改了不影响缓存
                params = params.copy(maxTokens = null),
            )
        }
        val summary = result.message.compressionSummaryOrNull()
            ?: error(context.getString(R.string.chat_page_compress_tool_call_response))
        return summary.ifBlank { error("Failed to generate compressed summary") }
    }

    /** 一步请求实际发出的消息和参数；正常对话和压缩共用，二者的请求前缀必须一致才能命中提示词缓存 */
    private suspend fun buildStep(
        turn: ChatTurnContext,
        messages: List<UIMessage>,
        processingStatus: MutableStateFlow<String?> = MutableStateFlow(null),
    ): StepRequest {
        val assistant = turn.assistant
        val requestMessages = buildList {
            val system = buildString {
                val effectiveSystemPrompt =
                    if (assistant.allowConversationSystemPrompt && !turn.conversationSystemPrompt.isNullOrBlank()) {
                        turn.conversationSystemPrompt
                    } else {
                        assistant.systemPrompt
                    }
                if (effectiveSystemPrompt.isNotBlank()) {
                    append(effectiveSystemPrompt)
                }

                // 群聊角色说明
                val groupPrompt = turn.group?.extraSystemPrompt
                if (!groupPrompt.isNullOrBlank()) {
                    if (isNotEmpty()) appendLine()
                    append(groupPrompt)
                }

                // 记忆
                if (assistant.enableMemory) {
                    appendLine()
                    append(buildMemoryPrompt(turn.memories))
                }
                // 工具prompt
                turn.tools.forEach { tool ->
                    appendLine()
                    append(tool.systemPrompt(turn.model, messages))
                }
            }
            if (system.isNotBlank()) {
                add(UIMessage.system(prompt = system).copy(isSynthetic = true))
            }
            val history = if (turn.group != null) {
                messages.buildGroupHistory(turn.group.agentId, turn.group.labels)
            } else {
                messages
            }
            addAll(history.limitContext(assistant.contextMessageLimit).withContinuationHint())
        }.transforms(
            transformers = inputTransformers,
            context = context,
            model = turn.model,
            assistant = assistant,
            settings = turn.settings,
            processingStatus = processingStatus,
            workspaceCwd = turn.workspaceCwd,
        ).expandNotices()
        val params = TextGenerationParams(
            model = turn.model,
            temperature = assistant.temperature,
            topP = assistant.topP,
            maxTokens = assistant.maxTokens,
            tools = turn.tools,
            reasoningLevel = assistant.reasoningLevel,
            customHeaders = buildList {
                addAll(assistant.customHeaders)
                addAll(turn.model.customHeaders)
            },
            customBody = buildList {
                addAll(assistant.customBodies)
                addAll(turn.model.customBodies)
            },
            sessionId = turn.conversationId.toString(),
        )
        return StepRequest(requestMessages, params)
    }
}

private const val CONTINUATION_HINT =
    "The conversation history before this point was replaced by the summary above. " +
        "If a task was in progress, continue it from where it left off: do not reply to the summary itself, " +
        "and do not ask the user to repeat anything."

/**
 * 检查点后面不是用户消息时（一轮中途压缩，后面直接是助手的回复或什么都没有），告诉模型接着干活，
 * 否则它会把摘要当成用户发来的内容去回应。
 *
 * 按"后面不是用户消息"而不是"在末尾"判断：这一轮之后的请求里检查点仍然带着这段话，前缀不变，不影响提示词缓存。
 */
internal fun List<UIMessage>.withContinuationHint(): List<UIMessage> {
    val index = indexOfLast { it.isContextCheckpoint }
    if (index < 0 || getOrNull(index + 1)?.role == MessageRole.USER) return this
    val checkpoint = this[index]
    return toMutableList().also {
        it[index] = checkpoint.copy(parts = checkpoint.parts + UIMessagePart.Text(CONTINUATION_HINT))
    }
}

/**
 * 取出压缩请求回复里的摘要正文。
 *
 * 指令要求不调用工具，模型仍可能发起调用。这时附带的文本只是"我先看看文件"之类的说明，
 * 当成摘要保存会让之后的请求丢掉全部历史，所以返回 null 交给调用方报错。
 * 压缩请求不经过输出转换器，正文开头的 <think> 思考内容也要在这里剥掉，否则会存进摘要。
 */
internal fun UIMessage.compressionSummaryOrNull(): String? {
    if (getTools().isNotEmpty()) return null
    return listOf(this)
        .transformThinkTags(now = Clock.System.now(), generationFinished = true)
        .single()
        .toText()
        .trim()
}

/**
 * 输出转换只处理这一步新生成的 part：之前步骤的内容已经处理过，再处理一遍会让正则这类改写叠加，
 * 也能让每一步开头的 <think> 都被识别出来。
 */
internal suspend fun UIMessage.transformNewParts(
    newPartsFrom: Int,
    transform: suspend (List<UIMessage>) -> List<UIMessage>,
): UIMessage {
    val transformed = transform(listOf(copy(parts = parts.drop(newPartsFrom)))).single()
    return transformed.copy(parts = parts.take(newPartsFrom) + transformed.parts)
}

/** 标题、建议、记忆整理这类后台请求的参数：只带模型自己的自定义请求头和请求体 */
internal fun backgroundTextGenerationParams(
    model: Model,
    sessionId: Uuid,
    reasoningLevel: ReasoningLevel = ReasoningLevel.AUTO,
): TextGenerationParams = TextGenerationParams(
    model = model,
    reasoningLevel = reasoningLevel,
    customHeaders = model.customHeaders,
    customBody = model.customBodies,
    sessionId = sessionId.toString(),
)

internal fun Settings.retryPolicy() =
    if (networkSetting.enableAutoRetry) RetryPolicy.NETWORK else RetryPolicy.NONE

private const val TOOL_APPROVAL_SYSTEM_PROMPT =
    "You are the approval agent in a group chat, responsible for approving tool calls made by other members. " +
        "Judge whether the tool call is safe and necessary based on the work plan and the call arguments. " +
        "Output only APPROVE to approve, or DENY:reason to reject. Do not output anything else."

internal fun parseToolApprovalDecision(text: String): Pair<Boolean, String> {
    val line = text.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    val upper = line.uppercase()
    return when {
        upper.startsWith("APPROVE") -> true to ""
        upper.startsWith("DENY") -> false to line.substringAfter(':', line.substringAfter('：', "").ifBlank { line }).trim()
        else -> false to "审批 Agent 未给出明确结论：${line.take(200)}"
    }
}
