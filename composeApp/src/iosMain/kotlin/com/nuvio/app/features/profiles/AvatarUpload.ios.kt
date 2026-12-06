package com.nuvio.app.features.profiles

import androidx.compose.runtime.Composable

// TODO: iOS photo picker (PHPickerViewController). Not implemented yet; the Android build is the priority.
@Composable
actual fun rememberAvatarImagePicker(onPicked: (PickedImage?) -> Unit): () -> Unit = { onPicked(null) }
