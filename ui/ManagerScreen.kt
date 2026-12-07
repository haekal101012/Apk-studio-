package com.apkstudio.pro.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apkstudio.pro.app
import com.apkstudio.pro.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ManagerScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current; val app = ctx.app; val repo = app.projects
    var del by remember { mutableStateOf<Project?>(null) }
    var reset by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.op("Mengimpor APK") { val p = repo.importApk(uri); "Diimpor: ${p.label} (${p.pkg})" }
    }
    val cur = repo.current; val rev = repo.rev.intValue
    val info by produceState<ApkInfo?>(null, cur?.id, rev) {
        value = cur?.let { c -> withContext(Dispatchers.IO) { ApkInspector.info(ctx, repo.work(c.id)) } }
    }
    val hash by produceState("…", cur?.id, rev) {
        value = cur?.let { c -> withContext(Dispatchers.IO) { sha256(repo.work(c.id)) } } ?: "-"
    }
    Screen("APK Manager", onBack) {
        item {
            Card2("Impor APK") {
                Text("Pilih berkas .apk lewat Storage Access Framework. Salinan disimpan di penyimpanan internal aplikasi.")
                Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Impor APK") }
            }
        }
        item { Text("Proyek (${repo.items.size})", style = MaterialTheme.typography.titleMedium) }
        items(repo.items.size) { i ->
            val p = repo.items[i]
            Card(Modifier.fillMaxWidth().clickable { repo.select(p.id) }) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = p.id == cur?.id, onClick = { repo.select(p.id) })
                    Column(Modifier.weight(1f)) { Text(p.label); Text("${p.pkg} · v${p.versionName}", style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = { del = p }) { Text("Hapus") }
                }
            }
        }
        if (cur != null) {
            item {
                Card2("Info: ${cur.name}") {
                    val i = info
                    if (i == null) Text("Membaca APK…") else {
                        i.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(56.dp)) }
                        Kv("Nama aplikasi", i.label); Kv("Paket", i.pkg); Kv("Versi", "${i.versionName} (${i.versionCode})")
                        Kv("SDK", "min ${i.minSdk} · target ${i.targetSdk}"); Kv("Ukuran", i.size.mb()); Kv("SHA-256 (work.apk)", hash)
                        Kv("Isi", "${i.entries} berkas · ${i.dex} dex · ABI: ${i.abis.joinToString().ifBlank { "-" }}")
                        Kv("Komponen", i.components.toString()); Kv("Izin (${i.permissions.size})", i.permissions.joinToString("\n").ifBlank { "-" })
                    }
                }
            }
            item {
                Card2("Versi kerja") {
                    Text("Semua editor mengubah work.apk. source.apk (asli) tidak pernah diubah.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { app.op("Membatalkan") { repo.undo(cur.id); "Perubahan terakhir dibatalkan" } },
                        enabled = repo.prev(cur.id).exists() || rev >= 0 && repo.prev(cur.id).exists()) { Text("Batalkan perubahan terakhir") }
                    OutlinedButton(onClick = { reset = true }) { Text("Reset ke APK asli") }
                }
            }
        }
    }
    del?.let { d -> Confirm("Hapus proyek?", "\"${d.name}\" beserta hasil build-nya akan dihapus permanen.", { app.op("Menghapus") { repo.delete(d.id); "Proyek dihapus" }; del = null }, { del = null }) }
    if (reset && cur != null) Confirm("Reset ke APK asli?", "Semua perubahan pada work.apk dibuang.", { app.op("Reset") { repo.resetToSource(cur.id); "work.apk dikembalikan ke asli" }; reset = false }, { reset = false })
}

private val PKG_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

@Composable
fun IdentityScreen(onBack: () -> Unit) = ProjectScreen("APK Identity Editor", onBack) { p ->
    item(key = "${p.id}-${p.pkg}-${p.versionCode}-${p.label}") { IdentityForm(p) }
}

@Composable
private fun IdentityForm(p: Project) {
    val app = LocalContext.current.app
    var pkg by remember { mutableStateOf(p.pkg) }; var label by remember { mutableStateOf(p.label) }
    var vn by remember { mutableStateOf(p.versionName) }; var vc by remember { mutableStateOf(p.versionCode.toString()) }
    var expand by remember { mutableStateOf(true) }; var confirm by remember { mutableStateOf(false) }
    val e1 = if (!PKG_RE.matches(pkg)) "Format tidak valid, contoh: com.contoh.app" else null
    val e2 = if (label.isBlank()) "Tidak boleh kosong" else if (label.length > 60) "Maks 60 karakter" else null
    val e3 = if (vn.isBlank()) "Tidak boleh kosong" else null
    val e4 = if (vc.toLongOrNull()?.let { it in 1..2100000000L } != true) "Bilangan 1 – 2.100.000.000" else null
    val ok = listOf(e1, e2, e3, e4).all { it == null }
    fun apply() = app.op("Menerapkan identitas") {
        ManifestTool.edit(app, p.id) { it.applyIdentity(pkg.trim(), label.trim(), vn.trim(), vc.toInt(), expand) }; "Identitas diperbarui"
    }
    Card2("Identitas aplikasi") {
        Field(pkg, { pkg = it }, "Nama paket", e1); Field(label, { label = it }, "Nama aplikasi", e2)
        Field(vn, { vn = it }, "Versi (versionName)", e3); Field(vc, { vc = it }, "Kode versi (versionCode)", e4, KeyboardType.Number)
        Row(Modifier.clickable { expand = !expand }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(expand, { expand = it }); Text("Perbarui nama kelas relatif, authorities & izin kustom", Modifier.weight(1f))
        }
        Button(onClick = { if (pkg.trim() != p.pkg) confirm = true else apply() }, enabled = ok) { Text("Terapkan") }
        Text("Nama aplikasi diisi sebagai teks literal di manifest. Mengganti paket tidak mengubah kode dex: aplikasi yang membaca nama paket lama secara hardcode bisa error.",
            style = MaterialTheme.typography.bodySmall)
    }
    if (confirm) Confirm("Ganti nama paket?", "Aplikasi akan dianggap aplikasi BARU oleh Android (data & update lama tidak terhubung).", { confirm = false; apply() }, { confirm = false })
}

@Composable
fun IconScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current; val app = ctx.app; val p = app.projects.current; val rev = app.projects.rev.intValue
    var uri by remember { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) uri = it }
    val targets by produceState(emptyList<IconTool.Target>(), p?.id, rev) {
        value = p?.let { q -> withContext(Dispatchers.IO) { runCatching { IconTool.scan(app.projects.work(q.id)) }.getOrDefault(emptyList()) } } ?: emptyList()
    }
    val chosen = remember(targets) { mutableStateListOf<String>().apply { addAll(targets.map { it.entry }) } }
    val img by produceState<Result<Bitmap>?>(null, uri) {
        value = null; value = uri?.let { u -> withContext(Dispatchers.IO) { runCatching { IconTool.decode(ctx, u) } } }
    }
    Screen("Icon Editor", onBack) {
        if (p == null) { item { Card2 { Text("Belum ada proyek aktif.") } }; return@Screen }
        item {
            Card2("Gambar baru") {
                Button(onClick = { pick.launch(arrayOf("image/*")) }) { Text("Pilih gambar (PNG/JPG/WebP)") }
                img?.getOrNull()?.let { Image(it.asImageBitmap(), null, Modifier.size(96.dp)) }
                img?.exceptionOrNull()?.let { Text(it.message ?: "Gambar tidak valid", color = MaterialTheme.colorScheme.error) }
                Text("Gambar dipotong persegi dari tengah. Ikon *_round dibulatkan; *_foreground adaptif dikecilkan ke area aman.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Text("Ikon terdeteksi (${targets.size})", style = MaterialTheme.typography.titleMedium) }
        if (targets.isEmpty()) item { Text("Tidak ada ikon terdeteksi. Nama resource mungkin di-obfuscate; ganti manual lewat Resource Editor.") }
        items(targets.size) { i ->
            val t = targets[i]
            val th by produceState<Bitmap?>(null, t.entry, rev) { value = withContext(Dispatchers.IO) { IconTool.thumb(app.projects.work(p.id), t.entry) } }
            Row(Modifier.fillMaxWidth().clickable { if (t.entry in chosen) chosen.remove(t.entry) else chosen.add(t.entry) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(t.entry in chosen, { if (it) chosen.add(t.entry) else chosen.remove(t.entry) })
                th?.let { Image(it.asImageBitmap(), null, Modifier.size(40.dp)) }
                Column(Modifier.padding(start = 8.dp)) { Text(t.entry.removePrefix("res/"), style = MaterialTheme.typography.bodyMedium); Text("${t.w}×${t.h}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        item {
            val bmp = img?.getOrNull()
            Button(enabled = bmp != null && chosen.isNotEmpty(), onClick = {
                app.op("Mengganti ikon") {
                    val edits = targets.filter { it.entry in chosen }.associate { it.entry to IconTool.render(bmp!!, it) }
                    app.projects.commit(p.id, edits); "${edits.size} ikon diganti"
                }
            }) { Text("Terapkan ke ${chosen.size} berkas") }
        }
    }
}
