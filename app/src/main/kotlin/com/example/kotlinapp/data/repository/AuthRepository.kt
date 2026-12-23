package com.example.kotlinapp.data.repository

import com.example.kotlinapp.data.model.User
import com.example.kotlinapp.data.model.UserRole
import com.example.kotlinapp.data.network.PilotApi
import com.example.kotlinapp.data.network.PilotApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import kotlinx.coroutines.CancellationException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

class PilotApprovalPendingException(message: String) : Exception(message)

object AuthRepository {
    data class SessionNotice(val message: String, val canRetry: Boolean)

    private val auth: FirebaseAuth? by lazy {
        try {
            FirebaseAuth.getInstance()
        } catch (_: Exception) {
            null
        }
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            FirebaseFirestore.getInstance()
        } catch (_: Exception) {
            null
        }
    }

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()
    private val _sessionNotice = MutableStateFlow<SessionNotice?>(null)
    val sessionNotice: StateFlow<SessionNotice?> = _sessionNotice.asStateFlow()

    fun ensureFirebaseSession() { /* No crear sesiones anónimas para operaciones protegidas. */ }

    suspend fun restoreSession(): Boolean {
        val uid = auth?.currentUser?.takeUnless { it.isAnonymous }?.uid ?: return false
        _sessionNotice.value = null
        _currentUser.value = null
        return try {
            establishSession(uid)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            rejectSession(error)
            false
        }
    }

    private suspend fun establishSession(uid: String): User {
        PilotApi.verifyClientAccess(uid)
        val profile = fetchUserProfile(uid)
            ?: throw PilotApiException(403, "account", "No se pudo encontrar tu perfil del piloto.")
        if (auth?.currentUser?.uid != uid) {
            throw PilotApiException(401, "auth", "Vuelve a iniciar sesión para continuar.")
        }
        _currentUser.value = profile
        return profile
    }

    private fun rejectSession(error: Exception): SessionNotice {
        _currentUser.value = null
        val notice = when (error) {
            is PilotApiException -> SessionNotice(
                when (error.code) {
                    "pilot_pending" -> "Tu cuenta está pendiente de aprobación. Contacta al equipo del piloto."
                    "web_only" -> "Esta cuenta se administra desde el panel web de WoodMatch."
                    "auth" -> "La sesión ya no está disponible. Inicia sesión de nuevo."
                    "not_configured" -> "Esta versión todavía no está conectada al piloto. Puedes explorar como invitado."
                    "account" -> "El perfil no está disponible. Si conservas tu cuenta, consulta al equipo del piloto."
                    else -> if (error.status >= 500) "No pudimos comprobar tu acceso. Intenta de nuevo."
                        else error.message.orEmpty()
                },
                error.status >= 500 && error.code != "not_configured",
            )
            is FirebaseNetworkException, is IOException ->
                SessionNotice("Sin conexión para comprobar tu acceso. Vuelve a intentar cuando tengas Internet.", true)
            is FirebaseFirestoreException -> if (error.code in setOf(
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                )) SessionNotice("No pudimos cargar tu perfil. Comprueba la conexión e inténtalo de nuevo.", true)
                else SessionNotice("No pudimos cargar tu perfil del piloto.", false)
            is FirebaseTooManyRequestsException ->
                SessionNotice("Hay demasiados intentos. Espera unos minutos antes de volver a intentar.", false)
            is FirebaseAuthException -> SessionNotice(
                when (error.errorCode) {
                    "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS",
                    "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" -> "Correo o contraseña incorrectos."
                    "ERROR_USER_DISABLED" -> "Tu cuenta no está disponible."
                    else -> "No se pudo iniciar sesión. Revisa tus datos e inténtalo de nuevo."
                },
                false,
            )
            else -> SessionNotice("No pudimos comprobar tu acceso. Intenta de nuevo.", true)
        }
        val withCredential = notice.copy(canRetry = notice.canRetry && auth?.currentUser != null)
        if (!withCredential.canRetry) auth?.signOut()
        _sessionNotice.value = withCredential
        return withCredential
    }

    val isAuthenticated: Boolean
        get() = auth?.currentUser?.let { !it.isAnonymous && it.uid == _currentUser.value?.uid } == true

    fun validateEmail(email: String): Boolean {
        val emailRegex = Regex("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")
        return email.length in 3..254 && emailRegex.matches(email)
    }

    fun validatePhone(phone: String): Boolean {
        val phoneRegex = Regex("^\\+57\\d{10}$")
        return phone.isNotBlank() && phoneRegex.matches(phone)
    }

    fun validatePassword(password: String): Boolean {
        val hasUpper = password.any { it.isUpperCase() }
        val hasLower = password.any { it.isLowerCase() }
        val hasDigit = password.any { it.isDigit() }
        return password.length >= 8 && hasUpper && hasLower && hasDigit
    }

    suspend fun login(email: String, pass: String): Result<User> {
        _sessionNotice.value = null
        val trimmedEmail = email.trim()
        if (!validateEmail(trimmedEmail)) {
            return Result.failure(Exception("El correo ingresado no tiene un formato válido."))
        }
        if (pass.isBlank()) {
            return Result.failure(Exception("Por favor ingrese su contraseña."))
        }

        val firebaseAuth = auth ?: return Result.failure(
            Exception("El inicio de sesión todavía no está disponible en esta versión.")
        )
        return try {
            logout()
            val res = firebaseAuth.signInWithEmailAndPassword(trimmedEmail, pass).await()
            val uid = res.user?.uid ?: error("No se pudo iniciar sesión.")
            Result.success(establishSession(uid))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(Exception(rejectSession(error).message))
        }
    }

    suspend fun register(
        name: String,
        email: String,
        city: String,
        role: String,
        sectorSuba: String,
        pass: String,
        confirmPass: String
    ): Result<User> {
        val trimmedName = name.trim()
        val trimmedEmail = email.trim()

        if (trimmedName.isBlank() || trimmedName.length > 120) return Result.failure(Exception("El nombre debe tener entre 1 y 120 caracteres."))
        if (!validateEmail(trimmedEmail)) return Result.failure(Exception("Correo electrónico inválido."))
        if (city.isBlank()) return Result.failure(Exception("La ciudad o municipio es requerida."))
        if (!validatePassword(pass)) return Result.failure(Exception("La contraseña debe tener al menos 8 caracteres, 1 mayúscula, 1 minúscula y 1 número."))
        if (pass != confirmPass) return Result.failure(Exception("Las contraseñas no coinciden."))

        // SEGURIDAD: Prevenir auto-asignación de ADMIN en registro
        val sanitizedRole = when (role.uppercase()) {
            UserRole.RECEPTOR.name -> UserRole.RECEPTOR.name
            UserRole.MIXTO.name -> UserRole.MIXTO.name
            else -> UserRole.GENERADOR.name
        }

        val firebaseAuth = auth ?: return Result.failure(
            Exception("El registro todavía no está disponible en esta versión.")
        )
        val db = firestore ?: return Result.failure(Exception("El registro del piloto no está disponible en esta versión."))
        if (!PilotApi.configured) return Result.failure(
            Exception("Esta versión todavía no está conectada al piloto.")
        )
        val newUid = try {
            val res = firebaseAuth.createUserWithEmailAndPassword(trimmedEmail, pass).await()
            res.user?.uid ?: error("No se creó la cuenta.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            val msg = when {
                e.message?.contains("email-already-in-use", ignoreCase = true) == true ->
                    "Este correo electrónico ya se encuentra registrado."
                e.message?.contains("weak-password", ignoreCase = true) == true ->
                    "La contraseña es demasiado débil para crear tu cuenta."
                else -> e.localizedMessage ?: (e.message ?: "Error al registrar usuario.")
            }
            return Result.failure(Exception(msg))
        }

        val newUser = User(
            uid = newUid,
            name = trimmedName,
            email = trimmedEmail,
            city = city,
            role = sanitizedRole,
            sectorSuba = sectorSuba.ifBlank { "Suba Centro" }
        )

        try {
            val data = hashMapOf(
                "uid" to newUser.uid,
                "name" to newUser.name,
                "email" to newUser.email,
                "city" to newUser.city,
                "role" to newUser.role,
                "sectorSuba" to newUser.sectorSuba,
                "privacyVersion" to com.example.kotlinapp.ui.components.PRIVACY_VERSION,
                "privacyAcceptedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
            db.collection("users").document(newUid).set(data).await()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            runCatching { firebaseAuth.currentUser?.takeIf { it.uid == newUid }?.delete()?.await() }
            firebaseAuth.signOut()
            return Result.failure(Exception("No se pudo guardar el perfil. Vuelve a intentar el registro."))
        }

        return try {
            Result.success(establishSession(newUid))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val notice = rejectSession(error)
            if (error is PilotApiException && error.code == "pilot_pending") {
                Result.failure(PilotApprovalPendingException(
                    "Tu perfil ya está registrado. Inicia sesión cuando el equipo del piloto confirme tu acceso."
                ))
            } else {
                Result.failure(Exception(
                    "Tu perfil ya está registrado. Vuelve a iniciar sesión para comprobar tu acceso. " + notice.message
                ))
            }
        }
    }

    fun loginAsGuest() {
        logout()
        _currentUser.value = User(
            uid = "guest_explore",
            name = "Invitado Circular",
            email = "invitado@woodmatch.co",
            phone = "+573001234567",
            dob = "01-01-2000",
            city = "Bogotá",
            gender = "Otro",
            role = "INVITADO",
            sectorSuba = "Suba Centro"
        )
    }

    /** Does not disclose whether a mailbox has an account. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun forgotPassword(email: String, phone: String = "", gender: String = ""): Result<String> {
        val trimmedEmail = email.trim()
        if (!validateEmail(trimmedEmail)) return Result.failure(Exception("Escribe un correo válido."))
        val firebaseAuth = auth ?: return Result.failure(Exception("La recuperación no está disponible en esta instalación."))
        val neutralMessage = "Si este correo tiene una cuenta, recibirás un enlace para restablecer tu contraseña. Revisa también Spam o Correo no deseado."
        return try {
            firebaseAuth.setLanguageCode("es")
            firebaseAuth.sendPasswordResetEmail(trimmedEmail).await()
            Result.success(neutralMessage)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: FirebaseAuthInvalidUserException) {
            Result.success(neutralMessage)
        } catch (error: Exception) {
            Result.failure(Exception(authenticationMessage(error, recovery = true)))
        }
    }

    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit> {
        if (!isAuthenticated) return Result.failure(Exception("Inicia sesión para cambiar tu contraseña."))
        if (currentPassword.isBlank()) return Result.failure(Exception("Escribe tu contraseña actual."))
        if (!validatePassword(newPassword)) return Result.failure(Exception("Usa al menos 8 caracteres, una mayúscula, una minúscula y un número."))
        if (currentPassword == newPassword) return Result.failure(Exception("Elige una contraseña diferente a la actual."))
        val firebaseUser = auth?.currentUser ?: return Result.failure(Exception("Vuelve a iniciar sesión para continuar."))
        val email = firebaseUser.email ?: return Result.failure(Exception("Esta cuenta no tiene un correo disponible para confirmar tu identidad."))
        if (firebaseUser.providerData.none { it.providerId == EmailAuthProvider.PROVIDER_ID })
            return Result.failure(Exception("Esta cuenta administra su contraseña con su proveedor de acceso."))
        return try {
            firebaseUser.reauthenticate(EmailAuthProvider.getCredential(email, currentPassword)).await()
            firebaseUser.updatePassword(newPassword).await()
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(Exception(authenticationMessage(error)))
        }
    }

    private fun authenticationMessage(error: Exception, recovery: Boolean = false): String =
        when (error) {
            is FirebaseNetworkException -> "No hay conexión con Firebase. Comprueba Internet e inténtalo de nuevo."
            is FirebaseTooManyRequestsException -> "Hay demasiados intentos. Espera unos minutos antes de volver a intentar."
            is FirebaseAuthException -> when (error.errorCode) {
                "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS" ->
                    if (recovery) "No se pudo procesar la solicitud. Inténtalo de nuevo."
                    else "No se pudo confirmar tu contraseña actual. Revísala e inténtalo de nuevo."
                "ERROR_WEAK_PASSWORD" -> "La contraseña no cumple la política de seguridad de la cuenta."
                "ERROR_REQUIRES_RECENT_LOGIN", "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN" ->
                    "Tu sesión necesita renovarse. Vuelve a iniciar sesión."
                "ERROR_USER_DISABLED" -> "Esta cuenta no está disponible. Consulta con el responsable del piloto."
                "ERROR_OPERATION_NOT_ALLOWED" -> "El servicio de contraseñas no está habilitado. Contacta al responsable del piloto."
                else -> if (recovery) "No se pudo solicitar el correo. Inténtalo más tarde."
                    else "No se pudo cambiar la contraseña. Inténtalo de nuevo."
            }
            else -> if (recovery) "No se pudo solicitar el correo. Comprueba la conexión e inténtalo de nuevo."
                else "No se pudo cambiar la contraseña. Comprueba la conexión e inténtalo de nuevo."
        }

    fun logout() {
        try {
            auth?.signOut()
        } catch (_: Exception) {}
        _currentUser.value = null
        _sessionNotice.value = null
    }

    /** Older call sites keep this signature; role and region remain the registered values. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun updateCurrentUserProfile(name: String, phone: String, sectorSuba: String, role: String): Result<User> {
        val current = _currentUser.value ?: return Result.failure(Exception("No hay una sesión activa."))
        if (!isAuthenticated) return Result.failure(Exception("Inicia sesión para editar tu perfil."))
        val trimmedName = name.trim()
        val trimmedPhone = phone.trim()
        if (trimmedName.isBlank() || trimmedName.length > 120)
            return Result.failure(Exception("El nombre debe tener entre 1 y 120 caracteres."))
        if (trimmedPhone.isNotEmpty() && !validatePhone(trimmedPhone))
            return Result.failure(Exception("El teléfono debe comenzar con +57 y tener 10 dígitos."))
        if (role != current.role)
            return Result.failure(Exception("El rol se elige al registrarte y no se cambia desde el perfil."))
        val db = firestore ?: return Result.failure(Exception("No se puede guardar el perfil en esta instalación."))
        return try {
            db.collection("users").document(current.uid).update(
                mapOf(
                    "name" to trimmedName,
                    "phone" to if (trimmedPhone.isEmpty()) com.google.firebase.firestore.FieldValue.delete() else trimmedPhone,
                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                )
            ).await()
            val updated = current.copy(name = trimmedName, phone = trimmedPhone)
            _currentUser.value = updated
            Result.success(updated)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.failure(Exception("No se pudo guardar el perfil. Comprueba tu conexión e inténtalo de nuevo."))
        }
    }

    suspend fun updateProfile(name: String, phone: String): Result<User> {
        val current = _currentUser.value ?: return Result.failure(Exception("No hay una sesión activa."))
        return updateCurrentUserProfile(name, phone, current.sectorSuba, current.role)
    }

    suspend fun deleteCurrentAccount(): Result<Unit> = runCatching {
        val user = _currentUser.value ?: error("No hay una sesión activa.")
        com.example.kotlinapp.data.network.PilotApi.call("deleteAccount")
        ReportRepository.deleteUserReports(user.uid)
        WoodWasteRepository.clearReceipts(user.uid)
        logout()
    }

    private suspend fun fetchUserProfile(uid: String): User? =
        firestore?.collection("users")?.document(uid)?.get(Source.SERVER)?.await()?.let { doc ->
                if (doc.exists()) {
                    val email = auth?.currentUser?.takeIf { it.uid == uid }?.email ?: doc.getString("email").orEmpty()
                    val fallbackName = email.substringBefore("@").replaceFirstChar { it.uppercase() }.ifBlank { "Usuario" }
                    User(
                        uid = uid,
                        name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: fallbackName,
                        email = email,
                        phone = doc.getString("phone") ?: "",
                        dob = doc.getString("dob") ?: "",
                        city = doc.getString("city") ?: "Bogotá",
                        gender = doc.getString("gender") ?: "",
                        role = doc.getString("role") ?: UserRole.GENERADOR.name,
                        sectorSuba = doc.getString("sectorSuba") ?: "Suba Centro"
                    )
                } else null
        }
}

