/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.di

import com.re.rikkahub.DCarter.ui.pages.assistant.AssistantVM
import com.re.rikkahub.DCarter.ui.pages.assistant.detail.AssistantDetailVM
import com.re.rikkahub.DCarter.ui.pages.backup.BackupVM
import com.re.rikkahub.DCarter.ui.pages.chat.ChatDrawerVM
import com.re.rikkahub.DCarter.ui.pages.chat.ChatVM
import com.re.rikkahub.DCarter.ui.pages.debug.DebugVM
import com.re.rikkahub.DCarter.ui.pages.extensions.PromptVM
import com.re.rikkahub.DCarter.ui.pages.extensions.QuickMessagesVM
import com.re.rikkahub.DCarter.ui.pages.extensions.skills.SkillDetailVM
import com.re.rikkahub.DCarter.ui.pages.extensions.skills.SkillsVM
import com.re.rikkahub.DCarter.ui.pages.extensions.workspace.WorkspaceDetailVM
import com.re.rikkahub.DCarter.ui.pages.extensions.workspace.WorkspaceSshEditorVM
import com.re.rikkahub.DCarter.ui.pages.extensions.workspace.WorkspaceVM
import com.re.rikkahub.DCarter.ui.pages.favorite.FavoriteVM
import com.re.rikkahub.DCarter.ui.pages.history.HistoryVM
import com.re.rikkahub.DCarter.ui.pages.home.HomeVM
import com.re.rikkahub.DCarter.ui.pages.home.ProfileVM
import com.re.rikkahub.DCarter.ui.pages.imggen.ImgGenVM
import com.re.rikkahub.DCarter.ui.pages.mediacreation.MediaCreationSessionsVM
import com.re.rikkahub.DCarter.ui.pages.mediacreation.MediaCreationVM
import com.re.rikkahub.DCarter.ui.pages.memory.MemoryFileVM
import com.re.rikkahub.DCarter.ui.pages.quickstart.QuickStartVM
import com.re.rikkahub.DCarter.ui.pages.search.SearchVM
import com.re.rikkahub.DCarter.ui.pages.setting.SettingVM
import com.re.rikkahub.DCarter.ui.pages.share.handler.ShareHandlerVM
import com.re.rikkahub.DCarter.ui.pages.stats.StatsVM
import com.re.rikkahub.DCarter.ui.pages.translator.TranslatorVM
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModelModule = module {
    viewModel<ChatVM> { params ->
        ChatVM(
            id = params[0],
            assistantId = params[1],
            context = get(),
            settingsStore = get(),
            chatService = get(),
            updateChecker = get(),
            analytics = get(),
            filesManager = get(),
            favoriteRepository = get(),
            backgroundShellManager = get(),
            draftStore = get(),
            appScope = get(),
        )
    }
    viewModelOf(::ChatDrawerVM)
    viewModelOf(::HomeVM)
    viewModelOf(::ProfileVM)
    viewModelOf(::SettingVM)
    viewModelOf(::DebugVM)
    viewModelOf(::HistoryVM)
    viewModelOf(::AssistantVM)
    viewModel<AssistantDetailVM> {
        AssistantDetailVM(
            id = it.get(),
            settingsStore = get(),
            memoryRepository = get(),
            memoryConsolidationScheduler = get(),
            filesManager = get(),
            skillManager = get(),
            workspaceRepository = get(),
        )
    }
    viewModel<MemoryFileVM> {
        MemoryFileVM(
            memoryId = it[0],
            path = it[1],
            memoryRepository = get(),
        )
    }
    viewModelOf(::TranslatorVM)
    viewModel<ShareHandlerVM> {
        ShareHandlerVM(
            text = it.get(),
            settingsStore = get(),
        )
    }
    viewModelOf(::BackupVM)
    viewModelOf(::QuickStartVM)
    viewModelOf(::ImgGenVM)
    viewModelOf(::MediaCreationSessionsVM)
    viewModel<MediaCreationVM> {
        MediaCreationVM(
            id = it.get(),
            context = get(),
            settingsStore = get(),
            repository = get(),
            service = get(),
            remoteFileStore = get(),
            appScope = get(),
        )
    }
    viewModelOf(::PromptVM)
    viewModelOf(::QuickMessagesVM)
    viewModelOf(::SkillsVM)
    viewModelOf(::SkillDetailVM)
    viewModelOf(::WorkspaceVM)
    viewModel<WorkspaceDetailVM> {
        WorkspaceDetailVM(
            id = it.get(),
            repository = get(),
            terminalSessionManager = get(),
            backgroundShellManager = get(),
        )
    }
    viewModel<WorkspaceSshEditorVM> {
        WorkspaceSshEditorVM(
            id = it.getOrNull(),
            repository = get(),
        )
    }
    viewModelOf(::FavoriteVM)
    viewModelOf(::SearchVM)
    viewModelOf(::StatsVM)
}
