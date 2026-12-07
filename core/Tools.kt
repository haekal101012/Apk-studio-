package com.apkstudio.pro.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.*
import android.net.Uri
import android.os.Build
import androidx.core.content.IntentCompat
import com.apkstudio.pro.ApkApp
import com.apkstudio.pro.UserError
import com.apkstudio.pro.app
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

fun Long.mb(): String = "%.2f MB".format(this / 1048576.0)
fun Long.dt(): String = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date(this))
fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(50).ifBlank { "app" }

object ManifestTool {
    fun load(app: ApkApp, id: String): Axml = ZipFile(app.projects.work(id)).use { z ->
        val e = z.getEntry("AndroidManifest.xml") ?: throw UserError("AndroidManifest.xml hilang")
        Axml.parse(z.getInputStream(e).readBytes())
    }
    fun edit(app: ApkApp, id: String, f: (Axml) -> Unit) {
        val ax = load(app, id); f(ax)
        app.projects.commit(id, mapOf("AndroidManifest.xml" to ax.toBytes()))
    }
}

object ArscTool {
    fun load(app: ApkApp, id: String): Arsc.Table = Arsc.parse(ZipTools.read(app.projects.work(id), "resources.arsc", 200L shl 20))
    fun save(app: ApkApp, id: String, t: Arsc.Table) = app.projects.commit(id, mapOf("resources.arsc" to Arsc.rebuild(t)))
}

object IconTool {
    class Target(val entry: String, val w: Int, val h: Int, val kind: Int)
    private val rx = Regex("^res/(mipmap|drawable)[^/]*/([^/]+)\\.(png|webp)$", RegexOption.IGNORE_CASE)
    private val nameRx = Regex("^(ic_launcher.*|icon|app_icon|appicon|launcher_icon|ic_app)$", RegexOption.IGNORE_CASE)

    fun scan(apk: File): List<Target> = ZipFile(apk).use { z ->
        z.entries().toList().mapNotNull { e ->
            val m = rx.matchEntire(e.name) ?: return@mapNotNull null
            val base = m.groupValues[2]
            if (!nameRx.matches(base) || base.contains("background", true) || base.contains("monochrome", true)) return@mapNotNull null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            z.getInputStream(e).use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth <= 0) return@mapNotNull null
            Target(e.name, o.outWidth, o.outHeight, if (base.contains("foreground", true)) 2 else if (base.contains("round", true)) 1 else 0)
        }.sortedBy { it.entry }
    }

    fun thumb(apk: File, entry: String): Bitmap? = runCatching {
        val b = ZipTools.read(apk, entry, 8L shl 20)
        BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = 2 })
    }.getOrNull()

    fun decode(ctx: Context, uri: Uri): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) throw UserError("Berkas bukan gambar yang didukung (PNG/JPG/WebP)")
        if (minOf(o.outWidth, o.outHeight) < 96) throw UserError("Gambar terlalu kecil (min 96 px)")
        var ss = 1; while (maxOf(o.outWidth, o.outHeight) / ss > 2048) ss *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = ss }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: throw UserError("Gagal membaca gambar")
    }

    fun render(src: Bitmap, t: Target): ByteArray {
        val bmp = Bitmap.createBitmap(t.w, t.h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        val side = minOf(src.width, src.height)
        val sr = Rect((src.width - side) / 2, (src.height - side) / 2, (src.width + side) / 2, (src.height + side) / 2)
        val inner = if (t.kind == 2) 0.62f else 1f
        val dw = t.w * inner; val dh = t.h * inner
        if (t.kind == 1) { val p = Path(); p.addOval(RectF(0f, 0f, t.w.toFloat(), t.h.toFloat()), Path.Direction.CW); c.clipPath(p) }
        c.drawBitmap(src, sr, RectF((t.w - dw) / 2, (t.h - dh) / 2, (t.w + dw) / 2, (t.h + dh) / 2), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val fmt = if (t.entry.endsWith(".webp", true) && Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.PNG
        return ByteArrayOutputStream().also { bmp.compress(fmt, 100, it) }.toByteArray()
    }
}

object BuildPipeline {
    fun run(app: ApkApp, p: Project, key: SigningKey?, log: (String) -> Unit): File {
        val work = app.projects.work(p.id)
        log("Memeriksa work.apk…")
        val info = ApkInspector.info(app, work) ?: throw UserError("work.apk tidak valid")
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val base = "${safe(p.name)}-v${safe(info.versionName)}-$ts"
        val unsigned = File(app.projects.outDir(p.id), "$base-unsigned.apk")
        log("Menyusun ulang APK (resources.arsc tanpa kompresi, selaras 4 byte, tanda tangan lama dibuang)…")
        ApkRewriter.rewrite(work, unsigned, emptyMap())
        if (key == null) { log("Penandatanganan dilewati"); return unsigned }
        val signed = File(unsigned.parentFile, "$base-signed.apk")
        log("Menandatangani: APK Signature Scheme v2…")
        try { V2Signer.sign(unsigned, signed, key) } finally { unsigned.delete() }
        log("Memverifikasi lewat PackageManager…")
        val v = Signer.verify(app, signed); log(v.message)
        if (!v.ok) { signed.delete(); throw UserError("Verifikasi gagal: ${v.message}") }
        return signed
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(i, Intent.EXTRA_INTENT, Intent::class.java)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> c.app.message.value = "Instalasi berhasil"
            else -> c.app.message.value = "Instalasi gagal ($s): ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "-"}"
        }
    }
}

object Installer {
    fun allowed(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()
    fun install(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val sid = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        pi.openSession(sid).use { s ->
            apk.inputStream().use { i -> s.openWrite("base.apk", 0, apk.length()).use { o -> i.copyTo(o); s.fsync(o) } }
            val intent = Intent(ctx, InstallResultReceiver::class.java)
            val pend = PendingIntent.getBroadcast(ctx, sid, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(pend.intentSender)
        }
    }
}

object ExportTool {
    fun copyTo(app: ApkApp, f: File, uri: Uri) {
        if (!f.exists()) throw UserError("Berkas sumber tidak ada")
        val o = app.contentResolver.openOutputStream(uri, "w") ?: throw UserError("Tidak dapat menulis ke tujuan")
        o.use { out -> f.inputStream().use { it.copyTo(out) } }
    }
}

object Backup {
    fun dir(app: ApkApp) = File(app.filesDir, "backups").apply { mkdirs() }
    fun list(app: ApkApp): List<File> = dir(app).listFiles()?.filter { it.extension == "zip" }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun create(app: ApkApp, p: Project, withOut: Boolean): File {
        val f = File(dir(app), "${safe(p.name)}-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.zip")
        val d = app.projects.dir(p.id)
        ZipOutputStream(f.outputStream().buffered()).use { z ->
            fun put(name: String, file: File) { if (!file.exists()) return; z.putNextEntry(ZipEntry(name)); file.inputStream().use { it.copyTo(z) }; z.closeEntry() }
            put("project.json", File(d, "project.json")); put("source.apk", app.projects.source(p.id)); put("work.apk", app.projects.work(p.id))
            if (withOut) app.projects.outDir(p.id).listFiles()?.filter { it.isFile }?.forEach { put("out/${it.name}", it) }
        }
        return f
    }

    fun validate(zip: File) {
        try {
            ZipFile(zip).use { z -> if (z.getEntry("project.json") == null || z.getEntry("work.apk") == null) throw UserError("Bukan berkas backup APK Studio Pro") }
        } catch (e: UserError) { throw e } catch (e: Exception) { throw UserError("Berkas backup rusak: ${e.message}") }
    }

    fun restore(app: ApkApp, zip: File): Project {
        validate(zip)
        val id = UUID.randomUUID().toString().take(8); val d = app.projects.dir(id); d.mkdirs(); val base = d.canonicalPath
        try {
            ZipFile(zip).use { z ->
                for (e in z.entries()) {
                    if (e.isDirectory) continue
                    val allowed = e.name == "project.json" || e.name == "source.apk" || e.name == "work.apk" || e.name.startsWith("out/")
                    if (!allowed) continue
                    val t = File(d, e.name)
                    if (!t.canonicalPath.startsWith(base + File.separator)) throw UserError("Entri tidak aman: ${e.name}")
                    t.parentFile?.mkdirs(); z.getInputStream(e).use { i -> t.outputStream().use { i.copyTo(it) } }
                }
            }
            val old = Project.from(JSONObject(File(d, "project.json").readText()))
            val info = ApkInspector.info(app, app.projects.work(id)) ?: throw UserError("APK di dalam backup rusak")
            if (!app.projects.source(id).exists()) app.projects.work(id).copyTo(app.projects.source(id))
            val p = old.copy(id = id, name = old.name + " (pulihan)", pkg = info.pkg, versionName = info.versionName,
                versionCode = info.versionCode, label = info.label, createdAt = System.currentTimeMillis())
            app.projects.save(p); app.projects.select(id); app.projects.rev.intValue++
            return p
        } catch (e: Throwable) { d.deleteRecursively(); throw e }
    }
}
