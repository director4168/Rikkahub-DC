/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.pages.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import com.re.rikkahub.DCarter.data.datastore.SettingsStore
import com.re.rikkahub.DCarter.data.datastore.getCurrentAssistant
import com.re.rikkahub.DCarter.data.db.fts.MessageSearchResult
import com.re.rikkahub.DCarter.data.db.fts.MessageSearchSort
import com.re.rikkahub.DCarter.data.model.GroupRole
import com.re.rikkahub.DCarter.data.repository.ConversationRepository
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.ui.hooks.readStringPreference
import com.re.rikkahub.DCarter.ui.hooks.writeStringPreference
import kotlin.uuid.Uuid

private const val SORT_ORDER_PREF_KEY = "search_page_sort_order"

enum class MessageSearchScope {
    CURRENT_ASSISTANT,
    ALL_ASSISTANTS,
}

private data class SearchRequest(
    val query: String,
    val sort: MessageSearchSort,
    val scope: MessageSearchScope,
    val assistantId: Uuid?,
    val debounce: Boolean,
)

class SearchVM(
    private val context: Application,
    private val conversationRepo: ConversationRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    private val searchRequests = Channel<SearchRequest>(Channel.CONFLATED)
    private var currentAssistantId: Uuid? = null

    var searchQuery by mutableStateOf("")
        private set
    var searchScope by mutableStateOf(MessageSearchScope.CURRENT_ASSISTANT)
        private set
    var sortOrder by mutableStateOf(
        runCatching {
            MessageSearchSort.valueOf(
                context.readStringPreference(SORT_ORDER_PREF_KEY, MessageSearchSort.RELEVANCE.name)!!
            )
        }.getOrDefault(MessageSearchSort.RELEVANCE)
    )
        private set
    var results by mutableStateOf<List<MessageSearchResult>>(emptyList())
        private set
    // 群聊消息的角色标签（messageId -> 主 Agent / 审查 Agent / 子 Agent）
    var roleLabels by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isRebuilding by mutableStateOf(false)
        private set
    var rebuildProgress by mutableStateOf(0 to 0)
        private set

    init {
        viewModelScope.launch {
            searchRequests.receiveAsFlow().collectLatest { request -> performSearch(request) }
        }
        viewModelScope.launch {
            settingsStore.settingsFlow
                .map { it.getCurrentAssistant().id }
                .distinctUntilChanged()
                .collect { assistantId ->
                    currentAssistantId = assistantId
                    if (searchScope == MessageSearchScope.CURRENT_ASSISTANT) {
                        search()
                    }
                }
        }
    }

    fun onQueryChange(query: String) {
        searchQuery = query
        requestSearch(debounce = true)
    }

    fun onScopeChange(scope: MessageSearchScope) {
        if (searchScope == scope) return
        searchScope = scope
        search()
    }

    fun onSortChange(sort: MessageSearchSort) {
        if (sortOrder == sort) return
        sortOrder = sort
        context.writeStringPreference(SORT_ORDER_PREF_KEY, sort.name)
        search()
    }

    fun search() {
        requestSearch()
    }

    private fun requestSearch(debounce: Boolean = false) {
        val assistantId = when (searchScope) {
            MessageSearchScope.CURRENT_ASSISTANT -> currentAssistantId
            MessageSearchScope.ALL_ASSISTANTS -> null
        }
        searchRequests.trySend(
            SearchRequest(
                query = searchQuery,
                sort = sortOrder,
                scope = searchScope,
                assistantId = assistantId,
                debounce = debounce,
            )
        )
    }

    fun rebuildIndex() {
        viewModelScope.launch {
            isRebuilding = true
            rebuildProgress = 0 to 0
            try {
                conversationRepo.rebuildAllIndexes { current, total ->
                    rebuildProgress = current to total
                }
            } finally {
                isRebuilding = false
            }
        }
    }

    private suspend fun performSearch(request: SearchRequest) {
        results = emptyList()
        roleLabels = emptyMap()
        if (request.query.isBlank() ||
            (request.scope == MessageSearchScope.CURRENT_ASSISTANT && request.assistantId == null)
        ) {
            return
        }
        isLoading = true
        try {
            if (request.debounce) delay(300L)
            val found = conversationRepo.searchMessages(request.query, request.sort, request.assistantId)
            results = found
            roleLabels = loadRoleLabels(found)
        } finally {
            isLoading = false
        }
    }

    // 给群聊消息带上角色标签：按会话加载一次群聊配置，再按消息的 agentId 找角色
    private suspend fun loadRoleLabels(results: List<MessageSearchResult>): Map<String, String> {
        if (results.isEmpty()) return emptyMap()
        val labels = mutableMapOf<String, String>()
        results.map { it.conversationId }.distinct().forEach { conversationId ->
            val conversation = runCatching {
                conversationRepo.getConversationById(Uuid.parse(conversationId))
            }.getOrNull() ?: return@forEach
            val group = conversation.group ?: return@forEach
            conversation.messageNodes.forEach { node ->
                node.messages.forEach { message ->
                    val role = group.roleOf(message.agentId) ?: return@forEach
                    labels[message.id.toString()] = context.getString(
                        when (role) {
                            GroupRole.MAIN -> R.string.group_chat_main_agent
                            GroupRole.REVIEWER -> R.string.group_chat_reviewer_agent
                            GroupRole.SUB -> R.string.group_chat_sub_agent
                        }
                    )
                }
            }
        }
        return labels
    }
}
