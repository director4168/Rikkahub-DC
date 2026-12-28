/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.pages.setting

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.re.rikkahub.DCarter.R
import com.re.rikkahub.DCarter.ui.components.nav.BackButton
import com.re.rikkahub.DCarter.ui.theme.CustomColors

/** 赞助页：显示收款码，支持保存到相册/下载目录 */
@Composable
fun SettingDonatePage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bitmap = remember {
        runCatching {
            BitmapFactory.decodeStream(context.assets.open("DSM.png"))
        }.getOrNull()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.donate_page_title)) },
                navigationIcon = { BackButton() },
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.donate_page_title),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                )
            } else {
                Text(
                    text = "DSM.png",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.donate_page_scan_tip),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        val bmp = bitmap ?: return@FilledTonalButton
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { savePngToDownloads(context, bmp) }
                            }
                            val msg = result.fold(
                                onSuccess = { path ->
                                    context.getString(R.string.donate_page_saved) + "\n" + path
                                },
                                onFailure = { e ->
                                    context.getString(R.string.donate_page_save_failed, e.message ?: "")
                                }
                            )
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = bitmap != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.donate_page_save))
                }
                FilledTonalButton(
                    onClick = {
                        val bmp = bitmap ?: return@FilledTonalButton
                        runCatching {
                            val file = java.io.File(context.cacheDir, "donate_qr.png")
                            file.outputStream().use {
                                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                            }
                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file,
                            )
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                android.content.Intent.createChooser(intent, context.getString(R.string.donate_page_share))
                            )
                        }.onFailure { e ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.donate_page_save_failed, e.message ?: ""),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    enabled = bitmap != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.donate_page_share))
                }
            }
        }
    }
}

private fun savePngToDownloads(context: Context, bitmap: android.graphics.Bitmap): String {
    val name = "RikkaHub-DCarter-donate-qr.png"
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore insert returned null")
        resolver.openOutputStream(uri).use { out ->
            checkNotNull(out) { "Cannot open output stream" }
                .use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        Environment.DIRECTORY_DOWNLOADS + "/" + name
    } else {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        val file = java.io.File(dir, name)
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        file.absolutePath
    }
}
