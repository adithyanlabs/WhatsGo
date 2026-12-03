package com.whatsgo.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.whatsgo.app.core.ChatSession
import com.whatsgo.app.core.PhoneFormatter
import com.whatsgo.app.core.db.AppDatabase
import com.whatsgo.app.ui.user.data.ProfileLocalEdits
import com.whatsgo.app.ui.user.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

class ProfileRepository(
    private val db: AppDatabase,
    private val session: ChatSession,
    context: Context
) {
    private val appContext = context.applicationContext

    val profile: Flow<UserProfile> = db.profileDao().observe().map { row ->
        UserProfile(
            name = row?.name?.takeIf { it.isNotBlank() } ?: "",
            about = row?.about?.takeIf { it.isNotBlank() } ?: "Hey there! I'm using WhatsGo",
            phone = row?.phone?.takeIf { it.isNotBlank() }
                ?.let { runCatching { PhoneFormatter.format(appContext, it) }.getOrDefault(it) } ?: "",
            avatarUri = row?.avatarUri,
            username = row?.username ?: ""
        )
    }

    private suspend fun ensureRow() = db.profileDao().insertIfAbsent()

    suspend fun updateName(name: String) {
        val v = name.trim()
        if (v.isBlank()) return
        ensureRow()
        db.profileDao().updateName(v)
        ProfileLocalEdits.mark(appContext, ProfileLocalEdits.Field.NAME)
        pushNameToServer(v)
    }

    suspend fun updateAbout(about: String) {
        val v = about.trim()
        if (v.isBlank()) return
        ensureRow()
        db.profileDao().updateAbout(v)
        ProfileLocalEdits.mark(appContext, ProfileLocalEdits.Field.ABOUT)
        pushAboutToServer(v)
    }

    /** Copies, center-crops and downsizes the picked image into app storage, then points the profile at it. */
    suspend fun updateAvatarFromUri(source: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeSquare(source, TARGET_PX)
            val dir = File(appContext.filesDir, "avatars").apply { mkdirs() }
            dir.listFiles { f -> f.name.startsWith("own_") }?.forEach { it.delete() }
            val file = File(dir, "own_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ensureRow()
            db.profileDao().updateAvatar(Uri.fromFile(file).toString())
            ProfileLocalEdits.mark(appContext, ProfileLocalEdits.Field.AVATAR)
            pushAvatarToServer(file)
        }.isSuccess
    }

    // ---- values coming from the server: never override a pending local edit ----

    suspend fun applyServerName(name: String) {
        if (ProfileLocalEdits.isEdited(appContext, ProfileLocalEdits.Field.NAME)) return
        ensureRow()
        db.profileDao().updateName(name)
    }

    suspend fun applyServerAbout(about: String) {
        if (ProfileLocalEdits.isEdited(appContext, ProfileLocalEdits.Field.ABOUT)) return
        ensureRow()
        db.profileDao().updateAbout(about)
    }

    suspend fun applyServerAvatar(url: String) {
        if (ProfileLocalEdits.isEdited(appContext, ProfileLocalEdits.Field.AVATAR)) return
        ensureRow()
        db.profileDao().updateAvatar(url)
    }

    /** Your WhatsApp username; "" clears it. There is no way to edit it from here. */
    suspend fun applyServerUsername(username: String) {
        ensureRow()
        db.profileDao().updateUsername(username)
    }

    // ---- server sync (via ChatSession -> Go engine) ----

    private suspend fun pushNameToServer(name: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                session.setOwnName(name)
            }.onSuccess {
                if (db.profileDao().observe().first()?.name == name) {
                    ProfileLocalEdits.clear(appContext, ProfileLocalEdits.Field.NAME)
                }
            }
        }
    }

    private suspend fun pushAboutToServer(about: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                session.setOwnAbout(about)
            }.onSuccess {
                if (db.profileDao().observe().first()?.about == about) {
                    ProfileLocalEdits.clear(appContext, ProfileLocalEdits.Field.ABOUT)
                }
            }
        }
    }

    private suspend fun pushAvatarToServer(jpeg: File) {
        withContext(Dispatchers.IO) {
            val expectedUri = Uri.fromFile(jpeg).toString()
            runCatching {
                session.setOwnAvatar(jpeg.absolutePath)
            }.onSuccess {
                if (db.profileDao().observe().first()?.avatarUri == expectedUri) {
                    ProfileLocalEdits.clear(appContext, ProfileLocalEdits.Field.AVATAR)
                }
            }
        }
    }

    /** Retry local edits that failed to reach the server after reconnecting. */
    suspend fun retryPendingEdits() {
        val row = db.profileDao().observe().first() ?: return
        if (ProfileLocalEdits.isEdited(appContext, ProfileLocalEdits.Field.NAME) && row.name.isNotBlank()) {
            pushNameToServer(row.name)
        }
        if (ProfileLocalEdits.isEdited(appContext, ProfileLocalEdits.Field.ABOUT) && row.about.isNotBlank()) {
            pushAboutToServer(row.about)
        }
        if (ProfileLocalEdits.isEdited(appContext, ProfileLocalEdits.Field.AVATAR)) {
            val path = row.avatarUri?.let { Uri.parse(it).path }
            path?.let(::File)?.takeIf(File::isFile)?.let { pushAvatarToServer(it) }
        }
    }

    private fun decodeSquare(uri: Uri, target: Int): Bitmap {
        val resolver = appContext.contentResolver
        val raw: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder also applies the photo's EXIF rotation.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val minSide = minOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize((minSide / target).coerceAtLeast(1))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val minSide = minOf(bounds.outWidth, bounds.outHeight)
            val opts = BitmapFactory.Options().apply { inSampleSize = (minSide / target).coerceAtLeast(1) }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: error("Couldn't read image")
        }
        val side = minOf(raw.width, raw.height)
        val square = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
        return if (side > target) Bitmap.createScaledBitmap(square, target, target, true) else square
    }

    private companion object {
        const val TARGET_PX = 640
    }
}
