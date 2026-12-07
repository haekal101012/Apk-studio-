package com.apkstudio.pro

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.apkstudio.pro.core.*
import kotlinx.coroutines.*

class UserError(msg: String) : Exception(msg)

class ApkApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var projects: ProjectRepo
    lateinit var history: HistoryRepo
    lateinit var keys: KeyRepo
    val busy = mutableStateOf<String?>(null)
    val message = mutableStateOf<String?>(null)
    val buildLog = mutableStateListOf<String>()

    override fun onCreate() {
        super.onCreate()
        projects = ProjectRepo(this); history = HistoryRepo(this); keys = KeyRepo(this)
    }

    fun op(label: String, block: suspend () -> String?) {
        if (busy.value != null) { message.value = "Tunggu proses \"${busy.value}\" selesai"; return }
        busy.value = label
        scope.launch {
            try { block()?.let { message.value = it } }
            catch (e: UserError) { message.value = e.message }
            catch (e: Throwable) { message.value = "Gagal: ${e.message ?: e.javaClass.simpleName}" }
            finally { busy.value = null }
        }
    }
}

val Context.app: ApkApp get() = applicationContext as ApkApp
