package com.apkstudio.pro.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.apkstudio.pro.app
import com.apkstudio.pro.core.*
import java.io.File

@Composable
fun ExportScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val p = app.projects.current
    var pending by remember { mutableStateOf<File?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")) { uri ->
        val f = pending; pending = null
        if (uri != null && f != null) app.op("Mengekspor ${f.name}") { ExportTool.copyTo(app, f, uri); "Diekspor: ${f.name}" }
    }
    
    val files = remember(p?.id, app.busy.value, app.history.items.size) {
        if (p == null) emptyList() else (app.projects.outDir(p.id).listFiles()?.filter { it.extension == "apk" }?.sortedByDescending { it.lastModified() } ?: emptyList()) +
            listOf(app.projects.work(p.id), app.projects.source(p.id)).filter { it.exists() }
    }

    Screen("Export Center", onBack) {
        if (p == null) {
            item { Card2 { Text("Belum ada proyek aktif.") } }
            return@Screen
        }
        items(files.size) { i ->
            val f = files[i]
            Card2(f.name) {
                Text("${f.length().mb()} · ${f.lastModified().dt()}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { pending = f; saver.launch(f.name) }) { Text("Simpan") }
                    if (f.name.endsWith(".apk") && f != app.projects.source(p.id)) {
                        Button(onClick = {
                            if (Installer.allowed(ctx)) {
                                app.op("Memasang") { Installer.install(ctx, f); "Membuka installer..." }
                            } else {
                                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).setData(Uri.parse("package:${ctx.packageName}")))
                            }
                        }) { Text("Pasang") }
                    }
                }
            }
        }
    }
}
