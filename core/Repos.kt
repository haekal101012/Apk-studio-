package com.apkstudio.pro.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import com.apkstudio.pro.UserError
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID
import java.util.zip.ZipFile

private const val MAX_APK = 500L * 1024 * 1024

fun File.writeAtomic(text: String) {
    val t = File(parentFile, "$name.tmp"); t.writeText(text)
    Files.move(t.toPath(), toPath(), REPLACE_EXISTING)
}

data class Project(
    val id: String, val name: String, val pkg: String, val versionName: String,
    val versionCode: Long, val label: String, val createdAt: Long
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("pkg", pkg)
        .put("vn", versionName).put("vc", versionCode).put("label", label).put("t", createdAt)
    companion object {
        fun from(j: JSONObject) = Project(j.getString("id"), j.getString("name"), j.optString("pkg"),
            j.optString("vn"), j.optLong("vc"), j.optString("label"), j.optLong("t"))
    }
}

class ProjectRepo(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("studio", Context.MODE_PRIVATE)
    val root = File(ctx.filesDir, "projects").apply { mkdirs() }
    val items = mutableStateListOf<Project>()
    val currentId = mutableStateOf(prefs.getString("cur", null))
    val rev = mutableIntStateOf(0)

    init { reload() }

    val current: Project? get() = items.firstOrNull { it.id == currentId.value }
    fun dir(id: String) = File(root, id)
    fun source(id: String) = File(dir(id), "source.apk")
    fun work(id: String) = File(dir(id), "work.apk")
    fun prev(id: String) = File(dir(id), "work.prev.apk")
    fun outDir(id: String) = File(dir(id), "out").apply { mkdirs() }

    fun select(id: String?) { currentId.value = id; prefs.edit().putString("cur", id).apply() }

    fun reload() {
        val list = root.listFiles()?.mapNotNull { d ->
            runCatching { Project.from(JSONObject(File(d, "project.json").readText())) }.getOrNull()
        }?.sortedByDescending { it.createdAt } ?: emptyList()
        items.clear(); items.addAll(list)
        if (current == null) select(items.firstOrNull()?.id)
    }

    fun save(p: Project) {
        dir(p.id).mkdirs()
        File(dir(p.id), "project.json").writeAtomic(p.toJson().toString())
        val i = items.indexOfFirst { it.id == p.id }
        if (i >= 0) items[i] = p else items.add(0, p)
    }

    fun delete(id: String) {
        dir(id).deleteRecursively(); items.removeAll { it.id == id }
        if (currentId.value == id) select(items.firstOrNull()?.id)
    }

    fun importApk(uri: Uri): Project {
        val cr = ctx.contentResolver
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "app.apk"
        val tmp = File(ctx.cacheDir, "import.tmp")
        try {
            var total = 0L
            val input = cr.openInputStream(uri) ?: throw UserError("Tidak dapat membuka berkas yang dipilih")
            input.use { i -> tmp.outputStream().use { o ->
                val b = ByteArray(1 shl 16)
                while (true) {
                    val r = i.read(b); if (r < 0) break
                    total += r
                    if (total > MAX_APK) throw UserError("Berkas terlalu besar (maks 500 MB)")
                    o.write(b, 0, r)
                }
            } }
            if (total < 100) throw UserError("Berkas kosong atau terlalu kecil")
            if (ctx.filesDir.usableSpace < total * 2) throw UserError("Ruang penyimpanan tidak cukup")
            tmp.inputStream().use {
                val h = ByteArray(2)
                if (it.read(h) != 2 || h[0] != 'P'.code.toByte() || h[1] != 'K'.code.toByte())
                    throw UserError("Bukan berkas APK/ZIP yang valid")
            }
            try {
                ZipFile(tmp).use { if (it.getEntry("AndroidManifest.xml") == null) throw UserError("AndroidManifest.xml tidak ditemukan — ini bukan APK (mungkin .xapk/.apks)") }
            } catch (e: UserError) { throw e } catch (e: Exception) { throw UserError("ZIP rusak: ${e.message}") }
            val info = ApkInspector.info(ctx, tmp) ?: throw UserError("Android tidak dapat membaca APK ini (rusak atau bukan APK aplikasi)")
            val id = UUID.randomUUID().toString().take(8)
            dir(id).mkdirs()
            Files.move(tmp.toPath(), source(id).toPath(), REPLACE_EXISTING)
            Files.copy(source(id).toPath(), work(id).toPath(), REPLACE_EXISTING)
            val p = Project(id, name.removeSuffix(".apk"), info.pkg, info.versionName, info.versionCode, info.label, System.currentTimeMillis())
            save(p); select(id); rev.intValue++
            return p
        } finally { tmp.delete() }
    }

    fun commit(id: String, edits: Map<String, ByteArray?>) {
        val tmp = File(dir(id), "work.new.apk")
        try {
            ApkRewriter.rewrite(work(id), tmp, edits)
            ApkInspector.info(ctx, tmp) ?: throw UserError("Hasil edit tidak dapat dibaca Android. Perubahan dibatalkan.")
            Files.copy(work(id).toPath(), prev(id).toPath(), REPLACE_EXISTING)
            Files.move(tmp.toPath(), work(id).toPath(), REPLACE_EXISTING)
            refreshMeta(id)
        } finally { tmp.delete() }
    }

    fun undo(id: String) {
        if (!prev(id).exists()) throw UserError("Tidak ada perubahan untuk dibatalkan")
        Files.move(prev(id).toPath(), work(id).toPath(), REPLACE_EXISTING); refreshMeta(id)
    }

    fun resetToSource(id: String) {
        Files.copy(source(id).toPath(), work(id).toPath(), REPLACE_EXISTING); prev(id).delete(); refreshMeta(id)
    }

    private fun refreshMeta(id: String) {
        val info = ApkInspector.info(ctx, work(id))
        items.firstOrNull { it.id == id }?.let { p ->
            if (info != null) save(p.copy(pkg = info.pkg, versionName = info.versionName, versionCode = info.versionCode, label = info.label))
        }
        rev.intValue++
    }
}

data class BuildRecord(
    val id: String, val projectId: String, val projectName: String, val time: Long, val ok: Boolean,
    val signed: Boolean, val key: String, val file: String, val size: Long, val sha: String, val msg: String
)

class HistoryRepo(ctx: Context) {
    private val f = File(ctx.filesDir, "history.json")
    val items = mutableStateListOf<BuildRecord>()
    init {
        runCatching {
            val a = JSONArray(f.readText())
            for (k in 0 until a.length()) {
                val j = a.getJSONObject(k)
                items += BuildRecord(j.getString("id"), j.getString("pid"), j.getString("pn"), j.getLong("t"), j.getBoolean("ok"),
                    j.getBoolean("sg"), j.getString("key"), j.getString("file"), j.getLong("size"), j.getString("sha"), j.getString("msg"))
            }
        }
    }
    private fun save() {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("pid", it.projectId).put("pn", it.projectName).put("t", it.time)
            .put("ok", it.ok).put("sg", it.signed).put("key", it.key).put("file", it.file).put("size", it.size).put("sha", it.sha).put("msg", it.msg)) }
        f.writeAtomic(a.toString())
    }
    fun add(r: BuildRecord) { items.add(0, r); while (items.size > 300) items.removeAt(items.size - 1); save() }
    fun remove(id: String) { items.removeAll { it.id == id }; save() }
    fun clear() { items.clear(); save() }
}
