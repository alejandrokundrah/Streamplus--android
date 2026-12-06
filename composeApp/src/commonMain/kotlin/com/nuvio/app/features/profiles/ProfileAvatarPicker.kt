package com.nuvio.app.features.profiles

import androidx.compose.runtime.Composable

internal data class PickedProfileAvatar(
    val fileName: String,
    val contentType: String,
    val bytes: ByteArray,
)

@Composable
internal expect fun rememberProfileAvatarPicker(
    onPicked: (Result<PickedProfileAvatar>) -> Unit,
): () -> Unit
