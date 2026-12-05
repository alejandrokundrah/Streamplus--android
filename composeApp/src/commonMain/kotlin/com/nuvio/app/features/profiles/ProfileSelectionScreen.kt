package com.nuvio.app.features.profiles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.LocalVerticalBarPadding
import com.nuvio.app.core.ui.NuvioBackButton
import com.nuvio.app.core.ui.NuvioToastHost
import com.nuvio.app.features.settings.MemberBrandWordmark
import com.nuvio.app.features.streamplus.SpAddCard
import com.nuvio.app.features.streamplus.SpColors
import com.nuvio.app.features.streamplus.SpProfileAvatar
import com.nuvio.app.features.streamplus.SpText
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun ProfileSelectionScreen(
    onProfileSelected: (NuvioProfile) -> Unit,
    onEditProfile: (NuvioProfile) -> Unit,
    onAddProfile: () -> Unit,
    onBack: (() -> Unit)? = null,
    interactionEnabled: Boolean = true,
    activeProfileIndex: Int? = null,
    modifier: Modifier = Modifier,
) {
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var pinDialogProfile by remember { mutableStateOf<NuvioProfile?>(null) }
    var isEditMode by remember { mutableStateOf(false) }
    var pickedProfileIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    val profiles = profileState.profiles
    val selectedProfile = listOfNotNull(
        pickedProfileIndex,
        activeProfileIndex,
        profileState.activeProfile?.profileIndex,
    ).firstNotNullOfOrNull { index -> profiles.firstOrNull { it.profileIndex == index } }
        ?: profiles.firstOrNull()

    val onProfileClick: (NuvioProfile) -> Unit = { profile ->
        if (interactionEnabled) {
            if (isEditMode) {
                onEditProfile(profile)
            } else {
                pickedProfileIndex = profile.profileIndex
            }
        }
    }
    val onConfirm: () -> Unit = confirm@{
        val profile = selectedProfile ?: return@confirm
        if (!interactionEnabled) return@confirm
        routeProfileSelection(
            profile = profile,
            isEditMode = false,
            activeProfileIndex = activeProfileIndex,
            onEditProfile = onEditProfile,
            onActiveProfileSelected = {
                if (onBack != null) onBack() else scope.launch { showAlreadyActiveProfileToast(it) }
            },
            onPinRequired = { pinDialogProfile = it },
            onProfileSelected = onProfileSelected,
        )
    }

    LaunchedEffect(Unit) {
        AvatarRepository.refreshAvatars()
    }

    val contentAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        contentAlpha.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SpColors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(LocalVerticalBarPadding.current),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlpha.value }
                    .verticalScroll(rememberScrollState())
                    .padding(top = statusBarTop, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(24.dp))
                MemberBrandWordmark(height = 32.dp)
                Spacer(modifier = Modifier.height(52.dp))
                SpText(
                    text = stringResource(Res.string.profile_who_is_watching),
                    size = 36.sp,
                    weight = FontWeight.Bold,
                    maxLines = 2,
                )
                Spacer(modifier = Modifier.height(44.dp))

                // A null entry is the "Add" card.
                val cards: List<NuvioProfile?> =
                    profiles + if (profiles.size < MAX_PROFILES) listOf(null) else emptyList()
                Column(
                    modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    cards.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { profile ->
                                val cardModifier = Modifier.weight(1f).aspectRatio(0.935f)
                                if (profile == null) {
                                    SpAddCard(
                                        label = stringResource(Res.string.sp_add),
                                        onClick = onAddProfile,
                                        cornerRadius = 36.dp,
                                        modifier = cardModifier,
                                        enabled = interactionEnabled,
                                    )
                                } else {
                                    ProfileCard(
                                        profile = profile,
                                        isSelected = !isEditMode &&
                                            profile.profileIndex == selectedProfile?.profileIndex,
                                        isEditMode = isEditMode,
                                        enabled = interactionEnabled,
                                        onClick = { onProfileClick(profile) },
                                        modifier = cardModifier,
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(26.dp))

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SpColors.Surface)
                        .clickable(enabled = interactionEnabled) { isEditMode = !isEditMode }
                        .padding(horizontal = 28.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Rounded.Check else Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = SpColors.TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                    SpText(
                        text = stringResource(if (isEditMode) Res.string.sp_done else Res.string.sp_edit),
                        size = 19.sp,
                        weight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                    .background(SpColors.Surface)
                    .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 22.dp + navigationBarBottom),
                contentAlignment = Alignment.Center,
            ) {
                val canConfirm = interactionEnabled && !isEditMode && selectedProfile != null
                Box(
                    modifier = Modifier
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .height(64.dp)
                        .graphicsLayer { alpha = if (canConfirm) 1f else 0.4f }
                        .clip(CircleShape)
                        .background(SpColors.TextPrimary)
                        .clickable(enabled = canConfirm, onClick = onConfirm),
                    contentAlignment = Alignment.Center,
                ) {
                    SpText(
                        text = stringResource(Res.string.sp_lets_go),
                        size = 21.sp,
                        weight = FontWeight.Bold,
                        color = SpColors.Background,
                    )
                }
            }
        }

        if (onBack != null && interactionEnabled) {
            NuvioBackButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(LocalVerticalBarPadding.current)
                    .padding(start = 16.dp, top = statusBarTop + 8.dp),
            )
        }

        NuvioToastHost(modifier = Modifier.align(Alignment.TopCenter))
    }

    pinDialogProfile?.let { profile ->
        PinEntryDialog(
            profileName = profile.name,
            onVerify = { pin -> ProfileRepository.verifyPin(profile.profileIndex, pin) },
            onVerified = {
                pinDialogProfile = null
                if (interactionEnabled && profile.profileIndex != activeProfileIndex) {
                    onProfileSelected(profile)
                }
            },
            onDismiss = { pinDialogProfile = null },
        )
    }
}

@Composable
private fun ProfileCard(
    profile: NuvioProfile,
    isSelected: Boolean,
    isEditMode: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(36.dp)
    val selectedDescription = stringResource(Res.string.sp_selected)
    Box(
        modifier = modifier
            .clip(shape)
            .background(SpColors.Surface)
            .then(if (isSelected) Modifier.border(2.dp, SpColors.TextPrimary, shape) else Modifier)
            .semantics { selected = isSelected }
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                SpProfileAvatar(profile = profile, size = 100.dp)
                if (profile.pinEnabled) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(SpColors.SurfaceRaised),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = SpColors.TextPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
            SpText(
                text = profile.name.ifBlank {
                    stringResource(Res.string.profile_label_number, profile.profileIndex)
                },
                size = 20.sp,
                weight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp),
            )
        }

        if (isSelected || isEditMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(SpColors.TextPrimary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isEditMode) Icons.Outlined.Edit else Icons.Rounded.Check,
                    contentDescription = if (isEditMode) null else selectedDescription,
                    tint = SpColors.Background,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
