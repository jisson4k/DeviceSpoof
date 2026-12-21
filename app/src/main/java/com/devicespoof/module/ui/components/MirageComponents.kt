/*
 * Copyright 2026 Mirage Contributors
 * Design system components inspired by Google's "Now in Android" (Apache License 2.0).
 */
package com.devicespoof.module.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devicespoof.module.SnackbarMessage
import com.devicespoof.module.T
import com.devicespoof.module.ui.theme.MirageCardShape
import com.devicespoof.module.ui.theme.MiragePillShape
import com.devicespoof.module.ui.theme.MirageSheetShape
import com.devicespoof.module.ui.theme.MirageThemeTokens

/** Exact Compose Canvas port of app/src/main/res/drawable/ic_launcher.xml */
@Composable
fun MirageLogo(
    size: Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 108f
        val sy = this.size.height / 108f

        val squircle = Path().apply {
            moveTo(34f * sx, 8f * sy)
            lineTo(74f * sx, 8f * sy)
            cubicTo(90f * sx, 8f * sy, 100f * sx, 18f * sy, 100f * sx, 34f * sy)
            lineTo(100f * sx, 74f * sy)
            cubicTo(100f * sx, 90f * sy, 90f * sx, 100f * sy, 74f * sx, 100f * sy)
            lineTo(34f * sx, 100f * sy)
            cubicTo(18f * sx, 100f * sy, 8f * sx, 90f * sy, 8f * sx, 74f * sy)
            lineTo(8f * sx, 34f * sy)
            cubicTo(8f * sx, 18f * sy, 18f * sx, 8f * sy, 34f * sx, 8f * sy)
            close()
        }
        drawPath(
            path = squircle,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF7C3AED), Color(0xFF4338CA), Color(0xFF0EA5E9)),
                start = Offset(8f * sx, 8f * sy),
                end = Offset(100f * sx, 100f * sy)
            )
        )

        val ghostM = Path().apply {
            moveTo(33f * sx, 78f * sy)
            lineTo(33f * sx, 36f * sy)
            lineTo(43f * sx, 36f * sy)
            lineTo(58f * sx, 57f * sy)
            lineTo(73f * sx, 36f * sy)
            lineTo(83f * sx, 36f * sy)
            lineTo(83f * sx, 78f * sy)
            lineTo(74f * sx, 78f * sy)
            lineTo(74f * sx, 52f * sy)
            lineTo(58f * sx, 73f * sy)
            lineTo(42f * sx, 52f * sy)
            lineTo(42f * sx, 78f * sy)
            close()
        }
        drawPath(path = ghostM, color = Color(0xFF22D3EE).copy(alpha = 0.4f))

        val whiteM = Path().apply {
            moveTo(27f * sx, 74f * sy)
            lineTo(27f * sx, 32f * sy)
            lineTo(37f * sx, 32f * sy)
            lineTo(52f * sx, 53f * sy)
            lineTo(67f * sx, 32f * sy)
            lineTo(77f * sx, 32f * sy)
            lineTo(77f * sx, 74f * sy)
            lineTo(68f * sx, 74f * sy)
            lineTo(68f * sx, 48f * sy)
            lineTo(52f * sx, 69f * sy)
            lineTo(36f * sx, 48f * sy)
            lineTo(36f * sx, 74f * sy)
            close()
        }
        drawPath(path = whiteM, color = Color.White)

        val wave1 = Path().apply {
            moveTo(30f * sx, 84f * sy)
            quadraticTo(36f * sx, 81f * sy, 42f * sx, 84f * sy)
            quadraticTo(48f * sx, 87f * sy, 54f * sx, 84f * sy)
            quadraticTo(60f * sx, 81f * sy, 66f * sx, 84f * sy)
            quadraticTo(72f * sx, 87f * sy, 78f * sx, 84f * sy)
        }
        drawPath(
            path = wave1,
            color = Color.White.copy(alpha = 0.8f),
            style = Stroke(width = 2.5f * sx, cap = StrokeCap.Round)
        )

        val wave2 = Path().apply {
            moveTo(38f * sx, 91f * sy)
            quadraticTo(43f * sx, 88.5f * sy, 48f * sx, 91f * sy)
            quadraticTo(53f * sx, 93.5f * sy, 58f * sx, 91f * sy)
            quadraticTo(63f * sx, 88.5f * sy, 68f * sx, 91f * sy)
        }
        drawPath(
            path = wave2,
            color = Color.White.copy(alpha = 0.5f),
            style = Stroke(width = 2f * sx, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun MirageTopAppBar(
    title: String,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    val sem = MirageThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(sem.canvas.copy(alpha = 0.94f))
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .offset(x = (-8).dp)
                            .size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = T("返回", "Back"),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (leading != null) leading()
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (actions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        content = actions
                    )
                }
            }
        }
        if (!sem.isDark) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(sem.outlineSubtle.copy(alpha = 0.7f))
            )
        }
    }
}

/** 24dp radius tonal card — no hard borders in dark theme, subtle border in light theme. */
@Composable
fun MirageCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    containerColor: Color? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val sem = MirageThemeTokens.colors
    val bg = containerColor ?: if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val border = if (!sem.isDark && !highlighted && containerColor == null) {
        BorderStroke(1.dp, sem.outlineSubtle.copy(alpha = 0.85f))
    } else null

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MirageCardShape,
        color = bg,
        border = border,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding),
            content = content
        )
    }
}

/** Haptic pill switch (48dp × 28dp track) matching DESIGN-SPEC.md. */
@Composable
fun MirageSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    val thumbSize by animateDpAsState(if (checked) 20.dp else 16.dp, tween(160), label = "sw_size")
    val thumbOffset by animateDpAsState(if (checked) 23.dp else 5.dp, tween(160), label = "sw_off")
    val trackColor = if (checked) MaterialTheme.colorScheme.primary else MirageThemeTokens.colors.surfaceHighest
    val borderColor = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val thumbColor = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .size(width = if (compact) 48.dp else 54.dp, height = if (compact) 40.dp else 48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics { contentDescription = description }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(it)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(MiragePillShape)
                .background(trackColor)
                .border(1.dp, borderColor, MiragePillShape),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

enum class MirageButtonVariant { Filled, Tonal, Outlined, Text, Danger }

@Composable
fun MirageButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: MirageButtonVariant = MirageButtonVariant.Tonal,
    icon: ImageVector? = null,
    small: Boolean = false,
    enabled: Boolean = true
) {
    val sem = MirageThemeTokens.colors
    val minH = if (small) 38.dp else 46.dp
    val pad = if (small) PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    else PaddingValues(horizontal = 18.dp, vertical = 10.dp)
    val fontSize = if (small) 12.sp else 14.sp
    val iconSize = if (small) 16.dp else 18.dp

    val inner: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(iconSize)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }

    when (variant) {
        MirageButtonVariant.Filled -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = MiragePillShape,
            contentPadding = pad,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = modifier.defaultMinSize(minHeight = minH),
            content = inner
        )
        MirageButtonVariant.Tonal -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = MiragePillShape,
            contentPadding = pad,
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = sem.surfaceHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = modifier.defaultMinSize(minHeight = minH),
            content = inner
        )
        MirageButtonVariant.Danger -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = MiragePillShape,
            contentPadding = pad,
            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = sem.badContainer,
                contentColor = sem.onBadContainer
            ),
            modifier = modifier.defaultMinSize(minHeight = minH),
            content = inner
        )
        MirageButtonVariant.Outlined -> OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = MiragePillShape,
            contentPadding = pad,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = modifier.defaultMinSize(minHeight = minH),
            content = inner
        )
        MirageButtonVariant.Text -> TextButton(
            onClick = onClick,
            enabled = enabled,
            shape = MiragePillShape,
            contentPadding = pad,
            colors = ButtonDefaults.textButtonColors(
                contentColor = if (sem.isDark) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            ),
            modifier = modifier.defaultMinSize(minHeight = minH),
            content = inner
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MirageBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MirageSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = T("关闭", "Close"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    hint: String? = null,
    danger: Boolean = false,
    disabled: Boolean = false
) {
    val sem = MirageThemeTokens.colors
    val tint = when {
        danger -> sem.bad
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .alpha(if (disabled) 0.45f else 1f)
            .clickable(enabled = !disabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = tint
            )
            if (!hint.isNullOrEmpty()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun MirageSnackbarHost(
    snackbar: SnackbarMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = MirageThemeTokens.colors
    AnimatedVisibility(
        visible = snackbar != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 2 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 2 },
        modifier = modifier
    ) {
        snackbar?.let { msg ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = sem.surfaceHighest,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = msg.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (msg.actionLabel != null && msg.onAction != null) {
                        TextButton(
                            onClick = {
                                val cb = msg.onAction
                                onDismiss()
                                cb()
                            }
                        ) {
                            Text(
                                text = msg.actionLabel,
                                fontWeight = FontWeight.Bold,
                                color = if (sem.isDark) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
