package com.apkstudio.pro.core

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.mutableStateListOf
import com.android.apksig.ApkSigner
import com.apkstudio.pro.UserError
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.UUID

data class KeyEntry(val id: String, val label: String, val kind: String, val algo: String, val createdAt: Long, val fingerprint: String)
class SigningKey(val alias: String, val label: String, val kind: String, val algo: String, val privateKey: PrivateKey, val cert: X509Certificate)

class KeyRepo(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("keys", Context.MODE_PRIVATE)
    val items = mutableStateListOf<KeyEntry>()

    init {
        runCatching {
            val a = JSONArray(prefs.getString("list", "[]"))
            for (k in 0 until a.length()) {
                val j = a.getJSONObject(k)
                items += KeyEntry(j.getString("id"), j.getString("label"), j.getString("kind"), j.getString("algo"), j.getLong("t"), j.getString("fp"))
            }
        }
    }

    private fun save() {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("label", it.label).put("kind", it.kind).put("algo", it.algo).put("t", it.createdAt).put("fp", it.fingerprint)) }
        prefs.edit().putString("list", a.toString()).apply()
    }

    fun load(key: KeyEntry, pass: CharArray): SigningKey {
        val ks = KeyStore.getInstance(key.kind).apply {
            if (key.kind == "P12") {
                val f = File(ctx.filesDir, "keys/${key.id}.p12")
                f.inputStream().use { load(it, pass) }
            } else {
                load(null)
            }
        }
        val alias = key.id
        val p = ks.getKey(alias, pass) as PrivateKey
        val c = ks.getCertificate(alias) as X509Certificate
        return SigningKey(alias, key.label, key.kind, key.algo, p, c)
    }

    fun createAndroid(label: String, cn: String, years: Int, ec: Boolean): KeyEntry {
        throw UserError("Fitur create Android Keystore butuh library cert generator (BouncyCastle).")
    }

    fun importP12(bytes: ByteArray, pass: CharArray, label: String): KeyEntry {
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(bytes.inputStream(), pass)
        val alias = ks.aliases().nextElement() ?: throw UserError("Keystore kosong")
        val cert = ks.getCertificate(alias) as X509Certificate
        val fp = cert.encoded.let { java.security.MessageDigest.getInstance("SHA-256").digest(it).joinToString(":") { "%02X".format(it) } }
        val id = UUID.randomUUID().toString().take(8)
        val f = File(ctx.filesDir, "keys/$id.p12").apply { parentFile?.mkdirs() }
        f.writeBytes(bytes)
        val e = KeyEntry(id, label, "P12", "RSA", System.currentTimeMillis(), fp)
        items.add(e); save()
        return e
    }

    fun delete(key: KeyEntry) {
        items.removeAll { it.id == key.id }
        File(ctx.filesDir, "keys/${key.id}.p12").delete()
        save()
    }
}
