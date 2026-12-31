package com.whatsgo.app.ui.chat

import com.whatsgo.app.core.db.MessageDao.ExportMessage
import com.whatsgo.app.core.db.MessageDao.ExportReaction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class ChatExportTest {
    @get:Rule val folder = TemporaryFolder()

    private val first = ExportMessage(
        1, "a", 100, false, "123@chat", "Ada", "Hello", false,
        null, null, null, null, null
    )

    private fun archive(media: Boolean): Map<String, String> = runBlocking {
        val file = folder.newFile().apply { writeText("data") }
        val image = first.copy(
            position = 2, messageId = "b", fromMe = true, mediaType = "image",
            mediaCaption = "Photo", mediaLocalPath = file.path, mediaFileName = "../photo.jpg"
        )
        val hidden = image.copy(mediaCaption = "secret", mediaLocalPath = folder.newFile().path)
        val bytes = ByteArrayOutputStream()
        exportChatZip(bytes, media, { time, position ->
            when (position) {
                Long.MIN_VALUE -> listOf(first)
                1L -> {
                    assertEquals(first.timestamp, time)
                    listOf(image, hidden.copy(position = 3, messageId = "c", isDeleted = true),
                        hidden.copy(position = 4, messageId = "d", mediaType = "image_once"))
                }
                4L -> emptyList()
                else -> error("Unexpected page")
            }
        }, { ids ->
            if ("a" in ids) listOf(
                ExportReaction("a", 101, "me", null, "❤️", null),
                ExportReaction("a", 102, "456@chat", "Sam", null, file.path)
            ) else emptyList()
        })
        ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            buildMap {
                while (true) {
                    val entry = zip.nextEntry ?: break
                    put(entry.name, zip.readBytes().decodeToString())
                }
            }
        }
    }

    @Test fun textOnlyKeepsReactionsWithTheirMessage() {
        val files = archive(false)
        assertEquals(setOf("_chat.txt"), files.keys)
        val lines = files.getValue("_chat.txt").lines()
        assertTrue(lines[0].endsWith("Ada: Hello"))
        assertTrue(lines[1].endsWith("You reacted: ❤️"))
        assertTrue(lines[2].endsWith("Sam reacted: <sticker omitted>"))
        assertTrue(lines[3].endsWith("You: <image omitted> Photo"))
    }

    @Test fun mediaIsLinkedOnceAndPrivatePayloadsAreExcluded() {
        val files = archive(true)
        assertEquals(2, files.size)
        val path = files.keys.single { it.startsWith("Media/") }
        assertEquals("data", files[path])
        val text = files.getValue("_chat.txt")
        assertTrue(text.contains("Sam reacted: $path"))
        assertTrue(text.contains("You: $path Photo"))
        assertTrue(text.contains("<Message deleted>"))
        assertTrue(text.contains("<View once>"))
        assertFalse(text.contains("secret"))
    }
}
