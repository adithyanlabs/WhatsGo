package com.whatsgo.app.push

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import com.whatsgo.app.R
import com.whatsgo.app.core.background.BACKGROUND_MESSAGES_KEY
import com.whatsgo.app.core.background.ConnectionService
import com.whatsgo.app.core.background.PUSH_MESSAGES_KEY
import com.whatsgo.app.data.SettingsRepository
import com.whatsgo.app.di.appContainer
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal const val PUSH_TAG = "WhatsGoPush"
internal const val WHATSAPP_SENDER = "293955441834"
private const val PREFS = "whatsgo_push"
private const val AUTO_PREFS = "whatsgo_push_auto"
private const val TRIED = "tried"
private const val ENABLED = "enabled"
private const val USER_DISABLED = "user_disabled"
private const val TOKEN_HASH = "token_hash"
private const val UPLOADED_AT = "uploaded_at"
private const val UPLOAD_INTERVAL_MILLIS = 24 * 60 * 60 * 1000L
private const val CONNECT_TIMEOUT_MILLIS = 60_000L

object PushSetup {
    val supported = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val generation = AtomicInteger()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun autoPrefs(context: Context) = context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE)

    internal fun isEnabled(context: Context) = supported && prefs(context).getBoolean(ENABLED, false)

    fun enableForCalls(context: Context, userAction: Boolean) = run(context.applicationContext) { app ->
        if (!supported || isEnabled(app) || prefs(app).getBoolean(USER_DISABLED, false)) return@run
        val auto = autoPrefs(app)
        if (!userAction && auto.getBoolean(TRIED, false)) return@run
        val session = appContainer(app).sessionManager.opened() ?: return@run
        if (!session.acceptsAccountData || !session.isLoggedIn()) return@run
        auto.edit().putBoolean(TRIED, true).apply()
        PushLog.write(app, "push for calls: turning on")
        turnOn(app)
    }

    fun enable(context: Context) = run(context.applicationContext) { app ->
        if (!isEnabled(app)) turnOn(app)
    }

    private suspend fun turnOn(app: Context) {
        withContext(Dispatchers.Main) { Toast.makeText(app, R.string.push_setting_up, Toast.LENGTH_SHORT).show() }
        runCatching { register(app, force = true) }
            .onSuccess {
                currentCoroutineContext().ensureActive()
                prefs(app).edit().putBoolean(ENABLED, true).remove(USER_DISABLED).apply()
                val settings = SettingsRepository(app)
                settings.setBoolean(BACKGROUND_MESSAGES_KEY, false)
                settings.setBoolean(PUSH_MESSAGES_KEY, true)
                ConnectionService.stop(app)
                PushLog.write(app, "push turned on")
            }
            .onFailure {
                currentCoroutineContext().ensureActive()
                autoPrefs(app).edit().remove(TRIED).apply()
                PushLog.write(app, "push setup failed: ${it.message}")
                withContext(Dispatchers.Main) {
                    Toast.makeText(app, R.string.push_setup_failed, Toast.LENGTH_LONG).show()
                }
            }
    }

    fun disable(context: Context) = run(context.applicationContext) { app ->
        val wasEnabled = isEnabled(app)
        prefs(app).edit().clear().putBoolean(USER_DISABLED, true).apply()
        PushRetry.cancel(app)
        SettingsRepository(app).setBoolean(PUSH_MESSAGES_KEY, false)
        if (wasEnabled) unregister(app)
    }

    fun refresh(context: Context) = run(context.applicationContext) { app ->
        if (!isEnabled(app)) return@run
        runCatching { register(app, force = false) }
            .onFailure { PushLog.write(app, "push refresh failed: ${it.message}") }
    }

    suspend fun forget(context: Context) {
        val app = context.applicationContext
        generation.incrementAndGet()
        scope.coroutineContext[Job]?.children?.forEach { it.cancel() }
        PushRetry.cancel(app)
        mutex.withLock {
            val wasEnabled = isEnabled(app) || prefs(app).contains(TOKEN_HASH)
            val cleared = prefs(app).edit().clear().commit()
            val autoCleared = autoPrefs(app).edit().remove(TRIED).commit()
            if (wasEnabled) {
                // Queue deletion before a relink can register a replacement token.
                scope.launch(start = CoroutineStart.UNDISPATCHED) { mutex.withLock { unregister(app) } }
            }
            check(cleared && autoCleared) { "Could not clear push registration preferences" }
        }
    }

    private fun run(context: Context, work: suspend (Context) -> Unit) {
        val startedIn = generation.get()
        scope.launch { mutex.withLock { if (generation.get() == startedIn) work(context) } }
    }

    private suspend fun register(context: Context, force: Boolean) {
        val session = checkNotNull(appContainer(context).sessionManager.opened()) { "not linked" }
        check(session.acceptsAccountData && session.isLoggedIn()) { "not linked" }
        val reply = ask(context, delete = false)
        val token = reply.getString("registration_id")
        check(!token.isNullOrEmpty()) { "Google refused: ${reply.getString("error") ?: "no token"}" }
        val hash = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val prefs = prefs(context)
        val age = System.currentTimeMillis() - prefs.getLong(UPLOADED_AT, 0L)
        if (!force && hash == prefs.getString(TOKEN_HASH, null) && age in 0 until UPLOAD_INTERVAL_MILLIS) return
        session.reconnectIfNeeded()
        withTimeout(CONNECT_TIMEOUT_MILLIS) {
            session.connectionState.first { it.state == "connected" || it.state == "logged_out" }
        }
        check(session.acceptsAccountData && session.isLoggedIn()) { "not linked" }
        session.registerPushToken(token)
        currentCoroutineContext().ensureActive()
        prefs.edit().putString(TOKEN_HASH, hash).putLong(UPLOADED_AT, System.currentTimeMillis()).apply()
        PushLog.write(context, "token registered with WhatsApp")
    }

    private suspend fun unregister(context: Context) {
        runCatching { ask(context, delete = true) }
            .onSuccess { reply ->
                val error = reply.getString("error")
                PushLog.write(
                    context,
                    if (error != null) "token deletion refused: $error"
                    else "token deletion returned no error: reply=${reply.keySet().sorted()}"
                )
            }
            .onFailure { PushLog.write(context, "token deletion failed: ${it.message}") }
    }

    private suspend fun ask(context: Context, delete: Boolean): Bundle {
        val request = Bundle().apply {
            putString("sender", WHATSAPP_SENDER)
            putString("subtype", WHATSAPP_SENDER)
            putString("scope", "GCM")
            if (delete) putString("delete", "1")
        }
        return PlayServicesRegistration.send(context, request)
    }
}
