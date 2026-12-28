/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.pages.home

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.re.rikkahub.DCarter.data.datastore.SettingsStore
import com.re.rikkahub.DCarter.data.model.Conversation
import com.re.rikkahub.DCarter.data.model.GroupMember
import com.re.rikkahub.DCarter.data.repository.ConversationRepository
import com.re.rikkahub.DCarter.service.ChatService
import com.re.rikkahub.DCarter.ui.pages.chat.ConversationListItem
import com.re.rikkahub.DCarter.ui.pages.chat.conversationDateLabel
import com.re.rikkahub.DCarter.ui.pages.chat.withConversationHeaders
import kotlin.uuid.Uuid

class HomeVM(
    private val context: Application,
    private val settingsStore: SettingsStore,
    conversationRepo: ConversationRepository,
    private val chatService: ChatService,
) : ViewModel() {
    // 全部会话，不按助手、不按文件夹拆分；按置顶和日期分组
    val conversations: Flow<PagingData<ConversationListItem>> = settingsStore.settingsFlow
        .map { it.displaySetting.conversationSortOrder }
        .distinctUntilChanged()
        .flatMapLatest { sortOrder ->
            conversationRepo.getAllConversationsPaging(sortOrder).map { pagingData ->
                pagingData.withConversationHeaders(sortOrder) { context.conversationDateLabel(it) }
            }
        }
        .cachedIn(viewModelScope)

    // 正在生成回复的会话
    val generatingIds: StateFlow<Set<Uuid>> = chatService.getConversationJobs()
        .map { it.keys }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun togglePinned(conversation: Conversation) {
        viewModelScope.launch { chatService.toggleConversationPinned(conversation.id) }
    }

    fun regenerateTitle(conversation: Conversation) {
        viewModelScope.launch { chatService.generateTitle(conversation.id, force = true) }
    }

    fun deleteConversation(conversation: Conversation) {
        viewModelScope.launch { chatService.deleteConversation(conversation.id) }
    }

    fun deleteGroupTemplate(name: String) {
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(groupTemplates = settings.groupTemplates.filterNot { it.name == name })
            }
        }
    }

    fun renameGroupTemplate(oldName: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(groupTemplates = settings.groupTemplates.map { template ->
                    if (template.name == oldName) template.copy(name = newName.trim()) else template
                })
            }
        }
    }

    fun createGroupConversation(
        members: List<GroupMember>,
        onCreated: (Conversation) -> Unit,
    ) {
        viewModelScope.launch {
            runCatching { chatService.createGroupConversation(members) }
                .onSuccess(onCreated)
                .onFailure { e ->
                    android.widget.Toast.makeText(
                        context,
                        "创建群聊失败：${e.message ?: e}",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
        }
    }
}
