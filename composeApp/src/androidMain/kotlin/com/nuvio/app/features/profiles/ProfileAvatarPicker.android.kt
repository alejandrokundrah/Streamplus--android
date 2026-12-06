package com.nuvio.app.features.profiles

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberProfileAvatarPicker(
    onPicked: (Result<PickedProfileAvatar>) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            latestResult.value(withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        ?: "profile-avatar"
                    val type = resolver.getType(uri)?.lowercase() ?: "image/*"
                    require(type.startsWith("image/")) { "Please choose an image file" }
                    val bytes = requireNotNull(resolver.openInputStream(uri)).use { input ->
                        input.readBytes().also { require(it.size <= 10 * 1024 * 1024) { "Image must be 10 MB or smaller" } }
                    }
                    PickedProfileAvatar(name, type, bytes)
                }
            })
        }
    }
    return { launcher.launch(arrayOf("image/*")) }
}
