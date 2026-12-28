/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.ai

import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.model.Assistant
import com.re.rikkahub.DCarter.data.model.GroupChat
import com.re.rikkahub.DCarter.data.model.GroupCommand
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.model.GroupRole
import com.re.rikkahub.DCarter.data.model.parseGroupCommand
import com.re.rikkahub.DCarter.data.model.renderGroupPrompt
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class GroupChatLogicTest {

    private val mainId: Uuid = Uuid.random()
    private val subId: Uuid = Uuid.random()
    private val reviewerId: Uuid = Uuid.random()

    private val settings: Settings = Settings.dummy().copy(
        assistants = listOf(
            Assistant(id = mainId, name = "Main"),
            Assistant(id = subId, name = "Coder"),
            Assistant(id = reviewerId, name = "Reviewer"),
        )
    )

    private val group = GroupChat(
        members = listOf(
            GroupMember(role = GroupRole.MAIN, assistantId = mainId),
            GroupMember(role = GroupRole.REVIEWER, assistantId = reviewerId),
            GroupMember(role = GroupRole.SUB, assistantId = subId),
        )
    )

    private fun toolCall(name: String, input: String) = UIMessagePart.Tool(
        toolCallId = Uuid.random().toString(),
        toolName = name,
        input = input,
    )

    @Test
    fun `parse group commands`() {
        assertEquals(GroupCommand.Stop, parseGroupCommand("/stop"))
        assertEquals(GroupCommand.Plan, parseGroupCommand(" /plan "))
        assertEquals(GroupCommand.Clear, parseGroupCommand("/CLEAR"))
        assertEquals(GroupCommand.Tasks, parseGroupCommand("/tasks"))
        assertEquals(GroupCommand.Pause("Coder"), parseGroupCommand("/pause Coder"))
        assertEquals(GroupCommand.Resume("Coder"), parseGroupCommand("/resume  Coder "))
        assertNull(parseGroupCommand("/pause"))
        assertNull(parseGroupCommand("/unknown"))
        assertNull(parseGroupCommand("hello"))
    }

    @Test
    fun `review pass detection`() {
        assertTrue(isReviewPass("PASS"))
        assertTrue(isReviewPass("pass\n"))
        assertTrue(isReviewPass("通过"))
        assertTrue(isReviewPass("审查通过，没问题"))
        assertFalse(isReviewPass("需要修改：步骤不完整"))
        assertFalse(isReviewPass(""))
    }

    @Test
    fun `parse assigned tasks merges same agent`() {
        val message = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                toolCall("assign_task", """{"agent":"Coder","task":"写页面","reasoning":"high"}"""),
                toolCall("assign_task", """{"agent":"Coder","task":"写样式"}"""),
                toolCall("assign_task", """{"agent":"不存在","task":"忽略"}"""),
            ),
        )
        val tasks = parseAssignedTasks(message, group.subs, settings)
        assertEquals(1, tasks.size)
        assertEquals(group.subs.first().id, tasks[0].agentId)
        assertEquals("写页面\n写样式", tasks[0].task)
        assertEquals("high", tasks[0].reasoningLevel?.name?.lowercase())
    }

    @Test
    fun `parse paused agents`() {
        val message = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(toolCall("pause_agent", """{"agent":"Coder"}""")),
        )
        assertEquals(setOf(group.subs.first().id), parsePausedAgents(message, group.subs, settings))
    }

    @Test
    fun `render group prompt replaces variables`() {
        val template = "self={{self}}\nmain={{main}}\nreviewer={{reviewer}}\nsubs={{subs}}\n{{members}}"
        val rendered = renderGroupPrompt(template, settings, group, settings.assistants[0])
        assertTrue(rendered.contains("self=Main"))
        assertTrue(rendered.contains("main=Main"))
        assertTrue(rendered.contains("reviewer=Reviewer"))
        assertTrue(rendered.contains("subs=Coder"))
        assertTrue(rendered.contains("Sub Agent: Coder"))
        assertTrue(rendered.contains("(you)"))
    }

    @Test
    fun `build group history converts other agents and merges same role`() {
        val other = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(UIMessagePart.Text("规划内容")),
            agentId = mainId,
            agentName = "Main",
        )
        val mine = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(UIMessagePart.Text("我的结果")),
            agentId = subId,
            agentName = "Coder",
        )
        val history = listOf(UIMessage.user("需求"), other, mine).buildGroupHistory(
            currentAgentId = subId,
            labels = mapOf(mainId to "Main Agent: Main", subId to "Sub Agent: Coder"),
        )
        // 用户消息 + 其他成员消息合并成一条 user，自己的消息保持 assistant
        assertEquals(2, history.size)
        assertEquals(MessageRole.USER, history[0].role)
        assertTrue(history[0].toText().contains("Main Agent: Main"))
        assertTrue(history[0].toText().contains("规划内容"))
        assertEquals(MessageRole.ASSISTANT, history[1].role)
        assertEquals("我的结果", history[1].toText())
    }
}
