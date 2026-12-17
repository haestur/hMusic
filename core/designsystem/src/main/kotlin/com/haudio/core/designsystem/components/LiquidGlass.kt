package com.haudio.core.designsystem.components

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haudio.core.designsystem.theme.LocalIsDarkTheme
import com.haudio.core.designsystem.theme.LocalVisualStyle
import com.haudio.core.model.VisualStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

public val LocalHazeState: ProvidableCompositionLocal<HazeState?> =
    compositionLocalOf { null }

@Composable
public fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    tintColor: Color? = null,
    blurRadius: Dp = 28.dp,
    enableBackdropBlur: Boolean = false,
): Modifier {
    val visualStyle = LocalVisualStyle.current
    val hazeState = LocalHazeState.current
    val isDark = LocalIsDarkTheme.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainerHigh

    if (visualStyle != VisualStyle.LIQUID_GLASS) {
        return this.clip(shape)
    }

    val effectiveTint = tintColor ?: surfaceContainer
    val canUseHazeBackdrop = enableBackdropBlur &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        hazeState != null &&
        blurRadius > 0.dp
    val backdropModifier = if (canUseHazeBackdrop) {
        val alpha = if (isDark) 0.65f else 0.45f
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = surfaceColor,
                tint = HazeTint(effectiveTint.copy(alpha = alpha)),
                blurRadius = blurRadius,
                noiseFactor = 0.04f,
            ),
        )
    } else if (!enableBackdropBlur) {
        Modifier.background(effectiveTint.copy(alpha = if (isDark) 0.72f else 0.78f))
    } else {
        Modifier.background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    effectiveTint.copy(alpha = 0.90f),
                    surfaceColor.copy(alpha = 0.85f),
                ),
            ),
        )
    }

    val innerGlowBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isDark) 0.08f else 0.24f),
            Color.Transparent,
        ),
    )

    val rimBrush = Brush.linearGradient(
        0.0f to Color.White.copy(alpha = if (isDark) 0.22f else 0.55f),
        0.5f to Color.White.copy(alpha = 0.04f),
        1.0f to Color.White.copy(alpha = if (isDark) 0.12f else 0.18f),
    )

    return this
        .clip(shape)
        .then(backdropModifier)
        .background(innerGlowBrush)
        .border(width = 1.dp, brush = rimBrush, shape = shape)
}

@Composable
public fun HAudioGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tintColor: Color? = null,
    tonalElevation: Dp = 2.dp,
    blurRadius: Dp = 28.dp,
    enableBackdropBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val visualStyle = LocalVisualStyle.current
    val contentColor = MaterialTheme.colorScheme.onSurface
    if (visualStyle == VisualStyle.LIQUID_GLASS) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Box(
                modifier = modifier.liquidGlass(
                    shape = shape,
                    tintColor = tintColor,
                    blurRadius = blurRadius,
                    enableBackdropBlur = enableBackdropBlur,
                ),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = tintColor ?: MaterialTheme.colorScheme.surfaceContainer,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            border = BorderStroke(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
        ) {
            Box(content = content)
        }
    }
}

public fun Modifier.pressBounce(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pressBounceScale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
