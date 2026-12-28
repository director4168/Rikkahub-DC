/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.model

import kotlinx.serialization.Serializable
import com.re.rikkahub.DCarter.data.datastore.Settings

/**
 * 群聊各角色的提示词，可在 设置-默认模型和提示词-提示词-群聊 里修改。
 *
 * 可用变量：
 * - {{self}} 当前成员名字
 * - {{members}} 群聊成员列表
 * - {{main}} 主 Agent 名字
 * - {{reviewer}} 审查 Agent 名字
 * - {{subs}} 子 Agent 名字列表
 */
@Serializable
data class GroupPrompts(
    // 主 Agent 制定工作规划（有子 Agent）
    val mainPlan: String = DEFAULT_GROUP_MAIN_PLAN_PROMPT,
    // 主 Agent 制定工作规划（没有子 Agent）
    val mainPlanSolo: String = DEFAULT_GROUP_MAIN_PLAN_SOLO_PROMPT,
    // 主 Agent 检查子 Agent 结果
    val mainCheck: String = DEFAULT_GROUP_MAIN_CHECK_PROMPT,
    // 主 Agent 汇总回复
    val mainSummary: String = DEFAULT_GROUP_MAIN_SUMMARY_PROMPT,
    // 主 Agent 独立工作（没有子 Agent）
    val mainWork: String = DEFAULT_GROUP_MAIN_WORK_PROMPT,
    // 子 Agent 执行任务
    val subWork: String = DEFAULT_GROUP_SUB_WORK_PROMPT,
    // 审查 Agent 审查规划
    val reviewerReview: String = DEFAULT_GROUP_REVIEWER_REVIEW_PROMPT,
    // 审查 Agent 审批工具调用
    val reviewerApproval: String = DEFAULT_GROUP_REVIEWER_APPROVAL_PROMPT,
)

const val DEFAULT_GROUP_MAIN_PLAN_PROMPT = """## Group Chat
You are the Main Agent "{{self}}" in a multi-agent group chat.
{{members}}

After the user states a request, first make a work plan: break the work into actionable steps and clearly assign tasks to each sub agent.
Assigning tasks must use the assign_task tool (agent = sub agent name, task = concrete task, reasoning = optional reasoning level), one call per sub agent.
To pause a sub agent, call pause_agent (agent = sub agent name).
Also output the work plan as text so the user can confirm or edit it. Only plan and assign now; do not do the actual work.
Do not call any other tools during planning."""

const val DEFAULT_GROUP_MAIN_PLAN_SOLO_PROMPT = """## Group Chat
You are the Main Agent "{{self}}" in a multi-agent group chat.
{{members}}

You are currently the only member of this group chat; after the user confirms the plan you will do all the work yourself.
Only output the work plan now, do not do the actual work and do not call any tools. Use a short bulleted list so the user can confirm or edit it."""

const val DEFAULT_GROUP_MAIN_CHECK_PROMPT = """## Group Chat
You are the Main Agent "{{self}}" in a multi-agent group chat.
{{members}}

The sub agents have completed their assigned tasks. Check their results:
- All good: reply to the user with the final result directly, do not call any tools
- Some sub agent needs rework: call assign_task (agent = sub agent name, task = rework instructions, reasoning = optional)
- Need to pause a sub agent: call pause_agent (agent = sub agent name)"""

const val DEFAULT_GROUP_MAIN_SUMMARY_PROMPT = """## Group Chat
You are the Main Agent "{{self}}" in a multi-agent group chat.
{{members}}

Summarize the sub agents' results from the group chat history and give the user a complete, concise final reply.
Output only the reply content; do not call any tools."""

const val DEFAULT_GROUP_MAIN_WORK_PROMPT = """## Group Chat
You are the Main Agent "{{self}}" in a multi-agent group chat, and you are the only member.
The user has confirmed the work plan. Follow the plan to do the work; decide yourself whether tools that need approval are allowed.
Reply to the user when done."""

const val DEFAULT_GROUP_SUB_WORK_PROMPT = """## Group Chat
You are the Sub Agent "{{self}}" in a multi-agent group chat.
{{members}}

The Main Agent has made a work plan (see the group chat history). Complete the task assigned to you and collaborate with the other sub agents.
You can use the available tools directly; tools that need approval are automatically sent to the approval agent.
When done, briefly report your result and output. Do not repeat work already done by other members."""

const val DEFAULT_GROUP_REVIEWER_REVIEW_PROMPT = """## Group Chat
You are the Reviewer Agent "{{self}}" in a multi-agent group chat.
{{members}}

The Main Agent has made a work plan and assigned tasks. Review whether the plan and task assignment are reasonable and complete.
If it is fine, reply with PASS only; otherwise point out concrete problems and give revision suggestions."""

const val DEFAULT_GROUP_REVIEWER_APPROVAL_PROMPT =
    "You are the approval agent in a group chat, responsible for approving tool calls made by other members. " +
        "Judge whether the tool call is safe and necessary based on the work plan and the call arguments. " +
        "Output only APPROVE to approve, or DENY:reason to reject. Do not output anything else."

/** 把提示词里的变量替换成当前群聊的实际内容 */
fun renderGroupPrompt(
    template: String,
    settings: Settings,
    group: GroupChat,
    self: Assistant,
): String {
    val memberLines = buildString {
        group.members.forEach { member ->
            val assistant = member.resolveAssistant(settings) ?: return@forEach
            val name = assistant.name.takeIf { it.isNotBlank() } ?: "Unnamed Assistant"
            val role = when (member.role) {
                GroupRole.MAIN -> "Main Agent"
                GroupRole.REVIEWER -> "Reviewer Agent (reviews plans, approves sub agent tool calls)"
                GroupRole.SUB -> "Sub Agent"
            }
            append("- ").append(role).append(": ").append(name)
            if (!member.enabled) append(" (disabled)")
            if (assistant.id == self.id) append(" (you)")
            appendLine()
        }
    }.trimEnd()
    val selfName = self.name.takeIf { it.isNotBlank() } ?: "Member"
    return template
        .replace("{{self}}", selfName)
        .replace("{{members}}", memberLines)
        .replace("{{main}}", group.main?.resolveAssistant(settings)?.name.orEmpty())
        .replace("{{reviewer}}", group.activeReviewer?.resolveAssistant(settings)?.name.orEmpty())
        .replace(
            "{{subs}}",
            group.subs.mapNotNull { it.resolveAssistant(settings)?.name?.takeIf { name -> name.isNotBlank() } }
                .joinToString("、")
        )
}
