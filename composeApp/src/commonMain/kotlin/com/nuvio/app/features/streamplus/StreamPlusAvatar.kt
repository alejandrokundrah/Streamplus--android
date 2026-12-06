package com.nuvio.app.features.streamplus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.features.profiles.AvatarRepository
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.parseHexColor
import com.nuvio.app.features.profiles.rememberAvatarImageModel
import com.nuvio.app.features.profiles.profileAvatarImageUrl

@Composable
internal fun SpProfileAvatar(profile: NuvioProfile, size: Dp, modifier: Modifier = Modifier) {
    val avatars by AvatarRepository.avatars.collectAsStateWithLifecycle()
    val avatarItem = remember(profile.avatarId, avatars) {
        profile.avatarId?.let { id -> avatars.find { it.id == id } }
    }
    val imageUrl = remember(profile.avatarUrl, avatarItem) { profileAvatarImageUrl(profile, avatarItem) }
    val profileColor = remember(profile.avatarColorHex) { parseHexColor(profile.avatarColorHex) }
    val background = avatarItem?.bgColor?.let { parseHexColor(it) } ?: profileColor
    var loadFailed by remember(imageUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (imageUrl != null && !loadFailed) {
            AsyncImage(
                model = rememberAvatarImageModel(imageUrl),
                contentDescription = avatarItem?.displayName ?: profile.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
            )
        } else {
            SpText(
                text = profile.name.take(1).uppercase(),
                size = (size.value * 0.42f).sp,
                weight = FontWeight.Bold,
            )
        }
    }
}
