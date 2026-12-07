package com.apkstudio.pro.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apkstudio.pro.app
import com.apkstudio.pro.core.Project

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(title: String, onBack: (() -> Unit)?, content: LazyListScope.() -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title) }, navigationIcon = { if (onBack != null) TextButton(onClick = onBack) { Text("‹ Kembali") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
fun ProjectScreen(title: String, onBack: () -> Unit, body: LazyListScope.(Project) -> Unit) {
    val p = LocalContext.current.app.projects.current
    Screen(title, onBack) {
        if (p == null) item { Card2 { Text("Belum ada proyek aktif. Impor APK di modul APK Manager lebih dulu.") } } else body(p)
    }
}

@Composable
fun Card2(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            content()
        }
    }
}

@Composable
fun Field(v: String, on: (String) -> Unit, label: String, err: String? = null, kb: KeyboardType = KeyboardType.Text, single: Boolean = true, enabled: Boolean = true) {
    OutlinedTextField(v, on, Modifier.fillMaxWidth(), enabled = enabled, label = { Text(label) }, isError = err != null,
        supportingText = { err?.let { Text(it) } }, singleLine = single, keyboardOptions = KeyboardOptions(keyboardType = kb))
}

@Composable
fun Kv(k: String, v: String) { Column { Text(k, style = MaterialTheme.typography.labelMedium); Text(v, style = MaterialTheme.typography.bodyMedium) } }

@Composable
fun Confirm(title: String, text: String, onOk: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onOk) { Text("Lanjutkan") } }, dismissButton = { TextButton(onDismiss) { Text("Batal") } })
}
