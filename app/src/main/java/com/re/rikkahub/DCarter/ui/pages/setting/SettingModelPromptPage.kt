/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.pages.setting

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import me.rerere.ai.core.ReasoningLevel
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AiBrain01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.CheckList
import me.rerere.hugeicons.stroke.Heading
import me.rerere.hugeicons.stroke.Idea01
import me.rerere.hugeicons.stroke.ScanText
import me.rerere.hugeicons.stroke.QuillWrite01
import me.rerere.hugeicons.stroke.Settings02
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.hugeicons.stroke.Translate
import me.rerere.hugeicons.stroke.UserCircle
import me.rerere.hugeicons.stroke.Wrench01
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.data.ai.prompts.DEFAULT_OCR_PROMPT
import com.re.rikkahub.DCarter.data.ai.prompts.DEFAULT_SUGGESTION_PROMPT
import com.re.rikkahub.DCarter.data.ai.prompts.DEFAULT_TITLE_PROMPT
import com.re.rikkahub.DCarter.data.ai.prompts.DEFAULT_TRANSLATION_PROMPT
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_MAIN_CHECK_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_MAIN_PLAN_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_MAIN_PLAN_SOLO_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_MAIN_SUMMARY_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_MAIN_WORK_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_REVIEWER_APPROVAL_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_REVIEWER_REVIEW_PROMPT
import com.re.rikkahub.DCarter.data.model.DEFAULT_GROUP_SUB_WORK_PROMPT
import com.re.rikkahub.DCarter.ui.components.ai.ReasoningButton
import com.re.rikkahub.DCarter.ui.components.ui.CardGroup
import com.re.rikkahub.DCarter.ui.components.ui.CardGroupIcon
import com.re.rikkahub.DCarter.ui.components.ui.CardGroupScope

@Composable
internal fun PromptSettingsPage(settings: Settings, vm: SettingVM, contentPadding: PaddingValues) {
    // 正在编辑哪一项；编辑弹窗放在列表外面，CardGroup 里放不了
    var editing by remember { mutableStateOf<PromptSlot?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            val containerColor = MaterialTheme.colorScheme.primaryContainer
            val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            // 只有翻译能单独设思考强度，所以自成一组
            CardGroup {
                promptItem(
                    slot = PromptSlot.TRANSLATION,
                    settings = settings,
                    iconContainerColor = containerColor,
                    iconContentColor = contentColor,
                    onClick = { editing = it },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.assistant_page_thinking_budget)) },
                    trailingContent = {
                        ReasoningButton(
                            reasoningLevel = ReasoningLevel.fromBudgetTokens(settings.translateThinkingBudget),
                            onUpdateReasoningLevel = {
                                vm.updateSettings { latest -> latest.copy(translateThinkingBudget = it.budgetTokens) }
                            },
                        )
                    },
                )
            }
        }
        item {
            val containerColor = MaterialTheme.colorScheme.secondaryContainer
            val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            CardGroup {
                PromptSlot.entries.fastForEach { slot ->
                    if (slot != PromptSlot.TRANSLATION && !slot.group) {
                        promptItem(
                            slot = slot,
                            settings = settings,
                            iconContainerColor = containerColor,
                            iconContentColor = contentColor,
                            onClick = { editing = it },
                        )
                    }
                }
            }
        }
        item {
            val containerColor = MaterialTheme.colorScheme.tertiaryContainer
            val contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            CardGroup(title = { Text(stringResource(R.string.setting_model_page_prompt_group_chat)) }) {
                PromptSlot.entries.fastForEach { slot ->
                    if (slot.group) {
                        promptItem(
                            slot = slot,
                            settings = settings,
                            iconContainerColor = containerColor,
                            iconContentColor = contentColor,
                            onClick = { editing = it },
                        )
                    }
                }
            }
        }
    }

    editing?.let { slot ->
        PromptEditSheet(
            title = stringResource(slot.title),
            description = stringResource(slot.variables),
            value = slot.get(settings),
            onValueChange = { value -> vm.updateSettings { latest -> slot.set(latest, value) } },
            onReset = { vm.updateSettings { latest -> slot.set(latest, slot.default) } },
            onDismiss = { editing = null },
        )
    }
}

// 可以自定义提示词的几项功能
private enum class PromptSlot(
    val icon: ImageVector,
    @param:StringRes val title: Int,
    // 提示词里可用的变量说明
    @param:StringRes val variables: Int,
    val default: String,
    val get: (Settings) -> String,
    val set: (Settings, String) -> Settings,
    // 是否属于「群聊」分组
    val group: Boolean = false,
) {
    TRANSLATION(
        icon = HugeIcons.Translate,
        title = R.string.setting_model_page_prompt_translation,
        variables = R.string.setting_model_page_translate_prompt_vars,
        default = DEFAULT_TRANSLATION_PROMPT,
        get = { it.translatePrompt },
        set = { settings, value -> settings.copy(translatePrompt = value) },
    ),
    TITLE(
        icon = HugeIcons.Heading,
        title = R.string.setting_model_page_prompt_title,
        variables = R.string.setting_model_page_suggestion_prompt_vars,
        default = DEFAULT_TITLE_PROMPT,
        get = { it.titlePrompt },
        set = { settings, value -> settings.copy(titlePrompt = value) },
    ),
    SUGGESTION(
        icon = HugeIcons.Idea01,
        title = R.string.setting_model_page_prompt_suggestion,
        variables = R.string.setting_model_page_suggestion_prompt_vars,
        default = DEFAULT_SUGGESTION_PROMPT,
        get = { it.suggestionPrompt },
        set = { settings, value -> settings.copy(suggestionPrompt = value) },
    ),
    OCR(
        icon = HugeIcons.ScanText,
        title = R.string.setting_model_page_prompt_ocr,
        variables = R.string.setting_model_page_ocr_prompt_vars,
        default = DEFAULT_OCR_PROMPT,
        get = { it.ocrPrompt },
        set = { settings, value -> settings.copy(ocrPrompt = value) },
    ),
    GROUP_MAIN_PLAN(
        icon = HugeIcons.AiBrain01,
        title = R.string.setting_model_page_prompt_group_main_plan,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_MAIN_PLAN_PROMPT,
        get = { it.groupPrompts.mainPlan },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(mainPlan = value)) },
        group = true,
    ),
    GROUP_MAIN_PLAN_SOLO(
        icon = HugeIcons.AiBrain01,
        title = R.string.setting_model_page_prompt_group_main_plan_solo,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_MAIN_PLAN_SOLO_PROMPT,
        get = { it.groupPrompts.mainPlanSolo },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(mainPlanSolo = value)) },
        group = true,
    ),
    GROUP_MAIN_CHECK(
        icon = HugeIcons.CheckList,
        title = R.string.setting_model_page_prompt_group_main_check,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_MAIN_CHECK_PROMPT,
        get = { it.groupPrompts.mainCheck },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(mainCheck = value)) },
        group = true,
    ),
    GROUP_MAIN_SUMMARY(
        icon = HugeIcons.Sparkles,
        title = R.string.setting_model_page_prompt_group_main_summary,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_MAIN_SUMMARY_PROMPT,
        get = { it.groupPrompts.mainSummary },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(mainSummary = value)) },
        group = true,
    ),
    GROUP_MAIN_WORK(
        icon = HugeIcons.Settings02,
        title = R.string.setting_model_page_prompt_group_main_work,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_MAIN_WORK_PROMPT,
        get = { it.groupPrompts.mainWork },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(mainWork = value)) },
        group = true,
    ),
    GROUP_SUB_WORK(
        icon = HugeIcons.UserCircle,
        title = R.string.setting_model_page_prompt_group_sub_work,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_SUB_WORK_PROMPT,
        get = { it.groupPrompts.subWork },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(subWork = value)) },
        group = true,
    ),
    GROUP_REVIEWER_REVIEW(
        icon = HugeIcons.QuillWrite01,
        title = R.string.setting_model_page_prompt_group_reviewer_review,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_REVIEWER_REVIEW_PROMPT,
        get = { it.groupPrompts.reviewerReview },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(reviewerReview = value)) },
        group = true,
    ),
    GROUP_REVIEWER_APPROVAL(
        icon = HugeIcons.Wrench01,
        title = R.string.setting_model_page_prompt_group_reviewer_approval,
        variables = R.string.setting_model_page_group_prompt_vars,
        default = DEFAULT_GROUP_REVIEWER_APPROVAL_PROMPT,
        get = { it.groupPrompts.reviewerApproval },
        set = { settings, value -> settings.copy(groupPrompts = settings.groupPrompts.copy(reviewerApproval = value)) },
        group = true,
    ),
}

private val Whitespace = Regex("\\s+")

// 一项提示词：标题下面预览当前内容，点击后编辑
private fun CardGroupScope.promptItem(
    slot: PromptSlot,
    settings: Settings,
    iconContainerColor: Color,
    iconContentColor: Color,
    onClick: (PromptSlot) -> Unit,
) = item(
    onClick = { onClick(slot) },
    leadingContent = {
        CardGroupIcon(slot.icon, containerColor = iconContainerColor, contentColor = iconContentColor)
    },
    headlineContent = { Text(stringResource(slot.title)) },
    supportingContent = {
        val prompt = slot.get(settings)
        Text(
            // 提示词里换行很多，压成一行才看得到实际内容
            text = remember(prompt) { prompt.trim().replace(Whitespace, " ") },
            // 只留一行：超过两行 ListItem 会把右侧箭头顶到上面去
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    },
    trailingContent = {
        Icon(
            HugeIcons.ArrowRight01,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    },
)

@Composable
private fun PromptEditSheet(
    title: String,
    description: String,
    value: String,
    onValueChange: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // 直接全展开，半展开时键盘会把输入框整个盖住
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                // 键盘弹出后高度不够时让输入框让位，下面的按钮不被挤出去
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                maxLines = 15,
            )
            TextButton(
                onClick = onReset,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.setting_model_page_reset_to_default))
            }
        }
    }
}
