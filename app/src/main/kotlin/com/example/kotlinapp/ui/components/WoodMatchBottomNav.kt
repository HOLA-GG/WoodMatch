package com.example.kotlinapp.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.example.kotlinapp.data.model.SeasonalTheme
import com.example.kotlinapp.ui.theme.WoodMatchTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private data class WoodMatchDestination(
    val label: String,
    val route: String,
    val icon: ImageVector,
    val prominent: Boolean = false,
)

/** Role changes the shortcuts, never the server's authorization decisions. */
@Composable
fun WoodMatchBottomNav(
    currentRoute: String,
    role: String = "GENERADOR",
    onNavigate: (String) -> Unit,
) {

    val items = if (role.uppercase() == "INVITADO") {
        listOf(
            WoodMatchDestination("Inicio", "guest", Icons.Default.Home),
            WoodMatchDestination("Mapa", "guest_map", Icons.Default.Map),
            WoodMatchDestination("Cuenta", "login", Icons.Default.Person, true),
        )
    } else {
        val roleName = role.uppercase()
        buildList {
            add(WoodMatchDestination("Inicio", "dashboard", Icons.Default.Home))
            add(WoodMatchDestination("Mapa", "tree_map", Icons.Default.Map))
            if (roleName in setOf("GENERADOR", "MIXTO"))
                add(WoodMatchDestination("Crear", "report_tree", Icons.Default.Add, true))
            if (roleName != "GENERADOR")
                add(WoodMatchDestination("Buscar", "view_reports", Icons.Default.Search, true))
            add(WoodMatchDestination("Actividad", "my_activity", Icons.AutoMirrored.Filled.ReceiptLong))
            add(WoodMatchDestination("Perfil", "profile", Icons.Default.Person))
        }
    }
    val colors = MaterialTheme.colorScheme
    // Reserve space for the widest label, so changing tabs cannot change row count.
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    val labelExtra = with(density) {
        items.filterNot { it.prominent }.maxOf {
            measurer.measure(AnnotatedString(it.label), labelStyle).size.width
        }.toDp() + 8.dp
    }
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(
            WindowInsets.navigationBars.union(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ).padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = colors.onSurface,
            contentColor = colors.surface,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            BoxWithConstraints(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                val availableWidth = this.maxWidth
                val minimumRowWidth = 48.dp * items.size + 2.dp * (items.size - 1)
                // Give the label only the space left after all 48 dp targets fit.
                val availableLabel = (availableWidth - minimumRowWidth).coerceAtLeast(0.dp)
                val rowLabelExtra = minOf(labelExtra, availableLabel)
                val itemsPerRow = ((availableWidth + 2.dp) / 50.dp).toInt()
                    .coerceIn(1, items.size)
                val rows = if (availableWidth >= minimumRowWidth) listOf(items)
                    else items.chunked(minOf(itemsPerRow, (items.size + 1) / 2))
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            rowItems.forEach { destination ->
                                key(destination.route) {
                                    ExpandingNavigationItem(
                                        destination, currentRoute == destination.route,
                                        if (rows.size == 1) rowLabelExtra else labelExtra,
                                        labelStyle, onNavigate,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandingNavigationItem(
    destination: WoodMatchDestination,
    selected: Boolean,
    labelExtra: Dp,
    labelStyle: TextStyle,
    onNavigate: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val showLabel = selected && !destination.prominent
    // All items share the same timing: the outgoing width transfers to the incoming item.
    val expansion by animateFloatAsState(
        targetValue = if (showLabel) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "nav_expansion_${destination.route}",
    )
    Surface(
        shape = CircleShape,
        color = when {
            destination.prominent && selected -> colors.primary
            destination.prominent -> colors.primaryContainer
            selected -> colors.surface
            else -> colors.onSurface
        },
        contentColor = when {
            destination.prominent && selected -> colors.onPrimary
            destination.prominent -> colors.onPrimaryContainer
            selected -> colors.onSurface
            else -> colors.surface
        },
        border = if (destination.prominent)
            BorderStroke(if (selected) 2.dp else 1.dp, colors.outline) else null,
        modifier = Modifier
            .width(48.dp + labelExtra * expansion)
            .heightIn(min = 48.dp)
            .testTag("nav_${destination.route}")
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = { if (!selected) onNavigate(destination.route) },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = when (destination.route) {
                    "my_activity" -> "Mi actividad"
                    "report_tree" -> "Crear publicación"
                    "view_reports" -> "Buscar materiales"
                    else -> destination.label
                }
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(destination.icon, contentDescription = null, modifier = Modifier.size(24.dp))
            AnimatedVisibility(
                visible = showLabel,
                enter = fadeIn(tween(180)) + expandHorizontally(
                    tween(240, easing = FastOutSlowInEasing), expandFrom = Alignment.Start,
                ),
                exit = fadeOut(tween(120)) + shrinkHorizontally(
                    tween(240, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Start,
                ),
            ) {
                Text(
                    destination.label,
                    Modifier.padding(start = 8.dp),
                    style = labelStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class NavigationThemePreview(val season: SeasonalTheme, val appearance: String)

private class NavigationThemes : PreviewParameterProvider<NavigationThemePreview> {
    override val values = SeasonalTheme.entries.asSequence().flatMap { season ->
        sequenceOf(
            NavigationThemePreview(season, "LIGHT"),
            NavigationThemePreview(season, "DARK"),
        )
    }
}

@Preview(showBackground = true, widthDp = 400)
@Composable
private fun WoodMatchBottomNavThemesPreview(
    @PreviewParameter(NavigationThemes::class) theme: NavigationThemePreview,
) {
    WoodMatchTheme(season = theme.season, appearance = theme.appearance) {
        Surface {
            Column {
                Text("${theme.season} · ${theme.appearance}")
                WoodMatchBottomNav("dashboard", "GENERADOR") {}
                WoodMatchBottomNav("view_reports", "RECEPTOR") {}
                WoodMatchBottomNav("my_activity", "MIXTO") {}
                WoodMatchBottomNav("guest_map", "INVITADO") {}
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 320, fontScale = 2f)
@Composable
private fun WoodMatchBottomNavLargeTextPreview() {
    WoodMatchTheme(textScale = 1.3f) {
        WoodMatchBottomNav("my_activity", "MIXTO") {}
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun WoodMatchBottomNavPreview() {
    WoodMatchTheme {
        WoodMatchBottomNav(
            currentRoute = "dashboard",
            role = "GENERADOR",
            onNavigate = {}
        )
    }
}
