package com.apkstudio.pro.core

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import com.apkstudio.pro.UserError
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

private fun ByteBuffer.s(v: Int): ByteBuffer = putShort(v.toShort())
private fun ByteBuffer.i(v: Long): ByteBuffer = putInt(v.toInt())
private fun le(n: Int, f: ByteBuffer.() -> Unit): ByteArray = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).also(f).array()

fun sha256(f: File): String {
    val md = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 16)
    f.inputStream().use { while (true) { val r = it.read(b); if (r < 0) break; md.update(b, 0, r) } }
    return md.digest().joinToString("") { "%02x".format(it) }
}

class AlignedZipWriter(private val out: OutputStream) {
    private class Rec(val name: ByteArray, val method: Int, val flags: Int, val crc: Long, val cs: Long, val us: Long, val off: Long)
    private val recs = ArrayList<Rec>()
    private var pos = 0L
    private fun w(b: ByteArray) { out.write(b); pos += b.size }

    fun addBytes(name: String, d: ByteArray, store: Boolean) {
        val crc = if (store) CRC32().also { it.update(d) }.value else 0L
        addStream(name, ByteArrayInputStream(d), store, crc, d.size.toLong())
    }

    fun addStream(name: String, input: InputStream, store: Boolean, crc: Long, size: Long) {
        val nb = name.toByteArray(Charsets.UTF_8); val off = pos
        if (store) {
            val align = if (name.endsWith(".so")) 4096 else 4
            val pad = ((align - ((pos + 30 + nb.size) % align)) % align).toInt()
            w(le(30) { i(0x04034b50L); s(20); s(0x0800); s(0); s(0); s(0x21); i(crc); i(size); i(size); s(nb.size); s(pad) })
            w(nb); w(ByteArray(pad))
            var n = 0L; val buf = ByteArray(1 shl 16)
            while (true) { val r = input.read(buf); if (r < 0) break; out.write(buf, 0, r); n += r }
            pos += n
            if (n != size) throw IOException("Ukuran entri $name tidak cocok ($n ≠ $size)")
            recs += Rec(nb, 0, 0x0800, crc, size, size, off)
        } else {
            w(le(30) { i(0x04034b50L); s(20); s(0x0808); s(8); s(0); s(0x21); i(0); i(0); i(0); s(nb.size); s(0) }); w(nb)
            val def = Deflater(Deflater.DEFAULT_COMPRESSION, true)
            val c = CRC32(); var us = 0L; var cs = 0L
            val buf = ByteArray(1 shl 16); val ob = ByteArray(1 shl 16)
            try {
                while (true) {
                    val r = input.read(buf); if (r < 0) break
                    c.update(buf, 0, r); us += r; def.setInput(buf, 0, r)
                    while (!def.needsInput()) { val n = def.deflate(ob); if (n > 0) { out.write(ob, 0, n); pos += n } }
                }
                def.finish()
                while (!def.finished()) { val n = def.deflate(ob); if (n > 0) { out.write(ob, 0, n); pos += n } }
                cs = def.bytesWritten
            } finally { def.end() }
            w(le(16) { i(0x08074b50L); i(c.value); i(cs); i(us) })
            recs += Rec(nb, 8, 0x0808, c.value, cs, us, off)
        }
    }

    fun finish() {
        if (recs.size > 65535) throw UserError("Terlalu banyak entri ZIP")
        val cdOff = pos
        for (r in recs) {
            w(le(46) { i(0x02014b50L); s(20); s(20); s(r.flags); s(r.method); s(0); s(0x21); i(r.crc); i(r.cs); i(r.us)
                s(r.name.size); s(0); s(0); s(0); s(0); i(0); i(r.off) })
            w(r.name)
        }
        val cdSize = pos - cdOff
        w(le(22) { i(0x06054b50L); s(0); s(0); s(recs.size); s(recs.size); i(cdSize); i(cdOff); s(0) })
        out.flush()
    }
}

object ApkRewriter {
    private val sig = Regex("^META-INF/[^/]+\\.(SF|RSA|DSA|EC)$|^META-INF/MANIFEST\\.MF$", RegexOption.IGNORE_CASE)
    fun isSignature(n: String) = sig.matches(n)
    private fun store(n: String, was: Boolean) = was || n == "resources.arsc"

    fun rewrite(src: File, dst: File, edits: Map<String, ByteArray?>) {
        val tmp = File(dst.parentFile, dst.name + ".tmp")
        try {
            ZipFile(src).use { zf ->
                BufferedOutputStream(FileOutputStream(tmp), 1 shl 16).use { bo ->
                    val w = AlignedZipWriter(bo); val done = HashSet<String>()
                    for (e in zf.entries()) {
                        val n = e.name
                        if (e.isDirectory || isSignature(n) || !done.add(n)) continue
                        if (edits.containsKey(n)) { edits[n]?.let { w.addBytes(n, it, store(n, e.method == ZipEntry.STORED)) }; continue }
                        val st = store(n, e.method == ZipEntry.STORED)
                        var crc = e.crc; var size = e.size
                        if (st && (crc < 0 || size < 0)) {
                            val c = CRC32(); var k = 0L; val b = ByteArray(1 shl 16)
                            zf.getInputStream(e).use { s -> while (true) { val r = s.read(b); if (r < 0) break; c.update(b, 0, r); k += r } }
                            crc = c.value; size = k
                        }
                        zf.getInputStream(e).use { w.addStream(n, it, st, crc, size) }
                    }
                    for ((n, d) in edits) if (d != null && n !in done) w.addBytes(n, d, store(n, false))
                    w.finish()
                }
            }
            Files.move(tmp.toPath(), dst.toPath(), REPLACE_EXISTING)
        } finally { tmp.delete() }
    }
}

data class ZEntry(val name: String, val size: Long, val csize: Long)

object ZipTools {
    fun list(f: File): List<ZEntry> = ZipFile(f).use { z ->
        z.entries().toList().filter { !it.isDirectory }.map { ZEntry(it.name, it.size, it.compressedSize) }.sortedBy { it.name }
    }
    fun read(f: File, name: String, max: Long = 64L shl 20): ByteArray = ZipFile(f).use { z ->
        val e = z.getEntry(name) ?: throw UserError("Entri $name tidak ada")
        if (e.size > max) throw UserError("Entri terlalu besar untuk dibuka di memori")
        z.getInputStream(e).readBytes()
    }
    fun copyEntry(f: File, name: String, out: OutputStream) = ZipFile(f).use { z ->
        val e = z.getEntry(name) ?: throw UserError("Entri $name tidak ada")
        z.getInputStream(e).use { it.copyTo(out) }
    }
}

class ApkInfo(
    val pkg: String, val versionName: String, val versionCode: Long, val label: String, val minSdk: Int, val targetSdk: Int,
    val permissions: List<String>, val icon: Bitmap?, val size: Long, val entries: Int, val dex: Int, val abis: List<String>, val components: Int
)

object ApkInspector {
    fun info(ctx: Context, f: File): ApkInfo? {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val pi = try { pm.getPackageArchiveInfo(f.absolutePath, flags) } catch (e: Exception) { null } ?: return null
        val ai = pi.applicationInfo ?: return null
        ai.sourceDir = f.absolutePath; ai.publicSourceDir = f.absolutePath
        val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName)
        val icon = runCatching { ai.loadIcon(pm).toBitmap(96, 96) }.getOrNull()
        var n = 0; var dex = 0; val abis = sortedSetOf<String>()
        runCatching { ZipFile(f).use { z -> for (e in z.entries()) {
            n++
            if (Regex("classes\\d*\\.dex").matches(e.name)) dex++
            if (e.name.startsWith("lib/")) e.name.split('/').getOrNull(1)?.let { abis += it }
        } } }
        val comps = (pi.activities?.size ?: 0) + (pi.services?.size ?: 0) + (pi.receivers?.size ?: 0) + (pi.providers?.size ?: 0)
        return ApkInfo(pi.packageName, pi.versionName ?: "", PackageInfoCompat.getLongVersionCode(pi), label,
            ai.minSdkVersion, ai.targetSdkVersion, pi.requestedPermissions?.toList() ?: emptyList(), icon, f.length(), n, dex, abis.toList(), comps)
    }
}
