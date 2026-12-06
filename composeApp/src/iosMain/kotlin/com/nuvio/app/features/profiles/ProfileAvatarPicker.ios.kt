package com.nuvio.app.features.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerMode
import platform.UIKit.UIDocumentPickerViewController
import platform.darwin.NSObject
import platform.posix.memcpy

@Composable
internal actual fun rememberProfileAvatarPicker(
    onPicked: (Result<PickedProfileAvatar>) -> Unit,
): () -> Unit {
    val presenter = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onPicked)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
                scope.launch {
                    latestResult.value(withContext(Dispatchers.Default) {
                        runCatching {
                            val path = requireNotNull(url.path)
                            val data = requireNotNull(NSData.dataWithContentsOfFile(path))
                            require(data.length.toLong() <= 10L * 1024L * 1024L) { "Image must be 10 MB or smaller" }
                            val type = when (url.pathExtension?.lowercase()) {
                                "gif" -> "image/gif"
                                "heic", "heif" -> "image/heic"
                                "jpg", "jpeg" -> "image/jpeg"
                                "png" -> "image/png"
                                else -> "image/*"
                            }
                            PickedProfileAvatar(url.lastPathComponent ?: "profile-avatar", type, data.toByteArray())
                        }
                    })
                }
            }
        }
    }
    return {
        val picker = UIDocumentPickerViewController(
            documentTypes = listOf("public.image"),
            inMode = UIDocumentPickerMode.UIDocumentPickerModeImport,
        )
        picker.delegate = delegate
        picker.allowsMultipleSelection = false
        presenter.presentViewController(picker, true, null)
    }
}

private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { bytes ->
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), bytes = this@toByteArray.bytes, length = length) }
}
