/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.ai

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import kotlin.uuid.Uuid

/**
 * 群聊请求的历史消息整理。
 *
 * 当前发言的智能体自己的消息保留 assistant 角色；其他智能体的消息统一转成 user 角色的文字记录，
 * 再合并相邻的同角色消息，保证各提供商都收到合法的角色交替。
 */
internal fun List<UIMessage>.buildGroupHistory(
    currentAgentId: Uuid,
    labels: Map<Uuid, String>,
): List<UIMessage> {
    val converted = mapNotNull { message ->
        if (message.role != MessageRole.ASSISTANT) {
            return@mapNotNull message
        }
        if (message.agentId == currentAgentId) {
            return@mapNotNull message
        }
        val label = message.agentId?.let { labels[it] } ?: message.agentName ?: "其他成员"
        val text = message.parts.filterIsInstance<UIMessagePart.Text>()
            .joinToString("\n\n") { it.text }.trim()
        val tools = message.getTools().map { it.toolName }.distinct()
        if (text.isEmpty() && tools.isEmpty()) {
            return@mapNotNull null
        }
        val content = buildString {
            append("【").append(label).append("】")
            if (text.isNotEmpty()) append("\n").append(text)
            if (tools.isNotEmpty()) append("\n（使用了工具：").append(tools.joinToString("、")).append("）")
        }
        UIMessage(
            role = MessageRole.USER,
            parts = listOf(UIMessagePart.Text(content)),
            createdAt = message.createdAt,
            isSynthetic = true,
        )
    }
    return converted.mergeAdjacentSameRole()
}

private fun List<UIMessage>.mergeAdjacentSameRole(): List<UIMessage> {
    if (size <= 1) return this
    val result = mutableListOf<UIMessage>()
    for (message in this) {
        val last = result.lastOrNull()
        if (last != null && last.role == message.role && message.role != MessageRole.SYSTEM) {
            val separator = if (last.parts.isEmpty() || message.parts.isEmpty()) {
                emptyList()
            } else {
                listOf(UIMessagePart.Text("\n\n"))
            }
            result[result.lastIndex] = last.copy(parts = last.parts + separator + message.parts)
        } else {
            result.add(message)
        }
    }
    return result
}
