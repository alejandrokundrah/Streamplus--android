package com.nuvio.app.features.streamplus

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.outfit_bold
import nuvio.composeapp.generated.resources.outfit_regular
import nuvio.composeapp.generated.resources.outfit_semibold
import nuvio.composeapp.generated.resources.sp_notifications
import nuvio.composeapp.generated.resources.sp_see_all
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.stringResource

/** Colors of the Stream+ screens. These screens are always dark. */
internal object SpColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF121212)
    val SurfaceRaised = Color(0xFF1C1C1C)
    val SurfaceHigh = Color(0xFF2A2A2A)
    val Placeholder = Color(0xFF292929)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFF9A9A9A)
    val Dashed = Color(0xFF454545)
    val Divider = Color(0xFF2A2A2A)
    val Scrim = Color(0x99000000)
    val TextSecondary = Color(0xFFCCCCCC)
    val Danger = Color(0xFFFF5C5C)
}

/** Corner radii shared by the Stream+ sheets, dialogs and menus. */
internal object SpRadius {
    val Sheet = 36.dp
    val Dialog = 32.dp
    val Menu = 24.dp
    val Row = 20.dp
}

@Composable
internal fun spFontFamily(): FontFamily = FontFamily(
    Font(Res.font.outfit_regular, FontWeight.Normal),
    Font(Res.font.outfit_semibold, FontWeight.SemiBold),
    Font(Res.font.outfit_bold, FontWeight.Bold),
)

@Composable
internal fun spTextStyle(
    size: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    color: Color = SpColors.TextPrimary,
): TextStyle = TextStyle(
    fontFamily = spFontFamily(),
    fontSize = size,
    fontWeight = weight,
    color = color,
)

@Composable
internal fun SpText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    color: Color = SpColors.TextPrimary,
    maxLines: Int = 1,
) {
    Text(
        text = text,
        modifier = modifier,
        style = spTextStyle(size, weight, color),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

internal fun Modifier.spDashedBorder(cornerRadius: Dp): Modifier = drawBehind {
    val strokeWidth = 2.dp.toPx()
    val radius = cornerRadius.toPx()
    drawRoundRect(
        color = SpColors.Dashed,
        topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
        size = Size(size.width - strokeWidth, size.height - strokeWidth),
        cornerRadius = CornerRadius(radius, radius),
        style = Stroke(
            width = strokeWidth,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
        ),
    )
}

@Composable
internal fun SpCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    iconSize: Dp = 24.dp,
    background: Color = SpColors.Surface,
    tint: Color = SpColors.TextPrimary,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
internal fun SpNotificationButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    SpCircleButton(
        icon = Icons.Outlined.Notifications,
        contentDescription = stringResource(Res.string.sp_notifications),
        onClick = onClick,
        modifier = modifier,
        size = 48.dp,
        iconSize = 30.dp,
        background = Color.Transparent,
    )
}

/** Top bar with a button on the left, a centered title and the calendar bell on the right. */
@Composable
internal fun SpTopBar(
    title: String,
    leadingIcon: ImageVector,
    leadingDescription: String,
    onLeadingClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        SpCircleButton(
            icon = leadingIcon,
            contentDescription = leadingDescription,
            onClick = onLeadingClick,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        SpText(
            text = title,
            size = 28.sp,
            weight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 60.dp),
        )
        SpNotificationButton(onNotificationsClick, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
internal fun SpSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SpText(
            text = title,
            size = 26.sp,
            weight = FontWeight.SemiBold,
            color = SpColors.TextMuted,
            modifier = Modifier.weight(1f),
        )
        if (onActionClick != null) {
            Row(
                modifier = Modifier.clip(CircleShape).clickable(onClick = onActionClick).padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpText(actionLabel ?: stringResource(Res.string.sp_see_all), 17.sp, weight = FontWeight.SemiBold)
                Icon(Icons.Rounded.ChevronRight, null, tint = SpColors.TextPrimary, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Dashed card with a plus circle, used for "Add profile" and "New collection". */
@Composable
internal fun SpAddCard(
    label: String,
    onClick: () -> Unit,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius))
            .spDashedBorder(cornerRadius)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(68.dp).clip(CircleShape).background(SpColors.SurfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Add, null, tint = SpColors.TextPrimary, modifier = Modifier.size(32.dp))
        }
        SpText(
            text = label,
            size = 18.sp,
            weight = FontWeight.SemiBold,
            color = Color(0xFFCCCCCC),
            modifier = Modifier.padding(top = 18.dp, start = 8.dp, end = 8.dp),
        )
    }
}

/** Gives the Material components inside the Stream+ look: black background, Outfit font, white accents. */
@Composable
internal fun SpTheme(content: @Composable () -> Unit) {
    val family = spFontFamily()
    val base = androidx.compose.material3.MaterialTheme.typography
    val typography = base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
    val colors = androidx.compose.material3.MaterialTheme.colorScheme.copy(
        background = SpColors.Background,
        surface = SpColors.Surface,
        surfaceVariant = SpColors.SurfaceRaised,
        onSurface = SpColors.TextPrimary,
        onSurfaceVariant = SpColors.TextMuted,
        primary = SpColors.TextPrimary,
        onPrimary = SpColors.Background,
        outlineVariant = SpColors.Dashed,
    )
    val tokens = com.nuvio.app.core.ui.LocalNuvioThemeTokens.current
    val spTokens = tokens.copy(
        colors = tokens.colors.copy(
            background = SpColors.Background,
            surface = SpColors.Surface,
            surfaceElevated = SpColors.Surface,
            surfaceCard = SpColors.Surface,
            surfaceSheet = SpColors.Surface,
            surfaceDialog = SpColors.SurfaceRaised,
            textPrimary = SpColors.TextPrimary,
            textMuted = SpColors.TextMuted,
            borderSubtle = SpColors.Divider,
        ),
    )
    androidx.compose.runtime.CompositionLocalProvider(
        com.nuvio.app.core.ui.LocalNuvioThemeTokens provides spTokens,
    ) {
        androidx.compose.material3.MaterialTheme(colorScheme = colors, typography = typography, content = content)
    }
}

/**
 * The Stream+ look for everything that floats above a screen: bottom sheets, dialogs and menus.
 * It applies [SpTheme] and then makes the accent white, rounds the corners the way the Stream+
 * screens do, and moves the surfaces onto the black / charcoal palette. Wrapping it around the
 * shared sheet, dialog and menu components restyles every popup in the app at once, whichever
 * screen opens it.
 */
@Composable
internal fun SpOverlayTheme(content: @Composable () -> Unit) {
    SpTheme {
        val tokens = com.nuvio.app.core.ui.LocalNuvioThemeTokens.current
        val overlayTokens = tokens.copy(
            colors = tokens.colors.copy(
                accent = SpColors.TextPrimary,
                accentStrong = SpColors.TextPrimary,
                onAccent = SpColors.Background,
                // Sheets, dialogs and menus all sit on the raised charcoal; cards and inputs inside
                // them are inset one step darker so they stay visible.
                surfaceSheet = SpColors.SurfaceRaised,
                surfaceDialog = SpColors.SurfaceRaised,
                surfacePopover = SpColors.SurfaceRaised,
                surfaceCard = SpColors.Surface,
                textSecondary = SpColors.TextSecondary,
                danger = SpColors.Danger,
                borderDefault = SpColors.Divider,
                borderStrong = SpColors.Dashed,
                borderFocus = SpColors.TextPrimary,
                focusRing = SpColors.TextPrimary,
                borderSelected = SpColors.TextPrimary.copy(alpha = 0.75f),
                overlayScrim = SpColors.Scrim,
            ),
            shapes = tokens.shapes.copy(
                sheet = androidx.compose.foundation.shape.RoundedCornerShape(
                    topStart = SpRadius.Sheet,
                    topEnd = SpRadius.Sheet,
                ),
                dialog = androidx.compose.foundation.shape.RoundedCornerShape(SpRadius.Dialog),
                compactCard = androidx.compose.foundation.shape.RoundedCornerShape(SpRadius.Row),
                button = androidx.compose.foundation.shape.CircleShape,
            ),
        )
        androidx.compose.runtime.CompositionLocalProvider(
            com.nuvio.app.core.ui.LocalNuvioThemeTokens provides overlayTokens,
            content = content,
        )
    }
}
