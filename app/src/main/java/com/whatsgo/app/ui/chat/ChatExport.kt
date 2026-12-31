package com.whatsgo.app.ui.chat

import com.whatsgo.app.core.POLL_MESSAGE_TYPE
import com.whatsgo.app.core.ViewOnceKind
import com.whatsgo.app.core.db.MessageDao
import com.whatsgo.app.core.db.OWN_REACTOR
import com.whatsgo.app.core.splitPollOptions
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal suspend fun exportChatZip(
    output: OutputStream,
    withMedia: Boolean,
    page: suspend (Long, Long) -> List<MessageDao.ExportMessage>,
    reactions: suspend (List<String>) -> List<MessageDao.ExportReaction>
) {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
    fun date(seconds: Long) = format.format(Date(seconds * 1000L))
    fun person(jid: String, name: String?) =
        if (jid == OWN_REACTOR) "You" else name?.takeIf { it.isNotBlank() } ?: jid.substringBefore('@')

    val files = linkedMapOf<File, String>()
    fun attachment(type: String, path: String?, original: String? = null): String {
        if (!withMedia) return "<$type omitted>"
        val file = path?.let(::File)?.takeIf { it.isFile && it.canRead() } ?: return "<$type unavailable>"
        return files.getOrPut(file) {
            val name = original?.takeIf { it.isNotBlank() } ?: file.name
            val safe = name.substringAfterLast('/').replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(120)
            "Media/${files.size + 1}-$safe"
        }
    }

    ZipOutputStream(output.buffered()).use { zip ->
        zip.putNextEntry(ZipEntry("_chat.txt"))
        val writer = zip.bufferedWriter()
        var time = Long.MIN_VALUE
        var position = Long.MIN_VALUE
        while (true) {
            currentCoroutineContext().ensureActive()
            val messages = page(time, position)
            if (messages.isEmpty()) break
            val byMessage = reactions(messages.map { it.messageId }).groupBy { it.messageId }
            for (m in messages) {
                val type = m.mediaType
                val sender = when {
                    type == "system" -> ""
                    m.fromMe -> "You: "
                    else -> "${person(m.senderJid, m.senderName)}: "
                }
                val body = when {
                    m.isDeleted -> "<Message deleted>"
                    ViewOnceKind.fromWireType(type) != null -> "<View once>"
                    type == null || type == "system" -> m.text
                    type == POLL_MESSAGE_TYPE -> (listOf(m.text) + splitPollOptions(m.pollOptions)).joinToString("\n  • ")
                    else -> listOfNotNull(
                        attachment(type, m.mediaLocalPath, m.mediaFileName),
                        m.mediaCaption?.takeIf { it.isNotBlank() }
                    ).joinToString(" ")
                }
                writer.appendLine("[${date(m.timestamp)}] $sender$body")
                if (m.isDeleted) continue
                for (r in byMessage[m.messageId].orEmpty()) {
                    val reaction = r.emoji ?: attachment("sticker", r.stickerPath)
                    writer.appendLine("    [${date(r.timestamp)}] ${person(r.reactorJid, r.name)} reacted: $reaction")
                }
            }
            time = messages.last().timestamp
            position = messages.last().position
        }
        writer.flush()
        zip.closeEntry()
        zip.setLevel(0)
        val context = currentCoroutineContext()
        val buffer = ByteArray(65536)
        for ((file, name) in files) {
            zip.putNextEntry(ZipEntry(name))
            file.inputStream().use { input ->
                while (true) {
                    context.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    zip.write(buffer, 0, count)
                }
            }
            zip.closeEntry()
        }
    }
}
