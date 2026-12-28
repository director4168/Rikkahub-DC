/**
 * Copyright © 2026 director_Carter
 * 联系方式: director4168@163.com
 */
package com.re.rikkahub.DCarter.ui.pages.setting

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.re.rikkahub.DCarter.R

/** 作者联系方式底部弹窗：邮箱联系 / QQ 联系 / 复制邮箱 */
@Composable
internal fun AuthorContactSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val toast = { msg: String ->
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            Text(
                text = stringResource(R.string.about_page_author),
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ListItem(
                onClick = {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:director4168@163.com")).apply {
                        putExtra(Intent.EXTRA_SUBJECT, "Rikkahub DCarter改版反馈")
                    }
                    runCatching { context.startActivity(intent) }
                        .onFailure { toast("未找到可用的邮件应用") }
                    onDismiss()
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                supportingContent = { Text("director4168@163.com") },
            ) {
                Text(stringResource(R.string.about_page_contact_email))
            }
            ListItem(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(
                            "mqqapi://card/show_pslcard?src_type=internal&version=1&uin=2705722903&card_type=person&source=qrcode"
                        )
                    )
                    runCatching { context.startActivity(intent) }
                        .onFailure {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("QQ", "2705722903"))
                            toast("未安装 QQ，已复制 QQ 号 2705722903")
                        }
                    onDismiss()
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                supportingContent = { Text("QQ: 2705722903") },
            ) {
                Text(stringResource(R.string.about_page_contact_qq))
            }
            ListItem(
                onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("email", "director4168@163.com"))
                    toast("已复制邮箱 director4168@163.com")
                    onDismiss()
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                supportingContent = { Text("director4168@163.com") },
            ) {
                Text(stringResource(R.string.about_page_copy_email))
            }
        }
    }
}
