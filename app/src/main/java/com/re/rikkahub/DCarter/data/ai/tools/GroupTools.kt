/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.data.ai.tools

import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart

const val ASSIGN_TASK_TOOL_NAME = "assign_task"
const val PAUSE_AGENT_TOOL_NAME = "pause_agent"

/**
 * 主 Agent 专用的任务分配工具：把任务派给指定的子 Agent。
 * 调用只做记录，真正的调度在用户确认规划之后进行。
 */
fun buildAssignTaskTool(): Tool = Tool(
    name = ASSIGN_TASK_TOOL_NAME,
    description = "Assign a task to the specified sub agent. agent = sub agent name, task = the concrete task for it, reasoning = optional reasoning level.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("agent", buildJsonObject {
                    put("type", "string")
                    put("description", "Name of the sub agent")
                })
                put("task", buildJsonObject {
                    put("type", "string")
                    put("description", "The concrete task assigned to this sub agent")
                })
                put("reasoning", buildJsonObject {
                    put("type", "string")
                    put(
                        "description",
                        "Optional reasoning level for this sub agent when running the task: auto / off / low / medium / high / xhigh. Leave empty to use the sub agent's own setting"
                    )
                    put(
                        "enum",
                        buildJsonArray {
                            add("auto")
                            add("off")
                            add("low")
                            add("medium")
                            add("high")
                            add("xhigh")
                        }
                    )
                })
            },
            required = listOf("agent", "task"),
        )
    },
    needsApproval = { false },
    execute = {
        listOf(UIMessagePart.Text("Task recorded; it will be dispatched to the sub agent after the user confirms the plan"))
    },
)

/** 主 Agent 专用：暂停某个子 Agent（暂停后不再给它派任务） */
fun buildPauseAgentTool(): Tool = Tool(
    name = PAUSE_AGENT_TOOL_NAME,
    description = "Pause the specified sub agent so that no more tasks are assigned to it. agent = sub agent name.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("agent", buildJsonObject {
                    put("type", "string")
                    put("description", "Name of the sub agent")
                })
            },
            required = listOf("agent"),
        )
    },
    needsApproval = { false },
    execute = {
        listOf(UIMessagePart.Text("Recorded; this sub agent will be paused"))
    },
)
