package com.whatsgo.app.core.db

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whatsgo.app.core.db.AppDatabase.Companion.addAppMigrations
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java
    )

    @After fun cleanUp() {
        context.deleteDatabase("migration-early-ten.db")
        context.deleteDatabase("migration-eighteen.db")
        context.deleteDatabase("migration-eleven.db")
        context.deleteDatabase("migration-fifteen.db")
        context.deleteDatabase("migration-fourteen.db")
        context.deleteDatabase("migration-nine.db")
        context.deleteDatabase("migration-nineteen.db")
        context.deleteDatabase("migration-seventeen.db")
        context.deleteDatabase("migration-sixteen.db")
        context.deleteDatabase("migration-thirteen.db")
        context.deleteDatabase("migration-twelve.db")
        context.deleteDatabase("migration-twenty-one.db")
        context.deleteDatabase("migration-twenty-five.db")
        context.deleteDatabase("migration-twenty-four.db")
        context.deleteDatabase("migration-twenty-seven.db")
        context.deleteDatabase("migration-twenty-six.db")
        context.deleteDatabase("migration-twenty-three.db")
        context.deleteDatabase("migration-twenty-two.db")
        context.deleteDatabase("migration-twenty.db")
    }

    @Test fun fourteenKeepsStickersAndAddsTheirSound() {
        helper.createDatabase("migration-fourteen.db", 14).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status, mediaType) VALUES ('sticker14', 'chat', 'sender', '', 1, 0, 0, 'sent', 'sticker')")
            close()
        }
        helper.runMigrationsAndValidate("migration-fourteen.db", 15, true, AppDatabase.MIGRATION_14_15).use { db ->
            db.query("SELECT mediaType, stickerAudio, stickerAudioPath FROM messages WHERE messageId = 'sticker14'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("sticker", cursor.getString(0))
                assertEquals(true, cursor.isNull(1) && cursor.isNull(2))
            }
        }
    }

    @Test fun fifteenKeepsMessagesAndMarksThemUnedited() {
        helper.createDatabase("migration-fifteen.db", 15).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep15', 'chat', 'sender', 'as sent', 1, 1, 1, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-fifteen.db", 16, true, AppDatabase.MIGRATION_15_16).use { db ->
            db.query("SELECT text, isEdited, editSource FROM messages WHERE messageId = 'keep15'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("as sent", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                assertEquals(true, cursor.isNull(2))
            }
        }
    }

    @Test fun sixteenKeepsStickersAndAddsTheirOwnSound() {
        helper.createDatabase("migration-sixteen.db", 16).apply {
            execSQL("INSERT INTO stickers (id, url, directPath, mediaKey, fileEncSha256, fileSha256, fileLength, mimetype, animated, width, height, isFavorite, lastUsed, receivedAt) VALUES ('s16', '', '', x'', x'01', x'', 0, 'image/webp', 0, 512, 512, 1, 0, 1)")
            close()
        }
        helper.runMigrationsAndValidate("migration-sixteen.db", 17, true, AppDatabase.MIGRATION_16_17).use { db ->
            db.query("SELECT isFavorite, soundRef, soundPath FROM stickers WHERE id = 's16'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(true, cursor.isNull(1) && cursor.isNull(2))
            }
        }
    }

    @Test fun seventeenAddsReactionsAndMentions() {
        helper.createDatabase("migration-seventeen.db", 17).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep17', 'chat', 'sender', 'hello', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-seventeen.db", 18, true, AppDatabase.MIGRATION_17_18).use { db ->
            db.execSQL("INSERT INTO reactions (messageId, reactorJid, emoji, timestamp) VALUES ('keep17', 'me', '👍', 2)")
            db.query("SELECT m.text, m.mentions, r.emoji FROM messages m JOIN reactions r ON r.messageId = m.messageId").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("hello", cursor.getString(0))
                assertEquals(true, cursor.isNull(1))
                assertEquals("👍", cursor.getString(2))
            }
        }
    }

    @Test fun eighteenKeepsReceiptsAndAddsPlayedTime() {
        helper.createDatabase("migration-eighteen.db", 18).apply {
            execSQL("INSERT INTO message_receipts (messageId, jid, deliveredAt, readAt) VALUES ('audio', 'person', 10, 20)")
            close()
        }
        helper.runMigrationsAndValidate("migration-eighteen.db", 19, true, AppDatabase.MIGRATION_18_19).use { db ->
            db.query("SELECT deliveredAt, readAt, playedAt FROM message_receipts WHERE messageId = 'audio'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(10L, cursor.getLong(0))
                assertEquals(20L, cursor.getLong(1))
                assertEquals(0L, cursor.getLong(2))
            }
        }
    }

    @Test fun nineteenKeepsChannelsAndAddsTheirSettings() {
        helper.createDatabase("migration-nineteen.db", 19).apply {
            execSQL("INSERT INTO channels (jid, name, description, subscribers, verified, muted) VALUES ('1@newsletter', 'News', '', 5, 0, 1)")
            close()
        }
        helper.runMigrationsAndValidate("migration-nineteen.db", 20, true, AppDatabase.MIGRATION_19_20).use { db ->
            db.query("SELECT name, muted, role, invite, reactions, createdAt FROM channels").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("News", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
                assertEquals("", cursor.getString(2))
                assertEquals("", cursor.getString(3))
                assertEquals("", cursor.getString(4))
                assertEquals(0L, cursor.getLong(5))
            }
        }
    }

    @Test fun twentyAddsLinkPreviews() {
        helper.createDatabase("migration-twenty.db", 20).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep', 'chat', 'sender', 'example.com', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-twenty.db", 21, true, AppDatabase.MIGRATION_20_21).use { db ->
            db.query("SELECT text FROM messages WHERE messageId = 'keep'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("example.com", cursor.getString(0))
            }
            db.query("SELECT COUNT(*) FROM link_previews").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun currentNineKeepsMessagesAfterUpgrade() {
        helper.createDatabase("migration-nine.db", 9).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep9', 'chat', 'sender', 'hello', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate(
            "migration-nine.db", 12, true,
            AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12
        ).use { db ->
            db.query("SELECT text FROM messages WHERE messageId = 'keep9'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("hello", cursor.getString(0))
            }
        }
    }

    @Test fun originalTenKeepsMessagesAfterUpgrade() {
        context.deleteDatabase("migration-early-ten.db")
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("migration-early-ten.db"), null).use { db ->
            createOriginalTenSchema(db)
            db.execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep10', 'chat', 'sender', 'early history', 1, 0, 0, 'sent')")
            db.version = 10
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, "migration-early-ten.db")
            .addAppMigrations()
            .build()
        try {
            assertEquals("early history", runBlocking { db.messageDao().getById("keep10")?.text })
        } finally {
            db.close()
        }
    }

    @Test fun elevenBuildsChatIndexAndTracksWrites() {
        helper.createDatabase("migration-eleven.db", 11).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('old', 'chat', 'sender', 'old text', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-eleven.db", 12, true, AppDatabase.MIGRATION_11_12).use { db ->
            db.query("SELECT latestMessageId FROM chats WHERE chatJid = 'chat'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("old", cursor.getString(0))
            }
            db.execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('new', 'chat', 'sender', 'new text', 2, 0, 0, 'sent')")
            db.query("SELECT latestMessageId FROM chats WHERE chatJid = 'chat'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("new", cursor.getString(0))
            }
            db.execSQL("DELETE FROM messages WHERE messageId = 'new'")
            db.query("SELECT latestMessageId FROM chats WHERE chatJid = 'chat'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("old", cursor.getString(0))
            }
        }
    }

    @Test fun twelveAddsEmptyCallLogAndKeepsMessages() {
        helper.createDatabase("migration-twelve.db", 12).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep12', 'chat', 'sender', 'still here', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-twelve.db", 13, true, AppDatabase.MIGRATION_12_13).use { db ->
            db.query("SELECT text FROM messages WHERE messageId = 'keep12'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("still here", cursor.getString(0))
            }
            db.query("SELECT COUNT(*) FROM call_log").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun thirteenAddsGroupInfoAndClearsTypedUsername() {
        helper.createDatabase("migration-thirteen.db", 13).apply {
            execSQL("INSERT INTO profile (id, name, about, phone, avatarUri, username) VALUES (0, 'Asha', '', '', NULL, 'typed.in.app')")
            close()
        }
        helper.runMigrationsAndValidate("migration-thirteen.db", 14, true, AppDatabase.MIGRATION_13_14).use { db ->
            db.query("SELECT name, username FROM profile").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("Asha", cursor.getString(0))
                assertEquals("", cursor.getString(1))
            }
            db.query("SELECT COUNT(*) FROM group_info").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun twentyOneKeepsStatusesAndMarksThemNotDeleted() {
        helper.createDatabase("migration-twenty-one.db", 21).apply {
            execSQL("INSERT INTO statuses (id, senderJid, senderName, timestamp, fromMe, mediaType, text, backgroundColor, url, directPath, mediaKey, fileEncSHA256, fileSHA256, fileLength, mimetype, thumbnail, localPath, viewed, expiresAt) VALUES ('status', 'sender', 'Name', 1, 0, 'text', 'hello', 0, '', '', X'', X'', X'', 0, '', X'', NULL, 0, 100)")
            close()
        }
        helper.runMigrationsAndValidate("migration-twenty-one.db", 22, true, AppDatabase.MIGRATION_21_22).use { db ->
            db.query("SELECT text, isDeleted FROM statuses WHERE id = 'status'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("hello", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
        }
    }

    // Schema from ddd8f58, when the app declared Room version 10.
    @Test fun twentyTwoKeepsMessagesAndAddsEditHistory() {
        helper.createDatabase("migration-twenty-two.db", 22).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep22', 'chat', 'sender', 'before edits', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-twenty-two.db", 23, true, AppDatabase.MIGRATION_22_23).use { db ->
            db.query("SELECT text FROM messages WHERE messageId = 'keep22'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("before edits", cursor.getString(0))
            }
            db.query("SELECT COUNT(*) FROM message_edits").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun twentyThreeAddsParkedMessages() {
        helper.createDatabase("migration-twenty-three.db", 23).close()
        helper.runMigrationsAndValidate("migration-twenty-three.db", 24, true, AppDatabase.MIGRATION_23_24).use { db ->
            db.query("SELECT COUNT(*) FROM parked_messages").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun twentyFourAddsStickerReactions() {
        helper.createDatabase("migration-twenty-four.db", 24).close()
        helper.runMigrationsAndValidate("migration-twenty-four.db", 25, true, AppDatabase.MIGRATION_24_25).use { db ->
            db.query("SELECT COUNT(*) FROM sticker_reactions").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun twentyFiveKeepsMessagesAndAddsPolls() {
        helper.createDatabase("migration-twenty-five.db", 25).apply {
            execSQL("INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status) VALUES ('keep25', 'chat', 'sender', 'before polls', 1, 0, 0, 'sent')")
            close()
        }
        helper.runMigrationsAndValidate("migration-twenty-five.db", 26, true, AppDatabase.MIGRATION_25_26).use { db ->
            db.query("SELECT text, pollOptions, pollSelectable FROM messages WHERE messageId = 'keep25'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("before polls", cursor.getString(0))
                assertEquals(true, cursor.isNull(1))
                assertEquals(0, cursor.getInt(2))
            }
            db.query("SELECT COUNT(*) FROM poll_votes").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun twentySixKeepsPollsAndStickersAndAddsVoicemails() {
        val name = "migration-twenty-six.db"
        helper.createDatabase(name, 26).use { db ->
            db.execSQL("""INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status, pollOptions, pollSelectable)
                VALUES ('poll', 'chat', 'sender', 'before voicemail', 1, 0, 0, 'sent', '["Yes","No"]', 1)""")
            db.execSQL("INSERT INTO poll_votes (pollId, voterJid, hashes, timestamp) VALUES ('poll', 'voter', '[\"vote-hash\"]', 2)")
            db.execSQL("""INSERT INTO stickers (id, url, directPath, mediaKey, fileEncSha256, fileSha256, fileLength, mimetype, animated, width, height, localPath, isFavorite, lastUsed, receivedAt)
                VALUES ('sticker', '', '', X'', X'', X'', 3, 'image/webp', 0, 10, 10, '/stickers/s.webp', 1, 2, 1)""")
        }
        helper.runMigrationsAndValidate(name, 27, true, AppDatabase.MIGRATION_26_27).use { db ->
            db.query("SELECT text, pollOptions, pollSelectable FROM messages WHERE messageId = 'poll'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("before voicemail", cursor.getString(0))
                assertEquals("[\"Yes\",\"No\"]", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
            }
            db.query("SELECT hashes FROM poll_votes WHERE pollId = 'poll' AND voterJid = 'voter'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("[\"vote-hash\"]", cursor.getString(0))
            }
            db.query("SELECT localPath, isFavorite FROM stickers WHERE id = 'sticker'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("/stickers/s.webp", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
            }
            db.query("SELECT COUNT(*) FROM voicemails").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test fun twentySevenIndexesMediaAndKeepsMediaAndVoicemails() {
        val name = "migration-twenty-seven.db"
        helper.createDatabase(name, 27).use { db ->
            db.execSQL("""INSERT INTO messages (messageId, chatJid, senderJid, text, timestamp, fromMe, isRead, status, mediaType, mediaFileEncSha256, mediaFileSha256, mediaLocalPath)
                VALUES ('media', 'chat', 'sender', '', 1, 0, 0, 'sent', 'image', X'0102', X'0304', '/media/photo.jpg')""")
            db.execSQL("INSERT INTO voicemails (callId, peerJid, path, durationSec, createdAt, heard) VALUES ('call', 'sender', '/voicemails/call.m4a', 12, 2, 1)")
        }
        helper.runMigrationsAndValidate(name, 28, true, AppDatabase.MIGRATION_27_28).use { db ->
            db.query("SELECT mediaType, mediaFileEncSha256, mediaFileSha256, mediaLocalPath FROM messages WHERE messageId = 'media'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("image", cursor.getString(0))
                assertArrayEquals(byteArrayOf(1, 2), cursor.getBlob(1))
                assertArrayEquals(byteArrayOf(3, 4), cursor.getBlob(2))
                assertEquals("/media/photo.jpg", cursor.getString(3))
            }
            db.query("SELECT peerJid, path, durationSec, createdAt, heard FROM voicemails WHERE callId = 'call'").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals("sender", cursor.getString(0))
                assertEquals("/voicemails/call.m4a", cursor.getString(1))
                assertEquals(12, cursor.getInt(2))
                assertEquals(2L, cursor.getLong(3))
                assertEquals(1, cursor.getInt(4))
            }
        }
    }

    private fun createOriginalTenSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages (messageId TEXT NOT NULL, chatJid TEXT NOT NULL, senderJid TEXT NOT NULL, text TEXT NOT NULL, timestamp INTEGER NOT NULL, fromMe INTEGER NOT NULL, isRead INTEGER NOT NULL, quotedId TEXT, quotedText TEXT, quotedSenderJid TEXT, mediaType TEXT, mediaCaption TEXT, mediaMimetype TEXT, mediaUrl TEXT, mediaDirectPath TEXT, mediaKey BLOB, mediaFileEncSha256 BLOB, mediaFileSha256 BLOB, mediaFileLength INTEGER, mediaThumbnail BLOB, mediaLocalPath TEXT, status TEXT NOT NULL, PRIMARY KEY(messageId))")
        db.execSQL("CREATE TABLE profile (id INTEGER NOT NULL, name TEXT NOT NULL, about TEXT NOT NULL, phone TEXT NOT NULL, avatarUri TEXT, username TEXT NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE contacts (jid TEXT NOT NULL, name TEXT NOT NULL, avatarPath TEXT, avatarUpdatedAt INTEGER NOT NULL, PRIMARY KEY(jid))")
        db.execSQL("CREATE TABLE statuses (id TEXT NOT NULL, senderJid TEXT NOT NULL, senderName TEXT NOT NULL, timestamp INTEGER NOT NULL, fromMe INTEGER NOT NULL, mediaType TEXT NOT NULL, text TEXT NOT NULL, backgroundColor INTEGER NOT NULL, url TEXT NOT NULL, directPath TEXT NOT NULL, mediaKey BLOB NOT NULL, fileEncSHA256 BLOB NOT NULL, fileSHA256 BLOB NOT NULL, fileLength INTEGER NOT NULL, mimetype TEXT NOT NULL, thumbnail BLOB NOT NULL, localPath TEXT, viewed INTEGER NOT NULL, expiresAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE INDEX index_statuses_senderJid ON statuses(senderJid)")
        db.execSQL("CREATE INDEX index_statuses_expiresAt ON statuses(expiresAt)")
        db.execSQL("CREATE INDEX index_statuses_fromMe ON statuses(fromMe)")
        db.execSQL("CREATE TABLE status_viewers (`key` TEXT NOT NULL, statusId TEXT NOT NULL, viewerJid TEXT NOT NULL, viewedAt INTEGER NOT NULL, PRIMARY KEY(`key`))")
        db.execSQL("CREATE INDEX index_status_viewers_statusId ON status_viewers(statusId)")
    }
}
