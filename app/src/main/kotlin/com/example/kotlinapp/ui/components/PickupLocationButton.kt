package com.example.kotlinapp.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.kotlinapp.data.model.PickupPoint
import com.example.kotlinapp.data.model.WithdrawalRequest
import com.example.kotlinapp.data.repository.WoodWasteRepository
import kotlinx.coroutines.CancellationException

@Composable
fun PickupLocationButton(request: WithdrawalRequest) {
    val context = LocalContext.current
    var open by remember(request.id, request.status, request.updatedAt) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Ver punto de retiro") }
    if (open) {
        var point by remember { mutableStateOf<PickupPoint?>(null) }
        var message by remember { mutableStateOf("Cargando el punto privado…") }
        LaunchedEffect(request.id) {
            try {
                point = WoodWasteRepository.publicationLocation(request.wasteId, request.id)
                message = "Punto para este retiro. Al abrirlo en un mapa, compartirás las coordenadas con esa app."
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                message = "No pudimos mostrar el punto. Comprueba la conexión y que el retiro siga aceptado."
            }
        }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Punto de retiro") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(message)
                    point?.let { Text("${it.latitude}, ${it.longitude}") }
                }
            },
            confirmButton = {
                point?.let {
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${it.latitude},${it.longitude}")))
                            open = false
                        } catch (_: ActivityNotFoundException) {
                            message = "No encontramos una app de mapas. Puedes consultar las coordenadas aquí."
                        }
                    }) { Text("Abrir en mapa") }
                }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cerrar") } },
        )
    }
}
