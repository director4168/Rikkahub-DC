/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.components.ai.completion

import androidx.compose.ui.text.TextRange
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.UserCircle

/** 群聊里输入 @ 时补全成员名（@成员 直接点名回答） */
class GroupMentionCompletionProvider(
    private val members: List<MemberOption>,
) : ChatCompletionProvider {
    override val id: String = "group_mentions"

    data class MemberOption(val name: String, val detail: String)

    override suspend fun complete(context: ChatCompletionContext): ChatCompletionList? {
        if (context.hasSelection) return null
        val text = context.text
        val cursor = context.cursor
        if (cursor <= 0 || cursor > text.length) return null
        val prefix = text.substring(0, cursor)
        val start = prefix.lastIndexOf('@')
        if (start < 0) return null
        if (start > 0 && !text[start - 1].isMentionBoundary()) return null
        val query = prefix.substring(start + 1)
        if (query.any { it.isWhitespace() }) return null
        val items = members
            .filter { member ->
                member.name.isNotBlank() &&
                    (query.isEmpty() || member.name.contains(query, ignoreCase = true))
            }
            .map { member ->
                ChatCompletionItem(
                    label = member.name,
                    insertText = "@${member.name} ",
                    detail = member.detail,
                    icon = HugeIcons.UserCircle,
                    sortScore = if (member.name.startsWith(query, ignoreCase = true)) 100 else 0,
                )
            }
        if (items.isEmpty()) return null
        return ChatCompletionList(
            providerId = id,
            replacementRange = TextRange(start, cursor),
            items = items,
        )
    }

    private fun Char.isMentionBoundary(): Boolean =
        isWhitespace() || this in "([{<\"'"
}
