<div align="center">

<img src="docs/icon.png" alt="Rikkahub-DC" width="120" />

# Rikkahub-DC

原生Android LLM聊天客户端，核心改动是**多Agent群聊**

[![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL--3.0-blue.svg)](LICENSE)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-2026.12-4285F4.svg)](https://developer.android.com/jetpack/compose)
[![minSdk](https://img.shields.io/badge/minSdk-26-7B61FF.svg)](https://developer.android.com/about/versions/oreo)
[![targetSdk](https://img.shields.io/badge/targetSdk-37-7B61FF.svg)](https://developer.android.com/about/versions/17)

Fork自[rikkahub/rikkahub](https://github.com/rikkahub/rikkahub)，兼容导入rikkahub备份文件

</div>

---

## 功能截图

<table>
<tr>
<td align="center"><img src="docs/img/dc/group-chat.jpg" width="260" /><br/><b>多 Agent 群聊</b></td>
<td align="center"><img src="docs/img/dc/new-group.jpg" width="260" /><br/><b>新建群聊</b></td>
<td align="center"><img src="docs/img/dc/group-tasks.jpg" width="260" /><br/><b>任务管理</b></td>
</tr>
<tr>
<td align="center"><img src="docs/img/dc/group-agents.jpg" width="260" /><br/><b>群聊 Agents 管理</b></td>
<td align="center"><img src="docs/img/dc/group-prompts.jpg" width="260" /><br/><b>群聊提示词</b></td>
<td align="center"><img src="docs/img/dc/about.jpg" width="260" /><br/><b>关于与反馈</b></td>
</tr>
</table>

---

## Rikkahub 是什么

Rikkahub是一个原生Android LLM聊天客户端，支持在对话中切换不同 AI 服务商和模型。主要能力：

- 多服务商：OpenAI、Claude、Gemini 等
- 工具调用、MCP、Skills
- 本地 proot 工作区与终端
- 手机操作（Phone Use）
- 图片 / 视频生成
- 搜索、记忆、Web 端访问
- Markdown / 公式 / 表格 / Mermaid 渲染
- AI 翻译

## 此fork新增的功能

### 多Agent群聊

| 功能 | 说明 |
|------|------|
| 新建群聊 | 选主 Agent（必选）、审查 Agent（可选）和多个子 Agent，成员可以是模型或现有助手 |
| 工作流 | 主 Agent 制定工作规划 → 用户确认或修改规划 → 子 Agent 并行执行 → 主 Agent 检查结果并可按需要求返工 → 主 Agent 汇总回复 |
| 工具 | `assign_task` 分配任务、`pause_agent` 暂停子 Agent；需要审批的工具由审批 Agent（审查 Agent，没有则主 Agent）自动审批 |
| 独立模式 | 没有子 Agent 时由主 Agent 自己制定规划、工作、审批 |
| 规划确认 | 可修改规划、跳过任务、查看和编辑任务列表；任务页支持拖动排序、编辑内容、跳过、手动追加任务和执行 |
| 失败重试 | 执行失败的任务保留，可用 `/retry` 重试，`/tasks` 管理任务 |
| `/` 命令 | `/stop`、`/plan`、`/clear`、`/retry`、`/tasks`、`/pause 成员`、`/resume 成员` |
| Agents 管理 | 启用 / 停用、暂停 / 恢复、编辑成员；工作区默认跟随主 Agent |
| 群聊模板 | 保存、重命名、删除 |
| 群聊提示词 | 主 / 子 / 审查 Agent 共 8 项提示词可在设置中修改，支持 `{{self}}`、`{{members}}` 等变量 |
| 界面 | 子 Agent 工作过程折叠卡片（运行中 spinner、完成/失败标记、耗时与用量、折叠状态持久化），顶栏显示阶段和运行中人数，会话列表有群聊图标，全局搜索带群聊角色标签 |

### 其它改动

- 长会话标题改为跑马灯滚动
- 工作区 `@` 文件补全索引全局缓存，文件变更后自动失效
- 移除关于页彩蛋音效
- ……

---

## 反馈与联系

- GitHub Issues
  1. **本项目**：[director4168/rikkahub/issues](https://github.com/director4168/rikkahub/issues)
  2. **原始项目**：[rikkahub/rikkahub/issues](https://github.com/rikkahub/rikkahub/issues)

> [!NOTE]
> 非此Fork新增功能的Bug（即**原始项目的问题**），推荐向原始项目提交issue

- 哔哩哔哩：[director_Carter](https://b23.tv/tk7CcWA)
- MT 论坛：[director_mark](https://bbs.binmt.cc/home.php?mod=space&uid=134138&do=profile&mobile=2)
- 邮箱：[director4168@163.com](mailto:director4168@163.com)
- QQ：[2705722903](mqqapi://card/show_pslcard?src_type=internal&version=1&uin=2705722903&card_type=person&source=qrcode)

<a name="Reward"></a>
## 打赏

如果本项目对你有帮助，可以通过下方二维码赞助我以维持后续开发：

<div align="center">
  <img src="https://director4168.page.gd/DSM.png" alt="Rikkahub-DC 打赏二维码" width="360" />
</div>

---

## License

[AGPL-3.0](LICENSE)
