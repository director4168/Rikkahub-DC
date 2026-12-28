/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.model

import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.datastore.findModelById
import com.re.rikkahub.DCarter.data.datastore.getAssistantById
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import me.rerere.ai.core.ReasoningLevel
import kotlin.uuid.Uuid

@Serializable
enum class GroupRole {
    @SerialName("main")
    MAIN,

    @SerialName("reviewer")
    REVIEWER,

    @SerialName("sub")
    SUB,
}

/**
 * 群聊成员：可以选一个助手，也可以直接选一个模型。
 * 选模型时按模型合成一个只用该模型的助手（见 [resolveAssistant]）。
 */
@Serializable
data class GroupMember(
    val role: GroupRole,
    val assistantId: Uuid? = null,
    val modelId: Uuid? = null,
    // 停用的成员不参与群聊（不分配任务、不审批、不审查），主 Agent 始终启用
    val enabled: Boolean = true,
    // 暂停的子 Agent 不参与执行，可在群聊 Agents 管理页恢复
    val paused: Boolean = false,
) {
    val isModelBased: Boolean get() = assistantId == null

    /**
     * 成员唯一标识：按角色和助手/模型派生，同模型的主 Agent 与子 Agent 也各不相同。
     * 消息上的 agentId 存的就是它，用来区分每条消息由哪个成员发出。
     */
    val id: Uuid
        get() = Uuid.parse(
            java.util.UUID.nameUUIDFromBytes("${role.name}:${assistantId ?: modelId}".toByteArray()).toString()
        )
}

/** 把成员解析成助手：选了助手就用它，选的是模型时合成一个只用该模型的助手 */
fun GroupMember.resolveAssistant(settings: Settings): Assistant? {
    assistantId?.let { id -> settings.getAssistantById(id)?.let { return it } }
    val modelId = modelId ?: return null
    val model = settings.findModelById(modelId) ?: return null
    return Assistant(
        id = model.id,
        chatModelId = model.id,
        name = model.displayName,
    )
}

/** 主 Agent 分配给某个子 Agent 的任务，用户确认规划时可以跳过、排序或补充要求 */
@Serializable
data class GroupTask(
    // 任务的唯一标识，用于列表 key 和拖动排序（旧数据没有时会生成随机值）
    val id: Uuid = Uuid.random(),
    val agentId: Uuid,
    val task: String,
    val extraRequirement: String = "",
    val skipped: Boolean = false,
    // 主 Agent 通过 assign_task 给这个任务指定的思考强度，null 表示沿用子 Agent 自己的设置
    val reasoningLevel: ReasoningLevel? = null,
    // 上一次执行失败，可以 /retry 或由主 Agent 重新分配
    val failed: Boolean = false,
)

@Serializable
enum class GroupPhase {
    /** 空闲，等用户发消息 */
    @SerialName("idle")
    IDLE,

    /** 主 Agent 正在制定工作规划 */
    @SerialName("planning")
    PLANNING,

    /** 规划已出，等用户确认或修改 */
    @SerialName("awaiting_plan")
    AWAITING_PLAN,

    /** 子 Agent 正在执行工作 */
    @SerialName("executing")
    EXECUTING,
}

/**
 * 群聊配置：成员及各自角色，挂在会话上。
 *
 * 主 Agent 必须有且只有一个，审查 Agent 可选，子 Agent 可以有多个。
 */
@Serializable
data class GroupChat(
    val members: List<GroupMember>,
    val phase: GroupPhase = GroupPhase.IDLE,
    // 等待用户确认的规划消息 id
    val planMessageId: Uuid? = null,
    // 主 Agent 分配的任务，确认规划后按这个执行
    val tasks: List<GroupTask> = emptyList(),
    // 审查 Agent 是否审查主 Agent 的规划，默认只审批工具调用
    val reviewerReviewsPlan: Boolean = false,
) {
    val main: GroupMember? get() = members.firstOrNull { it.role == GroupRole.MAIN }

    val reviewer: GroupMember? get() = members.firstOrNull { it.role == GroupRole.REVIEWER }

    val subs: List<GroupMember> get() = members.filter { it.role == GroupRole.SUB }

    val hasSubs: Boolean get() = subs.isNotEmpty()

    // 启用中的审查 Agent / 子 Agent：停用的成员不参与群聊
    val activeReviewer: GroupMember? get() = reviewer?.takeIf { it.enabled }

    val activeSubs: List<GroupMember> get() = subs.filter { it.enabled && !it.paused }

    val hasActiveSubs: Boolean get() = activeSubs.isNotEmpty()

    // 审批 Agent：有审查 Agent 时由审查 Agent 负责，否则由主 Agent 负责
    val approver: GroupMember? get() = activeReviewer ?: main

    fun memberOf(memberId: Uuid?): GroupMember? =
        memberId?.let { id -> members.firstOrNull { it.id == id } }

    fun roleOf(memberId: Uuid?): GroupRole? = memberOf(memberId)?.role
}

internal fun Conversation.withGroupChat(transform: (GroupChat) -> GroupChat): Conversation =
    group?.let { copy(group = transform(it)) } ?: this

/** 只改消息内容，保留生成它的智能体和模型信息 */
internal fun Conversation.updateMessageParts(messageId: Uuid, parts: List<me.rerere.ai.ui.UIMessagePart>): Conversation {
    val node = getMessageNodeByMessageId(messageId) ?: return this
    val message = node.messages.first { it.id == messageId }
    return upsertMessage(node.id, message.copy(parts = parts))
}

/** 群聊模板：保存成员配置，新建群聊时可以直接选用 */
@Serializable
data class GroupTemplate(
    val id: Uuid = Uuid.random(),
    val name: String,
    val members: List<GroupMember>,
)
