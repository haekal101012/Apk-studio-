package com.apkstudio.pro.core

import com.apkstudio.pro.UserError
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Arsc {
    class Table(val raw: ByteArray, val pool: Pool, val poolSize: Int)
    private val fileLike = Regex("^\\S+/\\S+\\.(png|webp|jpe?g|gif|xml|ttf|otf|ogg|mp3|wav|mp4|json|bin)$", RegexOption.IGNORE_CASE)

    fun parse(b: ByteArray): Table {
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        if (b.size < 24 || bb.getShort(0).toInt() != 2 || bb.getShort(12).toInt() != 1) throw UserError("resources.arsc tidak valid")
        val ps = bb.getInt(16)
        if (ps <= 0 || 12 + ps > b.size) throw UserError("resources.arsc rusak")
        return Table(b, PoolIO.parse(bb, 12), ps)
    }

    fun rebuild(t: Table): ByteArray {
        val o = LeOut()
        o.raw(t.raw.copyOfRange(0, 12)); o.raw(PoolIO.write(t.pool)); o.raw(t.raw.copyOfRange(12 + t.poolSize, t.raw.size))
        val r = o.bytes(); ByteBuffer.wrap(r).order(ByteOrder.LITTLE_ENDIAN).putInt(4, r.size); return r
    }

    fun editable(t: Table, i: Int) = i >= t.pool.styleCount && !fileLike.matches(t.pool.strings[i])

    fun replaceAll(t: Table, find: String, with: String, ic: Boolean): Int {
        var n = 0
        for (i in t.pool.strings.indices) {
            val s = t.pool.strings[i]
            if (editable(t, i) && s.contains(find, ic)) { t.pool.strings[i] = s.replace(find, with, ic); n++ }
        }
        return n
    }
}
