/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.di

import android.content.Context
import com.re.rikkahub.DCarter.data.files.ChatDraftStore
import com.re.rikkahub.DCarter.data.files.FileFolders
import com.re.rikkahub.DCarter.data.files.FilesManager
import com.re.rikkahub.DCarter.data.repository.ConversationRepository
import com.re.rikkahub.DCarter.data.repository.FavoriteRepository
import com.re.rikkahub.DCarter.data.repository.FilesRepository
import com.re.rikkahub.DCarter.data.repository.FolderRepository
import com.re.rikkahub.DCarter.data.repository.GenMediaRepository
import com.re.rikkahub.DCarter.data.repository.MediaCreationRepository
import com.re.rikkahub.DCarter.data.repository.MemoryRepository
import com.re.rikkahub.DCarter.data.repository.TranslationHistoryRepository
import com.re.rikkahub.DCarter.data.repository.WorkspaceRepository
import com.re.rikkahub.DCarter.data.skills.SkillManager
import com.re.rikkahub.DCarter.data.sync.importer.DeepSeekMigrator
import me.rerere.workspace.ProotShellRunner
import me.rerere.workspace.RootfsInstaller
import me.rerere.workspace.WorkspaceBindMount
import me.rerere.workspace.WorkspaceManager
import me.rerere.workspace.ssh.SshConnectionPool
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.io.File

val repositoryModule = module {
    single {
        ConversationRepository(get(), get(), get(), get(), get(), get(), get())
    }

    single {
        FolderRepository(get(), get())
    }

    single {
        MemoryRepository(get())
    }

    single {
        TranslationHistoryRepository(get())
    }

    single {
        GenMediaRepository(get())
    }

    single {
        MediaCreationRepository(context = get(), database = get(), dao = get(), json = get())
    }

    single {
        FilesRepository(get())
    }

    single {
        FavoriteRepository(get())
    }

    single {
        val context: Context = get()
        WorkspaceManager(
            baseDir = File(context.filesDir, "workspaces"),
            shellRunner = ProotShellRunner(
                nativeLibraryDir = File(context.applicationInfo.nativeLibraryDir),
            ),
            // 同一份挂载表同时用于 PRoot 的 -b 参数 (命令执行与终端)、文件工具的路径解析和写入审批, 避免多处漂移
            bindMounts = listOf(
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.SKILLS).apply { mkdirs() },
                    target = "/skills",
                    writable = true,
                ),
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.BUILTIN_SKILLS).apply { mkdirs() },
                    target = "/builtin_skills",
                ),
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() },
                    target = "/tool_outputs",
                ),
                WorkspaceBindMount(
                    source = File(context.filesDir, FileFolders.UPLOAD).apply { mkdirs() },
                    target = "/upload",
                ),
            ),
        )
    }

    single {
        RootfsInstaller(get())
    }

    single {
        SshConnectionPool()
    } onClose { it?.close() }

    single {
        WorkspaceRepository(get(), get(), get(), get(), get())
    }

    single {
        FilesManager(get(), get(), get())
    }

    single {
        ChatDraftStore(get(), get())
    }

    single {
        SkillManager(get(), get())
    }

    single {
        DeepSeekMigrator(get(), get(), get(), get())
    }
}
