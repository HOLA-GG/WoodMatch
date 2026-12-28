package com.example.kotlinapp.ui.pilot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.kotlinapp.R
import com.example.kotlinapp.data.model.*
import com.example.kotlinapp.data.network.PilotApi
import com.example.kotlinapp.data.repository.*
import com.example.kotlinapp.ui.screens.OsmNativeMapView
import kotlinx.coroutines.launch

@Composable
fun PilotHome(
    onMap: () -> Unit,
    onCreate: () -> Unit,
    onSpecies: () -> Unit,
    onCatalog: () -> Unit,
    onEntities: () -> Unit = {},
    onNotifications: () -> Unit = {},
    onProfile: () -> Unit = {},
    onEdit: (WoodWasteItem) -> Unit = {},
) {
    val user by AuthRepository.currentUser.collectAsState()
    val receiver = user?.typedRole == UserRole.RECEPTOR
    val mixed = user?.typedRole == UserRole.MIXTO
    val all by WoodWasteRepository.items.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { PilotPreferences.store(context) }
    val sectorKey = "preferred_sector_${user?.uid.orEmpty()}"
    var sector by rememberSaveable(user?.uid) {
        mutableStateOf(prefs.getString(sectorKey, user?.sectorSuba ?: "TODOS").orEmpty().takeIf {
            it == "TODOS" || it in SubaSectors.names
        } ?: "TODOS")
    }
    var sectorMenu by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val materials = all.filter {
        it.status in listOf("DISPONIBLE", "HALLAZGO") &&
            (sector == "TODOS" || it.subaSector == sector) &&
            (query.isBlank() || "${it.title} ${it.wasteType} ${it.description}".contains(query, true))
    }.sortedByDescending { it.createdAt }
    var selectedHomeId by rememberSaveable(user?.uid) { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = onProfile, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Person, "Abrir mi perfil")
                }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    TextButton(onClick = { sectorMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp))
                        Text(if (sector == "TODOS") "Todo Suba" else sector,
                            Modifier.weight(1f).padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.Default.ExpandMore, null)
                    }
                    DropdownMenu(expanded = sectorMenu, onDismissRequest = { sectorMenu = false }) {
                        (listOf("TODOS") + SubaSectors.names).forEach { option ->
                            DropdownMenuItem(
                                text = { Text(if (option == "TODOS") "Todos los sectores de Suba" else option) },
                                leadingIcon = { if (sector == option) Icon(Icons.Default.Check, null) },
                                onClick = {
                                    sector = option
                                    prefs.edit().putString(sectorKey, option).apply()
                                    sectorMenu = false
                                },
                            )
                        }
                    }
                }
                OutlinedIconButton(onClick = onNotifications, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.NotificationsNone, "Notificaciones y avisos")
                }
            }
        }
        item {
            Text("Hola, ${user?.name?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: "explorador"}",
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            Text("Encuentra madera.\nImagina su nueva vida.",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.onSurface)
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Busca tablas, estibas, podas…") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, "Limpiar búsqueda")
                    }
                },
                singleLine = true, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            HomeHero(receiver, if (receiver) onCatalog else onCreate)
        }
        item {
            Text("Tu comunidad a un toque", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShortcut("Álbum botánico", "Tus plantas y cuidados", Icons.Default.LocalFlorist,
                    onSpecies, Modifier.weight(1f), colors.secondaryContainer, colors.onSecondaryContainer)
                HomeShortcut("Entidades", "Madera y carpintería", Icons.Default.Business,
                    onEntities, Modifier.weight(1f), colors.tertiaryContainer, colors.onTertiaryContainer)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Materiales para transformar", style = MaterialTheme.typography.titleLarge)
                    Text(if (sector == "TODOS") "En los sectores de Suba" else "En $sector",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                TextButton(onClick = onCatalog) { Text("Ver todos") }
            }
        }
        if (materials.isEmpty()) item {
            ActionCard(if (query.isBlank()) "Aquí empieza tu próxima oportunidad" else "Sin coincidencias",
                if (query.isBlank()) "Explora el mapa o prueba otro sector de Suba."
                else "Prueba otro material o cambia tu sector preferido.", Icons.Default.Map, onMap)
        }
        items(materials.take(4).chunked(2)) { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { item ->
                    Box(Modifier.weight(1f)) { EntryCard(item) { selectedHomeId = item.id } }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            ActionCard("Explorar el mapa", "Ubica oportunidades en tu sector preferido",
                Icons.Default.Map, onMap)
        }
        if (mixed) item {
            ActionCard("Crear una publicación", "Comparte una oferta o un hallazgo",
                Icons.Default.Add, onCreate)
        }
        if (receiver) item {
            TextButton(onClick = onCreate, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Default.AddLocationAlt, null)
                Spacer(Modifier.width(8.dp))
                Text("Reportar un hallazgo (opcional)")
            }
        }
        if (receiver || mixed) item { MaterialNotifications() }
        if (!PilotApi.configured) item {
            StatusMessage("La comunidad estará disponible al completar la conexión. Mientras tanto, explora tu álbum botánico.")
        }
        item {
            Text("Descubre · Comparte · Aprovecha", style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant)
        }
    }
    all.find { it.id == selectedHomeId }?.let { selected ->
        EntryDetail(selected, { selectedHomeId = null }, onEdit)
    }
}

@Composable
private fun HomeHero(receiver: Boolean, onAction: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
            val copy: @Composable ColumnScope.() -> Unit = {
                Text("Un nuevo ciclo empieza contigo",
                    style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer)
                Text(if (receiver) "Encuentra lo que puedes aprovechar."
                    else "Comparte madera que aún tiene mucho por dar.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer)
                Button(onClick = onAction) { Text(if (receiver) "Explorar" else "Publicar") }
            }
            if (stacked) Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                copy()
                Image(painterResource(R.drawable.welcome_share), null,
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(150.dp))
            } else Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), content = copy)
                Image(painterResource(R.drawable.welcome_share), null, contentScale = ContentScale.Fit,
                    modifier = Modifier.weight(0.85f).height(180.dp))
            }
        }
    }
}

@Composable
private fun HomeShortcut(
    title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit, modifier: Modifier,
    color: androidx.compose.ui.graphics.Color, contentColor: androidx.compose.ui.graphics.Color,
) {
    Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = color, contentColor = contentColor)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
            Icon(Icons.Default.ArrowOutward, null, Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(25.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CommunityScreen(
    mapFirst: Boolean = false,
    onCreate: () -> Unit,
    onEdit: (WoodWasteItem) -> Unit,
    onEntities: () -> Unit = {},
) {
    val all by WoodWasteRepository.items.collectAsState()
    val error by WoodWasteRepository.error.collectAsState()
    val cached by WoodWasteRepository.fromCache.collectAsState()
    val loading by WoodWasteRepository.loading.collectAsState()
    var showMap by rememberSaveable(mapFirst) { mutableStateOf(mapFirst) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("TODOS") }
    var category by rememberSaveable { mutableStateOf("TODOS") }
    var status by rememberSaveable { mutableStateOf("TODOS") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val user by AuthRepository.currentUser.collectAsState()
    var sector by rememberSaveable(user?.uid) {
        mutableStateOf(PilotPreferences.store(context)
            .getString("preferred_sector_${user?.uid.orEmpty()}", user?.sectorSuba ?: "TODOS")
            .orEmpty().takeIf { it == "TODOS" || it in SubaSectors.names } ?: "TODOS")
    }
    LaunchedEffect(user?.uid) {
        sector = PilotPreferences.store(context)
            .getString("preferred_sector_${user?.uid.orEmpty()}", user?.sectorSuba ?: "TODOS")
            .orEmpty().takeIf { it == "TODOS" || it in SubaSectors.names } ?: "TODOS"
    }
    var material by rememberSaveable { mutableStateOf("TODOS") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = all.filter { it.status in listOf("HALLAZGO", "DISPONIBLE", "RESERVADO") }
    val visible =
        active.filter {
            (query.isBlank() ||
                "${it.title} ${it.description} ${it.wasteType}"
                    .contains(query, ignoreCase = true)) &&
                (kind == "TODOS" || it.entryType == kind) &&
                (category == "TODOS" || it.category == category) &&
                (status == "TODOS" || it.status == status) &&
                (sector == "TODOS" || it.subaSector == sector) &&
                (material == "TODOS" || it.wasteType == material)
        }
    val selected = all.find { it.id == selectedId }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val filterMaxHeight = (maxHeight * 0.30f).coerceIn(96.dp, 220.dp)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (showMap) "Mapa de Suba" else "La comunidad comparte",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showMap = !showMap }) {
                Icon(
                    if (showMap) Icons.Default.ViewList else Icons.Default.Map,
                    if (showMap) "Ver lista accesible" else "Ver mapa",
                )
            }
            IconButton(onClick = { filters = !filters }) {
                Icon(Icons.Default.Tune, "Mostrar u ocultar filtros")
            }
        }
        if (!showMap) {
            TextButton(onClick = onEntities, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Default.Business, null)
                Spacer(Modifier.width(8.dp))
                Text("Entidades de Suba")
            }
        }
        if (!showMap || filters) OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar madera, muebles, estibas…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            singleLine = true,
        )
        AnimatedVisibility(visible = filters) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = filterMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ChoiceRow(
                    listOf("TODOS" to "Todos", "HALLAZGO" to "Hallazgos", "OFERTA" to "Ofertas"),
                    kind,
                ) {
                    kind = it
                }
                ChoiceRow(
                    listOf(
                        "TODOS" to "Cualquier estado",
                        "DISPONIBLE" to "Disponible",
                        "RESERVADO" to "Reservado",
                        "HALLAZGO" to "Hallazgo",
                    ),
                    status,
                ) {
                    status = it
                }
                ChoiceRow(
                    listOf("TODOS" to "Todo material") + MaterialKinds.map { it to it },
                    material,
                ) {
                    material = it
                }
                ChoiceRow(
                    listOf("TODOS" to "Todas las categorías") +
                        WasteCategory.entries.map { it.name to it.displayName },
                    category,
                ) {
                    category = it
                }
                ChoiceRow(
                    listOf("TODOS" to "Todos los sectores") + SubaSectors.names.map { it to it },
                    sector,
                ) {
                    sector = it
                    PilotPreferences.store(context).edit()
                        .putString("preferred_sector_${user?.uid.orEmpty()}", it).apply()
                }
            }
        }
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Sincronizando la comunidad…", style = MaterialTheme.typography.labelMedium)
        }
        if (!AuthRepository.isAuthenticated)
            Text("Inicia sesión para ver la comunidad y compartir material.")
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { WoodWasteRepository.refreshSession() }) { Text("Actualizar") }
        }
        if (cached)
            Text(
                "Mostrando datos guardados. Las acciones necesitan conexión.",
                style = MaterialTheme.typography.labelMedium,
            )
        if (!showMap || filters) Text(
            "${visible.size} publicaciones · Hasta 100 publicaciones comunitarias por vista",
            style = MaterialTheme.typography.labelMedium,
        )
        if (showMap) {
            OsmNativeMapView(
                wasteItems = visible,
                centerLat = SubaSectors.findByName(sector)?.referenceLatitude ?: 4.745,
                centerLng = SubaSectors.findByName(sector)?.referenceLongitude ?: -74.085,
                zoomLevel = 13,
                onWasteSelected = { selectedId = it.id },
                modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
            )
            if (filters) Text(
                "Verde: disponible · Amarillo: hallazgo · Azul: reservado. Toca un punto para ver el estado.",
                style = MaterialTheme.typography.labelSmall,
            )
        } else
            LazyVerticalGrid(
                columns = GridCells.Adaptive(180.dp),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                if (visible.isEmpty() && !loading)
                    item {
                        Text("Aún no hay publicaciones con estos filtros.")
                        TextButton(onClick = onCreate) { Text("Compartir un hallazgo o material") }
                    }
                items(visible, key = { it.id }) { item -> EntryCard(item) { selectedId = item.id } }
            }
    }
    }
    if (selected != null)
        EntryDetail(
            selected,
            onDismiss = { selectedId = null },
            onEdit = {
                selectedId = null
                onEdit(it)
            },
        )
    else if (selectedId != null)
        AlertDialog(
            onDismissRequest = { selectedId = null },
            title = { Text("La publicación cambió") },
            text = {
                Text(
                    "Puede haber sido retirada o recolectada. Actualiza la comunidad para ver los materiales disponibles."
                )
            },
            confirmButton = { TextButton(onClick = { selectedId = null }) { Text("Entendido") } },
        )
}

@Composable
fun EntryCard(item: WoodWasteItem, onClick: () -> Unit) {
    var photo by remember(item.id, item.imagePath) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.id, item.imagePath) {
        photo = runCatching { WoodWasteRepository.photoUrl(item) }.getOrNull()
    }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Box(Modifier.fillMaxWidth().height(160.dp).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Inventory2, null, Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer)
            photo?.let { AsyncImage(model = it, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface) {
                Text(item.typedStatus.displayName, Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            Text("${item.wasteType} · ${item.subaSector}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (item.entryType == "HALLAZGO") "Hallazgo · No reservable" else item.formattedQuantity,
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Icon(Icons.Default.ArrowOutward, null, Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDetail(
    item: WoodWasteItem,
    onDismiss: () -> Unit,
    onEdit: (WoodWasteItem) -> Unit,
) {
    val user by AuthRepository.currentUser.collectAsState()
    val scope = rememberCoroutineScope()
    var image by remember(item.id, item.imagePath) { mutableStateOf<String?>(null) }
    var photoLoading by remember(item.id, item.imagePath) { mutableStateOf(false) }
    var photoError by remember(item.id, item.imagePath) { mutableStateOf(false) }
    var photoRetry by remember(item.id, item.imagePath) { mutableIntStateOf(0) }
    var message by remember(item.id) { mutableStateOf<String?>(null) }
    var reporting by rememberSaveable(item.id) { mutableStateOf(false) }
    var reportReason by rememberSaveable(item.id) { mutableStateOf("Contenido ajeno a WoodMatch") }
    var reportDetail by rememberSaveable(item.id) { mutableStateOf("") }
    var reportId by rememberSaveable(item.id) { mutableStateOf(PilotApi.operationId()) }
    var requesting by rememberSaveable(item.id) { mutableStateOf(false) }
    var use by rememberSaveable(item.id) { mutableStateOf("") }
    var date by rememberSaveable(item.id) { mutableStateOf("") }
    var quantity by rememberSaveable(item.id) { mutableStateOf("") }
    var note by rememberSaveable(item.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val op = rememberSaveable(item.id, use, date, quantity, note) { PilotApi.operationId() }
    LaunchedEffect(item.id, item.imagePath, photoRetry) {
        photoLoading = true
        photoError = false
        try {
            runCatching { WoodWasteRepository.photoUrl(item) }
                .onSuccess { image = it }
                .onFailure { photoError = true }
        } finally {
            photoLoading = false
        }
    }
    PhotoDetailSheet(title = item.title, image = image, onDismiss = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                item.typedStatus.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(item.title, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            if (photoLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Preparando fotografía…", style = MaterialTheme.typography.labelMedium)
            }
            if (photoError) {
                Text("No se pudo cargar la fotografía.", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { photoRetry++ }) { Text("Reintentar fotografía") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(Modifier.weight(1f), shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Forest, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(item.wasteType, style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Material", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Card(Modifier.weight(1f), shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Recycling, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text(item.materialState, style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text("Estado del material", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }
            if (item.entryType != "HALLAZGO") Text(item.formattedQuantity,
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            MaterialPublisher(item)
            Text("Sobre este material", style = MaterialTheme.typography.titleMedium)
            Text(item.description.ifBlank { "El publicador aún no ha añadido una descripción." })
            MaterialLocation(item)
            if (item.authorId == user?.uid && item.status in listOf("HALLAZGO", "DISPONIBLE"))
                Button(onClick = { onEdit(item) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text("Editar o convertir publicación") }
            if (
                item.authorId != user?.uid &&
                    item.isAvailable &&
                    item.entryType != "HALLAZGO" &&
                    user?.canRequest == true
            ) {
                if (!requesting)
                    Button(onClick = { requesting = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text("Solicitar recolección") }
                else {
                    OutlinedTextField(
                        value = use,
                        onValueChange = { use = it.take(500) },
                        label = { Text("¿Para qué lo usarás?") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = date,
                        onValueChange = { date = it.take(10) },
                        label = { Text("Fecha propuesta (AAAA-MM-DD)") },
                        isError = date.isNotEmpty() && !WithdrawalInput.isCurrentDate(date),
                        supportingText = { Text("Elige una fecha real, de hoy en adelante.") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it.take(100) },
                        label = { Text("Cantidad que necesitas") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(1000) },
                        label = { Text("Mensaje (opcional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = !busy && WithdrawalInput.error(use, date, quantity, note) == null,
                        onClick = {
                            if (busy) return@Button
                            busy = true
                            scope.launch {
                                WoodWasteRepository.request(item.id, use, date, quantity, note, op)
                                    .onSuccess {
                                        message =
                                            "Solicitud enviada. Sigue su estado en Mi actividad."
                                        requesting = false
                                    }
                                    .onFailure { message = it.message }
                                busy = false
                            }
                        },
                    ) {
                        Text(if (busy) "Enviando…" else "Enviar solicitud")
                    }
                }
            } else if (item.authorId != user?.uid && item.isAvailable && user?.canRequest != true)
                Text("Las solicitudes de material están disponibles para cuentas receptoras o mixtas.")
            if (user != null && item.authorId != user?.uid) {
                TextButton(onClick = { reporting = !reporting }) { Icon(Icons.Default.Flag, null); Spacer(Modifier.width(8.dp)); Text("Reportar publicación") }
                if (reporting) {
                    Text("Ayúdanos a cuidar la comunidad", style = MaterialTheme.typography.titleMedium)
                    listOf("Contenido ajeno a WoodMatch", "Fotografía incorrecta", "Spam o publicidad", "Contenido inapropiado", "Otro motivo").forEach { reason ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = reportReason == reason, onClick = { reportReason = reason })
                            Text(reason)
                        }
                    }
                    OutlinedTextField(reportDetail, { reportDetail = it.take(1000) }, label = { Text("Información adicional (opcional)") }, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !busy, onClick = {
                        if (busy) return@Button
                        busy = true
                        scope.launch {
                            runCatching { PilotApi.call("createSupportCase", mapOf("id" to reportId, "type" to "MODERACION", "subject" to reportReason, "detail" to reportDetail.ifBlank { reportReason }, "publicationId" to item.id)) }
                                .onSuccess { message = "Reporte recibido. Sigue la respuesta en Perfil → Ayuda y participación."; reporting = false; reportId = PilotApi.operationId() }
                                .onFailure { message = it.message }
                            busy = false
                        }
                    }) { Text("Enviar reporte") }
                }
            }
            message?.let { StatusMessage(it) }
            TextButton(onClick = onDismiss) { Text("Cerrar") }
            Spacer(Modifier.height(24.dp))
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaterialPublisher(item: WoodWasteItem) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val name = item.authorName.ifBlank { "Miembro de WoodMatch" }
    val phone = item.authorPhone.filter { it.isDigit() || it == '+' }
        .takeIf { it.matches(Regex("\\+?[0-9]{7,15}")) && AuthRepository.isAuthenticated }
    fun open(intent: android.content.Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            android.widget.Toast.makeText(context, "No hay una aplicación disponible para esta acción.",
                android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    Card(shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text("Publicado por · Comunidad WoodMatch", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (phone != null) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(item.authorPhone, style = MaterialTheme.typography.bodyMedium)
                }
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = {
                        open(android.content.Intent(android.content.Intent.ACTION_DIAL,
                            android.net.Uri.fromParts("tel", phone, null)))
                    }) { Icon(Icons.Default.Call, null); Spacer(Modifier.width(8.dp)); Text("Llamar") }
                    OutlinedButton(onClick = {
                        open(android.content.Intent(android.content.Intent.ACTION_SENDTO,
                            android.net.Uri.fromParts("smsto", phone, null)))
                    }) { Icon(Icons.Default.ChatBubbleOutline, null); Spacer(Modifier.width(8.dp)); Text("Mensaje") }
                }
            } else Text("El contacto no está compartido en esta publicación. Usa la solicitud de recolección para coordinar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MaterialLocation(item: WoodWasteItem) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val exact = item.locationConfirmed && item.exactLocationConsent &&
        item.exactLatitude.isFinite() && item.exactLongitude.isFinite() &&
        item.exactLatitude in -90.0..90.0 && item.exactLongitude in -180.0..180.0
    Card(shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
                Text("Ubicación y referencias", style = MaterialTheme.typography.titleMedium)
            }
            androidx.compose.foundation.text.selection.SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${item.subaSector} · Suba, Bogotá")
                    Text(if (exact && item.referenceAddress.isNotBlank()) item.referenceAddress
                        else "Dirección de referencia no compartida", style = MaterialTheme.typography.bodySmall)
                    if (exact) Text(
                        String.format(java.util.Locale.US, "Latitud %.5f · Longitud %.5f", item.exactLatitude, item.exactLongitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text("Se muestra el sector. La ubicación exacta no está compartida.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (exact) OutlinedButton(onClick = {
                val uri = android.net.Uri.parse("geo:${item.exactLatitude},${item.exactLongitude}?q=${item.exactLatitude},${item.exactLongitude}")
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
                    .onFailure { android.widget.Toast.makeText(context, "No se pudo abrir la aplicación de mapas.",
                        android.widget.Toast.LENGTH_SHORT).show() }
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.NearMe, null); Spacer(Modifier.width(8.dp)); Text("Abrir ubicación en mapas")
            }
        }
    }
}

@com.example.kotlinapp.ui.preview.WoodMatchPreviews
@androidx.compose.runtime.Composable
private fun CommunityScreenDesignPreview() {
    com.example.kotlinapp.ui.preview.PreviewFrame { PilotHome({}, {}, {}, {}) }
}

@com.example.kotlinapp.ui.preview.WoodMatchPreviews
@Composable
private fun MaterialSearchDesignPreview() {
    com.example.kotlinapp.ui.preview.PreviewFrame { CommunityScreen(onCreate = {}, onEdit = {}) }
}

@com.example.kotlinapp.ui.preview.WoodMatchPreviews
@Composable
private fun CommunityMapDesignPreview() {
    com.example.kotlinapp.ui.preview.PreviewFrame { CommunityScreen(mapFirst = true, onCreate = {}, onEdit = {}) }
}

private fun previewMaterial() = WoodWasteItem(
    id = "preview-material", title = "Tablas de pino recuperadas",
    description = "Tablas en buen estado para un nuevo proyecto de carpintería.",
    wasteType = "Tablas", quantityValue = 12.0, quantityUnit = "unidades",
    subaSector = "Suba Centro", authorName = "Comunidad WoodMatch"
)

@com.example.kotlinapp.ui.preview.WoodMatchPreviews
@Composable
private fun MaterialCardDesignPreview() {
    com.example.kotlinapp.ui.preview.PreviewFrame { EntryCard(previewMaterial(), {}) }
}

@com.example.kotlinapp.ui.preview.WoodMatchPreviews
@Composable
private fun MaterialDetailDesignPreview() {
    com.example.kotlinapp.ui.preview.PreviewFrame { EntryDetail(previewMaterial(), {}, {}) }
}
