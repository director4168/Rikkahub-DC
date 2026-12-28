/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.components.ai.completion

import androidx.compose.ui.text.TextRange
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AiBrain01
import me.rerere.hugeicons.stroke.CheckList
import me.rerere.hugeicons.stroke.Clean
import me.rerere.hugeicons.stroke.Pause
import me.rerere.hugeicons.stroke.Play
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Stop

/** 群聊里输入 / 时补全命令，/pause、/resume 后面补全成员名 */
class GroupCommandCompletionProvider(
    private val members: List<MemberOption>,
) : ChatCompletionProvider {
    override val id: String = "group_commands"

    /** 补全成员时显示的成员信息：名字 + 身份（主/审查/子 Agent）与状态 */
    data class MemberOption(val name: String, val detail: String)

    private data class Command(
        val name: String,
        val description: String,
        val insertText: String,
        val icon: androidx.compose.ui.graphics.vector.ImageVector,
    )

    private val commands = listOf(
        Command("stop", "停止当前生成/本轮", "/stop ", HugeIcons.Stop),
        Command("plan", "重新制定规划", "/plan ", HugeIcons.AiBrain01),
        Command("clear", "清空当前规划状态", "/clear ", HugeIcons.Clean),
        Command("retry", "重新执行失败的子 Agent 任务", "/retry ", HugeIcons.Refresh01),
        Command("tasks", "查看/管理当前任务", "/tasks ", HugeIcons.CheckList),
        Command("pause", "暂停子 Agent", "/pause ", HugeIcons.Pause),
        Command("resume", "恢复子 Agent", "/resume ", HugeIcons.Play),
    )

    override suspend fun complete(context: ChatCompletionContext): ChatCompletionList? {
        if (context.hasSelection) return null
        val before = context.text.substring(0, context.cursor)
        if (!before.startsWith("/")) return null

        val argMatch = ARG_REGEX.find(before)
        if (argMatch != null) {
            val query = argMatch.groupValues[2]
            val start = context.cursor - query.length
            val items = members
                .filter { member -> query.isBlank() || member.name.contains(query, ignoreCase = true) }
                .map { member ->
                    ChatCompletionItem(
                        label = member.name,
                        insertText = "${member.name} ",
                        detail = member.detail,
                        sortScore = if (member.name.startsWith(query, ignoreCase = true)) 100 else 0,
                    )
                }
            if (items.isEmpty()) return null
            return ChatCompletionList(
                providerId = id,
                replacementRange = TextRange(start, context.cursor),
                items = items,
            )
        }

        val cmdMatch = CMD_REGEX.find(before) ?: return null
        val query = cmdMatch.groupValues[1]
        val items = commands
            .filter { it.name.startsWith(query, ignoreCase = true) }
            .map { cmd ->
                ChatCompletionItem(
                    label = "/${cmd.name}",
                    insertText = cmd.insertText,
                    detail = cmd.description,
                    icon = cmd.icon,
                    sortScore = if (cmd.name.startsWith(query, ignoreCase = true)) 100 else 0,
                )
            }
        if (items.isEmpty()) return null
        return ChatCompletionList(
            providerId = id,
            replacementRange = TextRange(0, context.cursor),
            items = items,
        )
    }

    companion object {
        private val CMD_REGEX = Regex("^/([a-zA-Z]*)$")
        private val ARG_REGEX = Regex("^/(pause|resume)\\s+(\\S*)$")
    }
}
