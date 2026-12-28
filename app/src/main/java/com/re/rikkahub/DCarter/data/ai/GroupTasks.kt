/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.ai

import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.core.ReasoningLevel
import com.re.rikkahub.DCarter.data.ai.tools.ASSIGN_TASK_TOOL_NAME
import com.re.rikkahub.DCarter.data.ai.tools.PAUSE_AGENT_TOOL_NAME
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.model.Assistant
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupTask
import com.re.rikkahub.DCarter.data.model.resolveAssistant
import kotlin.uuid.Uuid
import com.re.rikkahub.DCarter.utils.JsonInstant

/**
 * 从主 Agent 的消息里解析 assign_task 工具调用，得到任务分配列表。
 * 同一个子 Agent 被多次分配时把任务合并到一起；名字对不上的调用忽略。
 */
internal fun parseAssignedTasks(
    message: UIMessage,
    subs: List<GroupMember>,
    settings: Settings,
): List<GroupTask> {
    if (subs.isEmpty()) return emptyList()
    val subAgents = subs.mapNotNull { member -> member.resolveAssistant(settings)?.let { member to it } }
    val result = mutableListOf<GroupTask>()
    message.getTools()
        .filter { it.toolName == ASSIGN_TASK_TOOL_NAME }
        .forEach { tool ->
            val json = runCatching { JsonInstant.parseToJsonElement(tool.input).jsonObject }.getOrNull()
                ?: return@forEach
            val agentName = json["agent"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val task = json["task"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (task.isEmpty()) return@forEach
            val reasoning = parseReasoningLevel(json["reasoning"]?.jsonPrimitive?.contentOrNull)
            val matched = matchSubAgent(agentName, subAgents) ?: return@forEach
            val agentId = matched.first.id
            val existing = result.indexOfFirst { it.agentId == agentId }
            if (existing >= 0) {
                val old = result[existing]
                result[existing] = old.copy(
                    task = old.task + "\n" + task,
                    reasoningLevel = reasoning ?: old.reasoningLevel,
                )
            } else {
                result.add(GroupTask(agentId = agentId, task = task, reasoningLevel = reasoning))
            }
        }
    return result
}

/** 从主 Agent 的消息里解析 pause_agent 工具调用，得到要暂停的子 Agent id 集合 */
internal fun parsePausedAgents(
    message: UIMessage,
    subs: List<GroupMember>,
    settings: Settings,
): Set<Uuid> {
    if (subs.isEmpty()) return emptySet()
    val subAgents = subs.mapNotNull { member -> member.resolveAssistant(settings)?.let { member to it } }
    val result = mutableSetOf<Uuid>()
    message.getTools()
        .filter { it.toolName == PAUSE_AGENT_TOOL_NAME }
        .forEach { tool ->
            val json = runCatching { JsonInstant.parseToJsonElement(tool.input).jsonObject }.getOrNull()
                ?: return@forEach
            val agentName = json["agent"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val matched = matchSubAgent(agentName, subAgents) ?: return@forEach
            result.add(matched.first.id)
        }
    return result
}

private fun parseReasoningLevel(value: String?): ReasoningLevel? {
    val text = value?.trim()?.lowercase().orEmpty()
    if (text.isEmpty()) return null
    return ReasoningLevel.entries.firstOrNull { it.name.lowercase() == text }
}

private fun matchSubAgent(
    agentName: String,
    subAgents: List<Pair<GroupMember, Assistant>>,
): Pair<GroupMember, Assistant>? {
    if (agentName.isEmpty()) return null
    val query = agentName.lowercase()
    subAgents.firstOrNull { (_, assistant) ->
        val name = assistant.name.lowercase()
        name.isNotBlank() && (name == query || name.contains(query) || query.contains(name))
    }?.let { return it }
    // 名字对不上时再按序号（如「子 Agent 1」或「1」）匹配
    val index = query.filter { it.isDigit() }.toIntOrNull() ?: return null
    return subAgents.getOrNull(index - 1)
}

/** 审查 Agent 是否审查通过：通过时只回复 PASS 或以「通过」开头 */
internal fun isReviewPass(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    val upper = trimmed.uppercase()
    return upper.startsWith("PASS") ||
        trimmed.startsWith("通过") ||
        trimmed.startsWith("同意") ||
        trimmed.startsWith("没问题") ||
        trimmed.startsWith("无需修改") ||
        trimmed.startsWith("审查通过")
}
