package com.whatsgo.app.ui.user

import androidx.compose.runtime.saveable.rememberSaveable

import com.whatsgo.app.ui.components.LocalPhotoViewer
import com.whatsgo.app.ui.chat.ViewerAction
import androidx.compose.material.icons.filled.CameraAlt

import com.whatsgo.app.R

import androidx.compose.ui.res.stringResource

import com.whatsgo.app.di.appViewModel

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whatsgo.app.ui.user.components.*
import com.whatsgo.app.ui.components.PersonPhotoContent
import com.whatsgo.app.ui.components.PhotoViewerDialog
import com.whatsgo.app.ui.components.SquareCropDialog
import com.whatsgo.app.core.copyUriToCacheFile
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ProfileSettingsScreen(
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit, // back is handled by the hosting overlay
    viewModel: ProfileViewModel = appViewModel()
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val savingAvatar by viewModel.isSavingAvatar.collectAsStateWithLifecycle()
    var editingField by remember { mutableStateOf<String?>(null) }
    var showPhoto by rememberSaveable { mutableStateOf(false) }

    var cropPath by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // the picked photo is copied first, then cropped; nothing changes until you confirm the crop
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { copyUriToCacheFile(context, uri, "jpg") }
            if (path != null) cropPath = path
            else Toast.makeText(context, resources.getString(R.string.ui_couldn_t_use_that_photo), Toast.LENGTH_SHORT).show()
        }
    }
    val pickPhoto = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    when (editingField) {
        "name" -> ProfileEditDialog(
            title = stringResource(R.string.ui_your_name), currentValue = profile.name,
            hint = stringResource(R.string.ui_enter_your_name), maxLength = 30,
            onSave = { viewModel.updateName(it) },
            onDismiss = { editingField = null }
        )
        "about" -> ProfileEditDialog(
            title = stringResource(R.string.ui_about), currentValue = profile.about,
            hint = stringResource(R.string.ui_tell_us_about_yourself), maxLength = 140,
            onSave = { viewModel.updateAbout(it) },
            onDismiss = { editingField = null }
        )
    }

    if (showPhoto && !profile.avatarUri.isNullOrBlank()) {
        val avatar = profile.avatarUri!!
        val localPath = remember(avatar) {
            android.net.Uri.parse(avatar).takeIf { it.scheme == "file" || it.scheme == null }?.path
        }
        if (localPath != null) {
            // a photo you just picked: the JPEG is already in app storage
            LocalPhotoViewer(
                path = localPath,
                title = profile.name.ifBlank { null },
                onDismiss = { showPhoto = false },
                actions = listOf(
                    ViewerAction(Icons.Filled.CameraAlt, stringResource(R.string.ui_change)) { showPhoto = false; pickPhoto() }
                )
            )
        } else {
            // the photo from your account is a server URL: download it like any contact's photo
            val ownJid = viewModel.ownJid
            PhotoViewerDialog(onDismiss = { showPhoto = false }) {
                PersonPhotoContent(ownJid, profile.name, null, onDismiss = { showPhoto = false })
            }
        }
    }

    cropPath?.let { path ->
        fun close() {
            File(path).delete()
            cropPath = null
        }
        SquareCropDialog(
            path, stringResource(R.string.ui_set_profile_photo),
            onCropped = { viewModel.updateAvatar(it); close() }, onDismiss = { close() }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 120.dp)
    ) {
        Spacer(Modifier.height(16.dp))

        ProfileHero(
            avatarUri = profile.avatarUri,
            name = profile.name,
            subtitle = profile.phone,
            busy = savingAvatar,
            onAvatarClick = { if (profile.avatarUri.isNullOrBlank()) pickPhoto() else showPhoto = true },
            onChangePhotoClick = { pickPhoto() }
        )

        Spacer(Modifier.height(16.dp))
        ProfileFieldItem(
            icon = Icons.Filled.Person, label = stringResource(R.string.ui_name), value = profile.name,
            onEditClick = { editingField = "name" }, index = 0, count = 1
        )

        Spacer(Modifier.height(16.dp))
        ProfileFieldItem(
            icon = Icons.Filled.AlternateEmail, label = stringResource(R.string.ui_username),
            value = if (profile.username.isBlank()) stringResource(R.string.ui_no_username) else "@${profile.username}",
            onEditClick = {}, index = 0, count = 1, editable = false,
            iconBg = MaterialTheme.colorScheme.primaryContainer,
            iconTint = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            stringResource(R.string.ui_username_set_in_whatsapp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).align(Alignment.Start)
        )

        Spacer(Modifier.height(16.dp))
        ProfileFieldItem(
            icon = Icons.Filled.Info, label = stringResource(R.string.ui_about), value = profile.about,
            onEditClick = { editingField = "about" }, index = 0, count = 1,
            iconBg = MaterialTheme.colorScheme.tertiaryContainer,
            iconTint = MaterialTheme.colorScheme.onTertiaryContainer
        )

        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.ui_profile_changes_are_saved_on_this),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp).align(Alignment.Start)
        )
    }
}
