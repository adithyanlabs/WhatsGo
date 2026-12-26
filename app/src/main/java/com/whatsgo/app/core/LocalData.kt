package com.whatsgo.app.core

import android.content.Context
import com.whatsgo.app.core.call.CallRecordings
import com.whatsgo.app.core.call.VoicemailGreeting
import java.io.File

private val ENGINE_FILES = listOf("whatsgo.db", "whatsgo.db-shm", "whatsgo.db-wal")
private val DATA_DIRS = listOf("whatsgo.db-history", "media", "stickers", "status_media", "avatars", "avatars_full", "wallpapers")

private fun pendingMarker(context: Context) = File(context.filesDir, "wipe_pending")

internal fun deleteEngineFiles(context: Context) = ENGINE_FILES.forEach { name ->
    val file = File(context.filesDir, name)
    if (file.exists() && !file.delete()) error("Could not delete $name")
}

internal fun deleteDataDirs(context: Context) {
    val dirs = DATA_DIRS.map { File(context.filesDir, it) } +
        listOf(CallRecordings.dir(context), VoicemailGreeting.dir(context))
    val failed = dirs.filter { it.exists() && !it.deleteRecursively() }
    CallRecordings.changed()
    check(failed.isEmpty()) { "Could not delete ${failed.joinToString { it.name }}" }
}

/** Remembers that a logout left files behind. */
internal fun markWipePending(context: Context) {
    pendingMarker(context).createNewFile()
}

/** Deletes what an earlier logout could not, before the engine opens again. */
internal fun finishPendingWipe(context: Context) {
    val marker = pendingMarker(context)
    if (!marker.exists()) return
    val done = listOf(
        runCatching { deleteEngineFiles(context) },
        runCatching { deleteDataDirs(context) },
        runCatching { com.whatsgo.app.core.db.AppDatabase.get(context).clearAllTables() }
    ).all { it.isSuccess }
    if (done) marker.delete()
}
