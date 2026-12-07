package com.apkstudio.pro.core

import android.content.Context
import android.content.pm.PackageManager
import com.android.apksig.ApkSigner
import com.apkstudio.pro.UserError
import java.io.File

object V2Signer {
    fun sign(unsigned: File, signed: File, key: SigningKey) {
        try {
            val signerConfig = ApkSigner.SignerConfig.Builder(
                key.alias,
                key.privateKey,
                listOf(key.cert)
            ).build()

            ApkSigner.Builder(listOf(signerConfig))
                .setInputApk(unsigned)
                .setOutputApk(signed)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .build()
                .sign()
        } catch (e: Exception) {
            throw UserError("Gagal sign APK: ${e.message}")
        }
    }
}

object Signer {
    data class Result(val ok: Boolean, val message: String)

    fun verify(ctx: Context, apk: File): Result {
        return try {
            val pm = ctx.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val info = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: throw UserError("APK tidak valid")
            val si = info.signingInfo
            if (si != null && (si.hasMultipleSigners() || si.apkContentsSigners.isNotEmpty())) {
                Result(true, "Tanda tangan valid (Skema: ${if (si.hasMultipleSigners()) "Multiple" else "Single"})")
            } else {
                Result(false, "APK tidak memiliki tanda tangan")
            }
        } catch (e: Exception) {
            Result(false, "Verifikasi gagal: ${e.message}")
        }
    }
}
