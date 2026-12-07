package com.apkstudio.pro.core

import com.apkstudio.pro.UserError
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
const val T_REF = 1; const val T_STR = 3; const val T_FLOAT = 4; const val T_DEC = 0x10; const val T_HEX = 0x11; const val T_BOOL = 0x12
val ATTR_ID = mapOf("label" to 0x01010001, "icon" to 0x01010002, "name" to 0x01010003, "debuggable" to 0x0101000f,
    "exported" to 0x01010010, "minSdkVersion" to 0x0101020c, "versionCode" to 0x0101021b, "versionName" to 0x0101021c,
    "targetSdkVersion" to 0x01010270, "maxSdkVersion" to 0x01010271, "allowBackup" to 0x01010280, "required" to 0x0101028e,
    "extractNativeLibs" to 0x010104ea, "usesCleartextTraffic" to 0x010104ec)
private val COMP = setOf("activity", "activity-alias", "service", "receiver", "provider")
private val PKG_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

class LeOut {
    private val bo = ByteArrayOutputStream()
    fun i(v: Int) { bo.write(v); bo.write(v shr 8); bo.write(v shr 16); bo.write(v shr 24) }
    fun s(v: Int) { bo.write(v); bo.write(v shr 8) }
    fun b(v: Int) { bo.write(v) }
    fun raw(a: ByteArray) = bo.write(a)
    fun size() = bo.size()
    fun bytes(): ByteArray = bo.toByteArray()
}

class Pool(val strings: MutableList<String>, val utf8: Boolean, val flags: Int, val styleCount: Int, val styleOffsets: ByteArray, val styleData: ByteArray)

object PoolIO {
    fun parse(bb: ByteBuffer, p: Int): Pool {
        val hs = bb.getShort(p + 2).toInt() and 0xFFFF; val size = bb.getInt(p + 4)
        val sc = bb.getInt(p + 8); val stc = bb.getInt(p + 12); val flags = bb.getInt(p + 16)
        val ss = bb.getInt(p + 20); val sts = bb.getInt(p + 24)
        val utf8 = (flags and 0x100) != 0
        val list = ArrayList<String>(sc)
        for (k in 0 until sc) {
            val off = bb.getInt(p + hs + 4 * k)
            list += if (utf8) readUtf8(bb, p + ss + off) else readUtf16(bb, p + ss + off)
        }
        val so = ByteArray(stc * 4); for (k in so.indices) so[k] = bb.get(p + hs + 4 * sc + k)
        val sd = if (stc > 0 && sts > 0) ByteArray(size - sts).also { for (k in it.indices) it[k] = bb.get(p + sts + k) } else ByteArray(0)
        return Pool(list, utf8, flags, stc, so, sd)
    }
    private fun readUtf16(bb: ByteBuffer, pos: Int): String {
        var l = bb.getShort(pos).toInt() and 0xFFFF; var p = pos + 2
        if ((l and 0x8000) != 0) { l = ((l and 0x7FFF) shl 16) or (bb.getShort(p).toInt() and 0xFFFF); p += 2 }
        val a = ByteArray(l * 2); for (k in a.indices) a[k] = bb.get(p + k)
        return String(a, Charsets.UTF_16LE)
    }
    private fun readUtf8(bb: ByteBuffer, pos: Int): String {
        var p = pos
        var b0 = bb.get(p).toInt() and 0xFF; p += if ((b0 and 0x80) != 0) 2 else 1
        b0 = bb.get(p).toInt() and 0xFF
        val l: Int
        if ((b0 and 0x80) != 0) { l = ((b0 and 0x7F) shl 8) or (bb.get(p + 1).toInt() and 0xFF); p += 2 } else { l = b0; p += 1 }
        val a = ByteArray(l); for (k in a.indices) a[k] = bb.get(p + k)
        return String(a, Charsets.UTF_8)
    }
    private fun len8(o: LeOut, n: Int) { if (n > 0x7F) { o.b((n shr 8) or 0x80); o.b(n and 0xFF) } else o.b(n) }
    fun write(pl: Pool, utf8: Boolean = pl.utf8): ByteArray {
        val data = LeOut(); val offs = IntArray(pl.strings.size)
        pl.strings.forEachIndexed { k, s ->
            offs[k] = data.size()
            if (utf8) { val u = s.toByteArray(Charsets.UTF_8); len8(data, s.length); len8(data, u.size); data.raw(u); data.b(0) }
            else { val n = s.length; if (n > 0x7FFF) { data.s(0x8000 or (n shr 16)); data.s(n and 0xFFFF) } else data.s(n); data.raw(s.toByteArray(Charsets.UTF_16LE)); data.s(0) }
        }
        while (data.size() % 4 != 0) data.b(0)
        val sc = pl.strings.size; val hs = 28
        val stringsStart = hs + 4 * sc + pl.styleOffsets.size
        val stylesStart = if (pl.styleCount > 0) stringsStart + data.size() else 0
        val total = stringsStart + data.size() + pl.styleData.size
        val o = LeOut()
        o.s(1); o.s(hs); o.i(total); o.i(sc); o.i(pl.styleCount)
        o.i((pl.flags and 1.inv() and 0x100.inv()) or (if (utf8) 0x100 else 0)); o.i(stringsStart); o.i(stylesStart)
        offs.forEach { o.i(it) }; o.raw(pl.styleOffsets); o.raw(data.bytes()); o.raw(pl.styleData)
        return o.bytes()
    }
}

sealed class Ev
class NsStart(val prefix: String?, val uri: String?) : Ev()
class NsEnd(val prefix: String?, val uri: String?) : Ev()
class ElStart(var ns: String?, var name: String, val attrs: MutableList<Attr>) : Ev()
class ElEnd(var ns: String?, var name: String) : Ev()
class TextEv(val text: String) : Ev()
class Attr(var ns: String?, var name: String, var resId: Int, var type: Int, var data: Int, var str: String?) {
    fun text(): String = when (type) {
        T_STR -> str ?: ""
        T_BOOL -> if (data != 0) "true" else "false"
        T_DEC -> data.toString()
        T_HEX -> "0x" + Integer.toHexString(data)
        T_REF -> "@0x" + Integer.toHexString(data)
        2 -> "?0x" + Integer.toHexString(data)
        T_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
        else -> str ?: ("0x" + Integer.toHexString(data))
    }
    fun check(t: String) { Attr(ns, name, resId, type, data, str).setFromText(t) }
    fun setFromText(t: String) {
        when (type) {
            T_STR -> str = t
            T_BOOL -> data = when (t.trim().lowercase()) { "true" -> -1; "false" -> 0; else -> throw UserError("Boolean harus true/false") }
            T_DEC -> data = t.trim().toIntOrNull() ?: throw UserError("Harus bilangan bulat")
            T_HEX -> data = t.trim().removePrefix("0x").toLongOrNull(16)?.toInt() ?: throw UserError("Harus hex, mis. 0x1f")
            T_REF -> data = t.trim().removePrefix("@").removePrefix("0x").toLongOrNull(16)?.toInt() ?: throw UserError("Referensi: @0x7f...")
            T_FLOAT -> data = java.lang.Float.floatToIntBits(t.trim().toFloatOrNull() ?: throw UserError("Harus bilangan desimal"))
            else -> throw UserError("Tipe 0x${type.toString(16)} belum bisa diedit")
        }
    }
}

fun ElStart.attr(n: String, ns: String? = ANDROID_NS): Attr? = attrs.firstOrNull { it.name == n && (ns == null || it.ns == ns) }
fun ElStart.put(n: String, type: Int, data: Int, str: String?, ns: String? = ANDROID_NS) {
    val a = attr(n, ns)
    if (a != null) { a.type = type; a.data = data; a.str = str } else attrs += Attr(ns, n, if (ns == ANDROID_NS) ATTR_ID[n] ?: 0 else 0, type, data, str)
}
fun ElStart.setStr(n: String, v: String, ns: String? = ANDROID_NS) = put(n, T_STR, 0, v, ns)
fun ElStart.setInt(n: String, v: Int) = put(n, T_DEC, v, null)
fun ElStart.setBool(n: String, v: Boolean) = put(n, T_BOOL, if (v) -1 else 0, null)

class Comp(val kind: String, val name: String, val exported: Boolean?, val launcher: Boolean)

class Axml(val events: MutableList<Ev>) {

    fun first(n: String): ElStart? = events.firstOrNull { it is ElStart && it.name == n } as ElStart?

    private fun depthEls(): List<Pair<Int, ElStart>> {
        val r = ArrayList<Pair<Int, ElStart>>(); var d = 0
        for (e in events) { if (e is ElStart) { d++; r += d to e } else if (e is ElEnd) d-- }
        return r
    }
    fun permissions(): List<String> = depthEls().filter { it.first == 2 && it.second.name.startsWith("uses-permission") }
        .mapNotNull { it.second.attr("name")?.str }

    fun launcherActivities(): List<ElStart> {
        val out = ArrayList<ElStart>(); var cur: ElStart? = null; var d = 0
        for (e in events) when (e) {
            is ElStart -> {
                d++
                if (d == 3 && e.name in COMP) cur = e
                val c = cur
                if (e.name == "category" && c != null && e.attr("name")?.str == "android.intent.category.LAUNCHER" && c !in out) out += c
            }
            is ElEnd -> { if (d == 3) cur = null; d-- }
            else -> {}
        }
        return out
    }

    fun components(): List<Comp> {
        val l = launcherActivities().toSet()
        return depthEls().filter { it.first == 3 && it.second.name in COMP }.map { (_, e) ->
            Comp(e.name, e.attr("name")?.str ?: "?", e.attr("exported")?.let { it.data != 0 }, e in l)
        }
    }

    private fun removeElement(start: Int) {
        var d = 0; var j = start
        while (j < events.size) { val e = events[j]; if (e is ElStart) d++ else if (e is ElEnd) { d--; if (d == 0) break }; j++ }
        for (k in j downTo start) events.removeAt(k)
    }

    fun addPermission(name: String) {
        if (!Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$").matches(name)) throw UserError("Nama izin tidak valid, contoh: android.permission.CAMERA")
        if (name in permissions()) throw UserError("Izin sudah ada")
        var idx = events.indexOfFirst { it is ElStart && it.name == "application" }
        if (idx < 0) idx = events.indexOfLast { it is ElEnd && it.name == "manifest" }
        events.add(idx, ElEnd(null, "uses-permission"))
        events.add(idx, ElStart(null, "uses-permission", mutableListOf(Attr(ANDROID_NS, "name", ATTR_ID["name"]!!, T_STR, 0, name))))
    }

    fun removePermission(name: String) {
        val i = events.indexOfFirst { it is ElStart && it.name.startsWith("uses-permission") && it.attr("name")?.str == name }
        if (i < 0) throw UserError("Izin tidak ditemukan"); removeElement(i)
    }

    fun setExported(kind: String, name: String, v: Boolean) {
        val e = depthEls().firstOrNull { it.first == 3 && it.second.name == kind && it.second.attr("name")?.str == name }?.second
            ?: throw UserError("Komponen tidak ditemukan"); e.setBool("exported", v)
    }

    fun applyGeneral(min: Int?, tgt: Int?, dbg: Boolean, backup: Boolean, clear: Boolean, extract: Boolean) {
        if (min != null || tgt != null) {
            val u = first("uses-sdk") ?: throw UserError("Elemen <uses-sdk> tidak ada di manifest")
            min?.let { u.setInt("minSdkVersion", it) }; tgt?.let { u.setInt("targetSdkVersion", it) }
        }
        val a = first("application") ?: throw UserError("Elemen <application> tidak ada")
        a.setBool("debuggable", dbg); a.setBool("allowBackup", backup); a.setBool("usesCleartextTraffic", clear); a.setBool("extractNativeLibs", extract)
    }

    private fun fixCls(a: Attr, old: String) {
        if (a.type != T_STR) return
        val s = a.str ?: return
        a.str = when { s.startsWith(".") -> old + s; s.isNotEmpty() && !s.contains('.') -> "$old.$s"; else -> s }
    }

    fun applyIdentity(newPkg: String, label: String, vName: String, vCode: Int, expand: Boolean) {
        if (!PKG_RE.matches(newPkg)) throw UserError("Nama paket tidak valid")
        val m = first("manifest") ?: throw UserError("Elemen <manifest> tidak ada")
        val old = m.attr("package", null)?.str ?: throw UserError("Atribut package tidak ada")
        if (newPkg != old && expand) {
            for (e in events) if (e is ElStart) {
                if (e.name in COMP || e.name == "application" || e.name == "instrumentation") {
                    e.attr("name")?.let { fixCls(it, old) }
                    for (n in listOf("targetActivity", "backupAgent", "manageSpaceActivity", "parentActivityName")) e.attr(n)?.let { fixCls(it, old) }
                }
                if (e.name == "provider") e.attr("authorities")?.let { a ->
                    a.str = a.str?.split(";")?.joinToString(";") { if (it == old || it.startsWith("$old.")) newPkg + it.removePrefix(old) else it }
                }
                if (e.name == "permission" || e.name == "uses-permission") e.attr("name")?.let { a ->
                    val s = a.str ?: ""; if (s.startsWith("$old.")) a.str = newPkg + s.removePrefix(old)
                }
            }
        }
        m.setStr("package", newPkg, null); m.setStr("versionName", vName); m.setInt("versionCode", vCode)
        val app = first("application") ?: throw UserError("Elemen <application> tidak ada")
        app.setStr("label", label)
        for (a in launcherActivities()) if (a.attr("label") != null) a.setStr("label", label)
    }

    fun setAttrs(idx: Int, tag: String, values: List<String>) {
        val e = events.getOrNull(idx) as? ElStart
        if (e == null || e.name != tag || e.attrs.size != values.size) throw UserError("Manifest berubah; buka ulang daftar elemen")
        e.attrs.forEachIndexed { k, a -> if (a.text() != values[k]) a.setFromText(values[k]) }
    }

    fun toXml(): String {
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        val pfx = HashMap<String, String>(); val pend = ArrayList<NsStart>(); var d = 0
        fun p(ns: String?) = if (ns == null) "" else (pfx[ns]?.let { "$it:" } ?: "")
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        var i = 0
        while (i < events.size) {
            when (val e = events[i]) {
                is NsStart -> { if (e.uri != null) pfx[e.uri] = e.prefix ?: ""; pend += e }
                is ElStart -> {
                    sb.append("  ".repeat(d)).append('<').append(p(e.ns)).append(e.name)
                    for (n in pend) sb.append(" xmlns:").append(n.prefix).append("=\"").append(n.uri).append('"')
                    pend.clear()
                    for (a in e.attrs) sb.append(' ').append(p(a.ns)).append(a.name).append("=\"").append(esc(a.text())).append('"')
                    if (events.getOrNull(i + 1) is ElEnd) { sb.append("/>\n"); i++ } else { sb.append(">\n"); d++ }
                }
                is ElEnd -> { d--; sb.append("  ".repeat(maxOf(d, 0))).append("</").append(p(e.ns)).append(e.name).append(">\n") }
                is TextEv -> sb.append("  ".repeat(d)).append(esc(e.text)).append('\n')
                is NsEnd -> {}
            }
            i++
        }
        return sb.toString()
    }

    fun toBytes(): ByteArray {
        val list = ArrayList<String>(); val idx = HashMap<String, Int>()
        fun add(s: String?): Int = if (s == null) -1 else idx.getOrPut(s) { list.add(s); list.size - 1 }
        fun sv(a: Attr): String? = if (a.type == T_STR) (a.str ?: "") else a.str
        val ids = LinkedHashMap<String, Int>()
        for (e in events) if (e is ElStart) for (a in e.attrs) if (a.resId != 0) ids.putIfAbsent(a.name, a.resId)
        ids.keys.forEach { add(it) }
        for (e in events) when (e) {
            is NsStart -> { add(e.prefix); add(e.uri) }
            is NsEnd -> { add(e.prefix); add(e.uri) }
            is ElStart -> { add(e.ns); add(e.name); e.attrs.forEach { a -> add(a.ns); add(a.name); add(sv(a)) } }
            is ElEnd -> { add(e.ns); add(e.name) }
            is TextEv -> add(e.text)
        }
        val body = LeOut()
        fun head(type: Int, size: Int) { body.s(type); body.s(16); body.i(size); body.i(1); body.i(-1) }
        for (e in events) when (e) {
            is NsStart -> { head(0x100, 24); body.i(add(e.prefix)); body.i(add(e.uri)) }
            is NsEnd -> { head(0x101, 24); body.i(add(e.prefix)); body.i(add(e.uri)) }
            is ElStart -> {
                head(0x102, 36 + 20 * e.attrs.size); body.i(add(e.ns)); body.i(add(e.name))
                body.s(20); body.s(20); body.s(e.attrs.size); body.s(0); body.s(0); body.s(0)
                for (a in e.attrs) {
                    val si = add(sv(a))
                    body.i(add(a.ns)); body.i(add(a.name)); body.i(si); body.s(8); body.b(0); body.b(a.type); body.i(if (a.type == T_STR) si else a.data)
                }
            }
            is ElEnd -> { head(0x103, 24); body.i(add(e.ns)); body.i(add(e.name)) }
            is TextEv -> { head(0x104, 28); body.i(add(e.text)); body.s(8); body.b(0); body.b(0); body.i(0) }
        }
        val pool = PoolIO.write(Pool(list, false, 0, 0, ByteArray(0), ByteArray(0)), false)
        val res = LeOut()
        if (ids.isNotEmpty()) { res.s(0x180); res.s(8); res.i(8 + 4 * ids.size); ids.values.forEach { res.i(it) } }
        val o = LeOut()
        o.s(3); o.s(8); o.i(8 + pool.size + res.size() + body.size()); o.raw(pool); o.raw(res.bytes()); o.raw(body.bytes())
        return o.bytes()
    }

    companion object {
        fun parse(b: ByteArray): Axml {
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            if (b.size < 8 || bb.getShort(0).toInt() != 3) throw UserError("Bukan binary XML (AXML) yang valid")
            var p = bb.getShort(2).toInt() and 0xFFFF
            var strings: List<String> = emptyList(); var resMap = IntArray(0)
            val ev = ArrayList<Ev>()
            fun s(i: Int): String? = if (i < 0 || i >= strings.size) null else strings[i]
            while (p + 8 <= b.size) {
                val type = bb.getShort(p).toInt() and 0xFFFF
                val hs = bb.getShort(p + 2).toInt() and 0xFFFF
                val size = bb.getInt(p + 4)
                if (size < 8 || p + size > b.size) throw UserError("Struktur AXML rusak")
                when (type) {
                    0x0001 -> strings = PoolIO.parse(bb, p).strings
                    0x0180 -> { val n = (size - hs) / 4; resMap = IntArray(n) { bb.getInt(p + hs + it * 4) } }
                    0x0100 -> ev += NsStart(s(bb.getInt(p + 16)), s(bb.getInt(p + 20)))
                    0x0101 -> ev += NsEnd(s(bb.getInt(p + 16)), s(bb.getInt(p + 20)))
                    0x0102 -> {
                        val aStart = bb.getShort(p + 24).toInt() and 0xFFFF; val aSize = bb.getShort(p + 26).toInt() and 0xFFFF
                        val cnt = bb.getShort(p + 28).toInt() and 0xFFFF
                        val attrs = ArrayList<Attr>()
                        for (k in 0 until cnt) {
                            val a = p + 16 + aStart + k * aSize
                            val ni = bb.getInt(a + 4); val raw = bb.getInt(a + 8)
                            val t = bb.get(a + 15).toInt() and 0xFF; val data = bb.getInt(a + 16)
                            attrs += Attr(s(bb.getInt(a)), s(ni) ?: "", if (ni in resMap.indices) resMap[ni] else 0, t,
                                if (t == T_STR) 0 else data, if (t == T_STR) (s(data) ?: s(raw)) else s(raw))
                        }
                        ev += ElStart(s(bb.getInt(p + 16)), s(bb.getInt(p + 20)) ?: "", attrs)
                    }
                    0x0103 -> ev += ElEnd(s(bb.getInt(p + 16)), s(bb.getInt(p + 20)) ?: "")
                    0x0104 -> ev += TextEv(s(bb.getInt(p + 16)) ?: "")
                }
                p += size
            }
            if (ev.none { it is ElStart }) throw UserError("AXML tidak berisi elemen")
            return Axml(ev)
        }
    }
}
