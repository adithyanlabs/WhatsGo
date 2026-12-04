package com.whatsgo.app.core.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface StickerReactionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(reaction: StickerReactionEntity)

    /** Takes a reaction back: its sender revoked it. */
    @Query("DELETE FROM sticker_reactions WHERE reactionId = :reactionId")
    suspend fun remove(reactionId: String)

    /** Drops the reactions of messages that are being deleted. */
    @Query("DELETE FROM sticker_reactions WHERE targetId IN (:targetIds)")
    suspend fun deleteFor(targetIds: List<String>)
}
