package com.example.kotlinapp.data.network

import com.example.kotlinapp.BuildConfig
import com.example.kotlinapp.data.repository.AuthRepository
import com.google.firebase.auth.FirebaseAuth
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

class PilotApiException(val status: Int, val code: String, message: String) : Exception(message)

object PilotApi {
    val configured: Boolean
        get() = BuildConfig.WOODMATCH_API_URL.isNotBlank()

    fun operationId(): String = UUID.randomUUID().toString()

    suspend fun call(operation: String, data: Map<String, Any?> = emptyMap()): JSONObject {
        val uid = AuthRepository.currentUser.value?.uid
        check(AuthRepository.isAuthenticated) { "Inicia sesión para continuar." }
        return request(operation, data, expectedUid = uid)
    }

    suspend fun verifyClientAccess(uid: String) {
        val result = request("clientAccess", emptyMap(), expectedUid = uid)
        if (!result.optBoolean("community")) {
            throw PilotApiException(503, "invalid_response", "No pudimos confirmar el acceso al piloto.")
        }
    }

    private suspend fun request(
        operation: String,
        data: Map<String, Any?>,
        expectedUid: String? = null,
    ): JSONObject =
        withContext(Dispatchers.IO) {
            if (!configured) {
                throw PilotApiException(503, "not_configured",
                    "Esta versión todavía no está conectada al piloto. Puedes explorar como invitado.")
            }
            val user = FirebaseAuth.getInstance().currentUser?.takeUnless { it.isAnonymous }
            if (user == null || (expectedUid != null && expectedUid != user.uid)) {
                throw PilotApiException(401, "auth", "Vuelve a iniciar sesión para continuar.")
            }
            val token =
                user.getIdToken(false).await()?.token
                    ?: throw PilotApiException(401, "auth", "Vuelve a iniciar sesión para continuar.")
            val connection =
                URL(BuildConfig.WOODMATCH_API_URL).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 60000
                connection.instanceFollowRedirects = false
                connection.doOutput = true
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("X-WoodMatch-Version", BuildConfig.VERSION_NAME)
                val body =
                    JSONObject()
                        .put("operation", operation)
                        .put("data", JSONObject(data))
                        .toString()
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val ok = status in 200..299
                val stream = if (ok) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
                val parsed = runCatching { JSONObject(response) }.getOrElse { JSONObject() }
                if (!ok) {
                    PilotTelemetry.remoteFailure(operation, status)
                    val error = parsed.optJSONObject("error")
                    throw PilotApiException(
                        status,
                        error?.optString("code")?.takeIf { it.isNotBlank() } ?: "remote_error",
                        error?.optString("message")?.takeIf { it.isNotBlank() }
                            ?: "No se pudo completar la operación. Comprueba tu conexión.",
                    )
                }
                parsed.optJSONObject("data") ?: error("No se recibió una respuesta válida.")
            } finally {
                connection.disconnect()
            }
        }
}
