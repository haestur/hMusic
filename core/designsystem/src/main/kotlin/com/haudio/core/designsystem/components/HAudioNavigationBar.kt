package com.haudio.core.designsystem.components

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haudio.core.designsystem.theme.LocalIsDarkTheme
import com.haudio.core.designsystem.theme.LocalVisualStyle
import com.haudio.core.model.VisualStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

public data class HAudioNavItem(
    public val label: String,
    public val icon: ImageVector,
    public val selected: Boolean,
    public val onClick: () -> Unit,
)

@Composable
public fun HAudioNavigationBar(
    items: List<HAudioNavItem>,
    modifier: Modifier = Modifier,
) {
    val visualStyle = LocalVisualStyle.current
    if (visualStyle != VisualStyle.LIQUID_GLASS) {
        NavigationBar(modifier = modifier) {
            items.forEach { item ->
                NavigationBarItem(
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
        }
        return
    }

    val isDark = LocalIsDarkTheme.current
    val selectedIndex = items.indexOfFirst { it.selected }.coerceAtLeast(0)
    val capsuleShape = RoundedCornerShape(32.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        HAudioGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
            shape = capsuleShape,
            blurRadius = 30.dp,
            enableBackdropBlur = true,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                val count = items.size.coerceAtLeast(1)
                val tabWidth = maxWidth / count
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    label = "liquidNavIndicator",
                )

                val indicatorShape = RoundedCornerShape(26.dp)
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(indicatorShape)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.28f else 0.18f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.08f),
                                ),
                            ),
                        )
                        .border(
                            width = 0.8.dp,
                            color = Color.White.copy(alpha = if (isDark) 0.24f else 0.45f),
                            shape = indicatorShape,
                        ),
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    items.forEach { item ->
                        val interactionSource = remember { MutableInteractionSource() }
                        val contentColor = if (item.selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .pressBounce(interactionSource)
                                .clip(indicatorShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = item.onClick,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = contentColor,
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

@Composable
public fun HAudioGlassScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    val screenHazeState = remember { HazeState() }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CompositionLocalProvider(LocalHazeState provides screenHazeState) {
                topBar()
            }
        },
        floatingActionButton = floatingActionButton,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = screenHazeState),
        ) {
            CompositionLocalProvider(LocalHazeState provides null) {
                content(innerPadding)
            }
        }
    }
}

@Composable
public fun Modifier.liquidGlassTopBar(): Modifier {
    val visualStyle = LocalVisualStyle.current
    if (visualStyle != VisualStyle.LIQUID_GLASS) return this
    val isDark = LocalIsDarkTheme.current
    val hazeState = LocalHazeState.current
    val surfaceColor = MaterialTheme.colorScheme.surface

    val blurBackdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null) {
        val baseAlpha = if (isDark) 0.72f else 0.78f
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = surfaceColor,
                tint = HazeTint(surfaceColor.copy(alpha = baseAlpha)),
                blurRadius = 28.dp,
                noiseFactor = 0.03f,
            ),
        )
    } else {
        Modifier.background(surfaceColor.copy(alpha = 0.92f))
    }

    val protectiveScrim = Brush.verticalGradient(
        colors = listOf(
            surfaceColor.copy(alpha = if (isDark) 0.44f else 0.36f),
            surfaceColor.copy(alpha = if (isDark) 0.16f else 0.10f),
        ),
    )

    return this
        .then(blurBackdrop)
        .background(protectiveScrim)
}

@Composable
public fun HAudioTopBarBottomHairline(modifier: Modifier = Modifier) {
    if (LocalVisualStyle.current != VisualStyle.LIQUID_GLASS) return
    val isDark = LocalIsDarkTheme.current
    val edgeHighlight = if (isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        edgeHighlight,
                        Color.Transparent,
                    ),
                ),
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun HAudioTopBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val visualStyle = LocalVisualStyle.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface

    val colors = if (visualStyle == VisualStyle.LIQUID_GLASS) {
        TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = onSurface,
            navigationIconContentColor = onSurface,
            actionIconContentColor = onSurface,
        )
    } else {
        TopAppBarDefaults.topAppBarColors(
            containerColor = surfaceColor,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            titleContentColor = onSurface,
            navigationIconContentColor = onSurface,
            actionIconContentColor = onSurface,
        )
    }

    CompositionLocalProvider(LocalContentColor provides onSurface) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .liquidGlassTopBar(),
        ) {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = navigationIcon ?: {},
                actions = actions,
                colors = colors,
            )

            HAudioTopBarBottomHairline(modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}
