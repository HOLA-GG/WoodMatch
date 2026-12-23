package com.example.kotlinapp.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.kotlinapp.ui.theme.WoodMatchTheme

private data class WoodMatchDestination(val label: String, val route: String, val icon: ImageVector)

@Composable
fun WoodMatchBottomNav(
    currentRoute: String,
    guest: Boolean = false,
    onNavigate: (String) -> Unit,
) {
    val items = if (guest) {
        listOf(
            WoodMatchDestination("Explorar", "guest", Icons.Default.Explore),
            WoodMatchDestination("Mapa", "guest_map", Icons.Default.Map),
            WoodMatchDestination("Cuenta", "login", Icons.Default.Person),
        )
    } else {
        listOf(
            WoodMatchDestination("Explorar", "explore", Icons.Default.Explore),
            WoodMatchDestination("Actividad", "my_activity", Icons.Default.ReceiptLong),
            WoodMatchDestination("Perfil", "profile", Icons.Default.Person),
        )
    }
    val labelHeight = with(LocalDensity.current) {
        MaterialTheme.typography.labelSmall.lineHeight.toDp() * 2
    }
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier.heightIn(min = 88.dp),
        ) {
            items.forEach { destination ->
                val selected = currentRoute == destination.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { if (!selected) onNavigate(destination.route) },
                    icon = { Icon(destination.icon, null, Modifier.size(24.dp)) },
                    label = {
                        Text(
                            text = destination.label,
                            modifier = Modifier.fillMaxWidth().heightIn(min = labelHeight),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.testTag("nav_${destination.route}"),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WoodMatchBottomNavPreview() {
    WoodMatchTheme { WoodMatchBottomNav(currentRoute = "explore", onNavigate = {}) }
}
