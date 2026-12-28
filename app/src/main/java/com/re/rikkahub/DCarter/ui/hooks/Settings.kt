/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.re.rikkahub.DCarter.data.datastore.Settings
import com.re.rikkahub.DCarter.data.datastore.SettingsStore
import org.koin.compose.koinInject

@Composable
fun rememberUserSettingsState(): State<Settings> {
    val store = koinInject<SettingsStore>()
    return store.settingsFlow.collectAsStateWithLifecycle(
        initialValue = Settings.dummy(),
    )
}
