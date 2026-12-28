/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.model

/** 群聊里用 / 输入的命令 */
sealed interface GroupCommand {
    data object Stop : GroupCommand
    data object Plan : GroupCommand
    data object Clear : GroupCommand
    data object Retry : GroupCommand
    data object Tasks : GroupCommand
    data class Pause(val name: String) : GroupCommand
    data class Resume(val name: String) : GroupCommand
}

internal fun parseGroupCommand(text: String): GroupCommand? {
    val trimmed = text.trim()
    if (!trimmed.startsWith("/")) return null
    val body = trimmed.removePrefix("/")
    val name = body.substringBefore(' ').lowercase()
    val arg = body.substringAfter(' ', "").trim()
    return when (name) {
        "stop" -> GroupCommand.Stop
        "plan" -> GroupCommand.Plan
        "clear" -> GroupCommand.Clear
        "retry" -> GroupCommand.Retry
        "tasks" -> GroupCommand.Tasks
        "pause" -> arg.takeIf { it.isNotBlank() }?.let { GroupCommand.Pause(it) }
        "resume" -> arg.takeIf { it.isNotBlank() }?.let { GroupCommand.Resume(it) }
        else -> null
    }
}
