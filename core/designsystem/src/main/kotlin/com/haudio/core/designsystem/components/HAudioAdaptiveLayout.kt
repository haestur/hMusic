package com.haudio.core.designsystem.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haudio.core.designsystem.theme.LocalIsDarkTheme
import com.haudio.core.designsystem.theme.LocalVisualStyle
import com.haudio.core.model.VisualStyle

@Immutable
public data class HAudioAdaptiveSpec(
    public val useSideNavigationRail: Boolean,
    public val useTwoPanePlayer: Boolean,
    public val isCompactHeight: Boolean,
    public val maxContentWidth: Dp = 720.dp,
)

public fun computeAdaptiveSpec(
    maxWidth: Dp,
    maxHeight: Dp,
): HAudioAdaptiveSpec {
    val isWide = maxWidth >= 600.dp
    val isCompactHeight = maxHeight < 500.dp
    return HAudioAdaptiveSpec(
        useSideNavigationRail = isWide || isCompactHeight,
        useTwoPanePlayer = isWide || isCompactHeight,
        isCompactHeight = isCompactHeight,
    )
}

public fun computeAdaptiveGridColumns(
    availableWidth: Dp,
    baseColumns: Int = 2,
): Int {
    if (availableWidth < 600.dp) return baseColumns.coerceIn(2, 4)
    val extra = ((availableWidth - 520.dp) / 220.dp).toInt().coerceAtLeast(1)
    return (baseColumns + extra).coerceIn(2, 6)
}

public fun Modifier.haudioConstrainedContentWidth(maxWidth: Dp = 720.dp): Modifier =
    this.widthIn(max = maxWidth)

@Composable
public fun HAudioNavigationRail(
    items: List<HAudioNavItem>,
    modifier: Modifier = Modifier,
) {
    val visualStyle = LocalVisualStyle.current
    val safeStartInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    if (visualStyle != VisualStyle.LIQUID_GLASS) {
        NavigationRail(
            modifier = modifier.windowInsetsPadding(
                WindowInsets(
                    left = safeStartInsets.asPaddingValues().calculateLeftPadding(
                        androidx.compose.ui.unit.LayoutDirection.Ltr,
                    ),
                ),
            ),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Spacer(modifier = Modifier.weight(1f))
            items.forEach { item ->
                NavigationRailItem(
                    selected = item.selected,
                    onClick = item.onClick,
                    icon = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                        )
                    },
                    label = {
                        Text(
                            text = item.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
        }
        return
    }

    val isDark = LocalIsDarkTheme.current
    val capsuleShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
    ) {
        HAudioGlassSurface(
            modifier = Modifier
                .fillMaxHeight()
                .width(76.dp),
            shape = capsuleShape,
            blurRadius = 32.dp,
            enableBackdropBlur = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items.forEach { item ->
                    val pillHeight by animateDpAsState(
                        targetValue = if (item.selected) 56.dp else 48.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "railPillHeight",
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    val contentColor = if (item.selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val pillModifier = if (item.selected) {
                        val indicatorBrush = Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.30f else 0.22f),
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
                            ),
                        )
                        val indicatorRim = Color.White.copy(alpha = if (isDark) 0.20f else 0.45f)
                        Modifier
                            .background(indicatorBrush, RoundedCornerShape(20.dp))
                            .border(0.75.dp, indicatorRim, RoundedCornerShape(20.dp))
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(pillHeight)
                            .clip(RoundedCornerShape(20.dp))
                            .then(pillModifier)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = item.onClick,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = contentColor,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
