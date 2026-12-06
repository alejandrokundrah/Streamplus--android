package com.nuvio.app.features.profiles

import androidx.compose.runtime.Composable
import com.nuvio.app.core.appwrite.AppwriteClient
import com.nuvio.app.core.appwrite.AppwriteConfig
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId

/** An image the user picked, already shrunk to avatar size (animated GIFs are kept as-is). */
class PickedImage(val bytes: ByteArray, val mimeType: String, val fileName: String)

/** Returns a function that opens the system photo picker; [onPicked] gets null if cancelled or unreadable. */
@Composable
expect fun rememberAvatarImagePicker(onPicked: (PickedImage?) -> Unit): () -> Unit

/** Uploads the picked image to the Appwrite `avatars` bucket and returns a public URL for it. */
internal suspend fun uploadProfileAvatar(image: PickedImage): String {
    val userId = AuthRepository.state.value.userId
        ?: throw IllegalStateException("Sign in to upload a profile picture")
    val fileId = AppwriteClient.uploadPublicFile(
        bucketId = AppwriteConfig.AVATAR_BUCKET_ID,
        ownerUserId = userId,
        bytes = image.bytes,
        fileName = image.fileName,
        mimeType = image.mimeType,
    )
    return "${AppwriteConfig.ENDPOINT}/storage/buckets/${AppwriteConfig.AVATAR_BUCKET_ID}/files/$fileId/view?project=${AppwriteConfig.PROJECT_ID}"
}
