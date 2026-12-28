/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.pages.setting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.ui.components.nav.BackButton
import com.re.rikkahub.DCarter.ui.theme.CustomColors

/** 软件内查看开源协议：AGPL-3.0 全文 + 第三方依赖许可清单 */
@Composable
fun SettingLicensePage() {
    val context = LocalContext.current
    val agpl by produceState("") {
        value = runCatching {
            context.assets.open("licenses/LICENSE.txt").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }
    val thirdParty by produceState("") {
        value = runCatching {
            context.assets.open("licenses/THIRD_PARTY_LICENSES.txt").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_page_license)) },
                navigationIcon = { BackButton() },
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("AGPL-3.0") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text(stringResource(R.string.license_page_third_party)) },
                )
            }
            SelectionContainer {
                Text(
                    text = if (tab == 0) agpl else thirdParty,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                )
            }
        }
    }
}
