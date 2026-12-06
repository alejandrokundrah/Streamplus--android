package com.nuvio.app.features.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.network.AppwriteConfig

/**
 * Picture links for photos uploaded from the app point at the Appwrite storage bucket. When that
 * bucket does not serve files to anonymous visitors, a plain image request gets a 401 and the
 * round avatar stays an empty coloured circle. For those links only, the request carries the same
 * project and session headers the rest of the app uses, so the owner's picture loads either way.
 * Any other link is returned as it is.
 */
@Composable
internal fun rememberAvatarImageModel(url: String?): Any? {
    val context = LocalPlatformContext.current
    return remember(url, context) {
        when {
            url == null -> null
            url.startsWith(AppwriteConfig.ENDPOINT) -> {
                val headers = NetworkHeaders.Builder()
                    .add("X-Appwrite-Project", AppwriteConfig.PROJECT_ID)
                    .also { builder ->
                        AuthStorage.loadAppwriteSession()
                            ?.takeIf { it.isNotBlank() }
                            ?.let { builder.add("X-Fallback-Cookies", it) }
                    }
                    .build()
                ImageRequest.Builder(context)
                    .data(url)
                    .httpHeaders(headers)
                    .build()
            }
            else -> url
        }
    }
}
