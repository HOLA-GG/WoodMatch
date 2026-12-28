package com.example.kotlinapp.ui.pilot

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.kotlinapp.R
import kotlin.math.abs

/** Photo stays behind the information panel; only the handle region resizes it. */
@Composable
internal fun PhotoDetailSheet(
    title: String,
    image: String?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    var photoOpen by rememberSaveable(image) { mutableStateOf(false) }
    var fraction by rememberSaveable { mutableFloatStateOf(0.57f) }
    var dragging by remember { mutableStateOf(false) }
    val settledFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = spring(dampingRatio = 1f, stiffness = 500f),
        label = "Tamaño del panel",
    )
    val visibleFraction = if (dragging) fraction else settledFraction
    val density = LocalDensity.current
    val notch: Shape = remember(density) {
        val corner = with(density) { 28.dp.toPx() }
        val dip = with(density) { 18.dp.toPx() }
        val half = with(density) { 38.dp.toPx() }
        GenericShape { size, _ ->
            val c = corner.coerceAtMost(size.width / 4)
            moveTo(0f, c)
            quadraticBezierTo(0f, 0f, c, 0f)
            lineTo(size.width / 2 - half, 0f)
            cubicTo(size.width / 2 - half / 2, 0f, size.width / 2 - half / 2, dip, size.width / 2, dip)
            cubicTo(size.width / 2 + half / 2, dip, size.width / 2 + half / 2, 0f, size.width / 2 + half, 0f)
            lineTo(size.width - c, 0f)
            quadraticBezierTo(size.width, 0f, size.width, c)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer)
            .safeDrawingPadding().imePadding()) {
            val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.78f)
                .clickable(enabled = image != null, onClickLabel = "Ampliar fotografía") {
                    photoOpen = true
                }) {
                if (image != null) AsyncImage(
                    model = image, contentDescription = "Foto de $title",
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Image(painterResource(R.drawable.welcome_discover),
                    contentDescription = "Ilustración de madera recuperable; publicación sin fotografía",
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(24.dp))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, MaterialTheme.colorScheme.primaryContainer))))
            }
            FilledIconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface)) {
                Icon(Icons.Default.Close, "Cerrar detalle")
            }
            if (image == null) Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 16.dp),
                shape = CircleShape, color = MaterialTheme.colorScheme.surface,
            ) {
                Text("Sin fotografía compartida", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelSmall)
            }
            if (image != null) FilledIconButton(
                onClick = { photoOpen = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface),
            ) { Icon(Icons.Default.ZoomIn, "Ampliar fotografía de $title") }
            Surface(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(visibleFraction),
                shape = notch, color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column {
                    Box(Modifier.fillMaxWidth().height(48.dp)
                        .semantics {
                            contentDescription = "Ajustar tamaño del panel"
                            customActions = listOf(
                                CustomAccessibilityAction("Expandir información") { fraction = 0.9f; true },
                                CustomAccessibilityAction("Restaurar tamaño") { fraction = 0.57f; true },
                                CustomAccessibilityAction("Reducir información") { fraction = 0.32f; true },
                            )
                        }
                        .draggable(
                            state = rememberDraggableState { delta ->
                                fraction = (fraction - delta / heightPx).coerceIn(0.32f, 0.9f)
                            },
                            orientation = Orientation.Vertical,
                            onDragStarted = { dragging = true },
                            onDragStopped = {
                                fraction = listOf(0.32f, 0.57f, 0.9f).minBy { abs(it - fraction) }
                                dragging = false
                            }
                        ), contentAlignment = Alignment.Center) {
                        Box(Modifier.padding(top = 12.dp).width(32.dp).height(4.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                    Box(Modifier.weight(1f)) { content() }
                }
            }
        }
    }
    if (photoOpen && image != null) MaterialPhotoViewer(title, image) { photoOpen = false }
}

/** Inspection canvas: original fit, bounded panning, pinch and double-tap zoom. */
@Composable
internal fun MaterialPhotoViewer(title: String, image: String, onDismiss: () -> Unit) {
    var zoom by rememberSaveable(image) { mutableFloatStateOf(1f) }
    var offsetX by rememberSaveable(image) { mutableFloatStateOf(0f) }
    var offsetY by rememberSaveable(image) { mutableFloatStateOf(0f) }
    var ratio by remember(image) { mutableFloatStateOf(1f) }
    var failed by remember(image) { mutableStateOf(false) }
    var loading by remember(image) { mutableStateOf(true) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cerrar visor de fotografía") }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .testTag("material_photo_canvas")) {
                    val w = constraints.maxWidth.toFloat()
                    val h = constraints.maxHeight.toFloat()
                    val fitWidth = minOf(w, h * ratio)
                    val fitHeight = minOf(h, w / ratio)
                    fun transform(scale: Float, dx: Float = 0f, dy: Float = 0f) {
                        val next = scale.coerceIn(1f, 5f)
                        val maxX = ((fitWidth * next - w) / 2).coerceAtLeast(0f)
                        val maxY = ((fitHeight * next - h) / 2).coerceAtLeast(0f)
                        zoom = next
                        offsetX = (offsetX + dx).coerceIn(-maxX, maxX)
                        offsetY = (offsetY + dy).coerceIn(-maxY, maxY)
                    }
                    LaunchedEffect(w, h, ratio) { transform(zoom) }
                    AsyncImage(
                        model = image, contentDescription = "Fotografía ampliable de $title",
                        contentScale = ContentScale.Fit,
                        onLoading = { loading = true; failed = false },
                        onSuccess = { state ->
                            loading = false
                            val drawable = state.result.drawable
                            if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0)
                                ratio = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight
                        },
                        onError = { loading = false; failed = true },
                        modifier = Modifier.fillMaxSize()
                            .pointerInput(image, w, h, ratio) {
                                detectTransformGestures { _, pan, scale, _ ->
                                    transform(zoom * scale, pan.x, pan.y)
                                }
                            }
                            .pointerInput(image, w, h, ratio) {
                                detectTapGestures(onDoubleTap = {
                                    transform(if (zoom > 1f) 1f else 2.5f)
                                })
                            }
                            .graphicsLayer {
                                scaleX = zoom; scaleY = zoom
                                translationX = offsetX; translationY = offsetY
                            },
                    )
                    if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                    if (failed) Text("No se pudo cargar la foto. Cierra el visor y vuelve a intentarlo.",
                        Modifier.align(Alignment.Center).padding(24.dp),
                        color = MaterialTheme.colorScheme.error)
                    Row(Modifier.align(Alignment.BottomCenter).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(enabled = zoom > 1f, onClick = { transform(zoom - 0.5f) }) {
                            Icon(Icons.Default.ZoomOut, "Alejar fotografía")
                        }
                        Surface(color = MaterialTheme.colorScheme.surface, shape = CircleShape) {
                            Text("${(zoom * 100).toInt()} %", Modifier.padding(12.dp))
                        }
                        FilledTonalIconButton(enabled = zoom < 5f, onClick = { transform(zoom + 0.5f) }) {
                            Icon(Icons.Default.ZoomIn, "Acercar fotografía")
                        }
                        FilledTonalIconButton(onClick = { transform(1f) }) {
                            Icon(Icons.Default.RestartAlt, "Restablecer fotografía")
                        }
                    }
                }
                Text("Pellizca para ampliar · Arrastra para inspeccionar · Doble toque para restablecer",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
