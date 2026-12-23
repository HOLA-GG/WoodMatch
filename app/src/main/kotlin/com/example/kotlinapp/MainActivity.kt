package com.example.kotlinapp

import android.os.Bundle
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.kotlinapp.data.model.*
import com.example.kotlinapp.data.network.PilotApi
import com.example.kotlinapp.data.repository.*
import com.example.kotlinapp.ui.components.WoodMatchBottomNav
import com.example.kotlinapp.ui.pilot.*
import com.example.kotlinapp.ui.screens.*
import com.example.kotlinapp.ui.theme.WoodMatchTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private var pendingNotice by mutableStateOf<NoticeTarget?>(null)

    private fun receiveNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(OPEN_NOTIFICATIONS, false) == true) {
            pendingNotice = NoticeTarget(
                requestId = noticeId(intent.getStringExtra(NOTICE_REQUEST)),
                caseId = noticeId(intent.getStringExtra(NOTICE_CASE)),
                recipientId = noticeId(intent.getStringExtra(NOTICE_RECIPIENT)),
                id = noticeId(intent.getStringExtra(NOTICE_ID)),
            )
            intent.removeExtra(OPEN_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveNotificationIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingNotice?.let { notice ->
            outState.putBoolean(OPEN_NOTIFICATIONS, true)
            outState.putString(NOTICE_REQUEST, notice.requestId)
            outState.putString(NOTICE_CASE, notice.caseId)
            outState.putString(NOTICE_RECIPIENT, notice.recipientId)
            outState.putString(NOTICE_ID, notice.id)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean(OPEN_NOTIFICATIONS) == true) {
            pendingNotice = NoticeTarget(
                requestId = noticeId(savedInstanceState.getString(NOTICE_REQUEST)),
                caseId = noticeId(savedInstanceState.getString(NOTICE_CASE)),
                recipientId = noticeId(savedInstanceState.getString(NOTICE_RECIPIENT)),
                id = noticeId(savedInstanceState.getString(NOTICE_ID)),
            )
        }
        receiveNotificationIntent(intent)
        ReportRepository.init(applicationContext)
        WoodWasteRepository.init(applicationContext)
        if (FirebaseApp.getApps(this).isNotEmpty()) {
            // Diagnostics are off until the user opts in. Pilot sideloads do not depend on Play
            // Integrity.
            com.example.kotlinapp.data.network.PilotTelemetry.enabled =
                PilotPreferences.store(this).getBoolean("diagnostics", false)
            FirebaseCrashlytics.getInstance()
                .setCrashlyticsCollectionEnabled(
                    com.example.kotlinapp.data.network.PilotTelemetry.enabled
                )
        }
        setContent {
            val prefs = remember { PilotPreferences.store(this) }
            var mode by remember { mutableStateOf(prefs.getString("season", "AUTO")!!) }
            var appearance by remember { mutableStateOf(prefs.getString("appearance", "SYSTEM")!!) }
            var season by remember { mutableStateOf(PilotPreferences.resolvedSeason(mode)) }
            var textScale by remember { mutableFloatStateOf(PilotPreferences.normalizedTextScale(prefs.getFloat("text_scale", 1f))) }
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(lifecycle, mode) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME)
                        season = PilotPreferences.resolvedSeason(mode)
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            WoodMatchTheme(season = season, appearance = appearance, textScale = textScale) {
                WoodMatchApp(
                    seasonMode = mode,
                    appearance = appearance,
                    textScale = textScale,
                    pendingNotice = pendingNotice,
                    onNotificationsConsumed = { pendingNotice = null },
                    onSeason = {
                        mode = it
                        season = PilotPreferences.resolvedSeason(it)
                        prefs.edit().putString("season", it).apply()
                    },
                    onAppearance = {
                        appearance = it
                        prefs.edit().putString("appearance", it).apply()
                    },
                    onTextScale = {
                        textScale = PilotPreferences.normalizedTextScale(it)
                        prefs.edit().putFloat("text_scale", textScale).apply()
                    },
                )
            }
        }
    }
}

@Composable
private fun WoodMatchApp(
    seasonMode: String,
    appearance: String,
    onSeason: (String) -> Unit,
    onAppearance: (String) -> Unit,
    textScale: Float = 1f,
    onTextScale: (Float) -> Unit = {},
    pendingNotice: NoticeTarget? = null,
    onNotificationsConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val user by AuthRepository.currentUser.collectAsState()
    val authenticated = AuthRepository.isAuthenticated
    LaunchedEffect(user?.uid) { WoodWasteRepository.refreshSession() }
    val nav = rememberNavController()
    val back by nav.currentBackStackEntryAsState()
    val route = back?.destination?.route.orEmpty()
    val tabs = setOf("explore", "my_activity", "profile")
    val guestTabs = setOf("guest", "guest_map")
    val publicRoutes = guestTabs + setOf("", "splash", "login", "register", "onboarding", "forgot_password")
    val items by WoodWasteRepository.items.collectAsState()
    var importJson by rememberSaveable { mutableStateOf<String?>(null) }
    var sessionRouteReady by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun go(target: String) {
        nav.navigate(target) { launchSingleTop = true }
    }
    fun navigateTopLevel(target: String) {
        if (target == "login") {
            go(target)
            return
        }
        nav.navigate(target) {
            popUpTo(if (authenticated) "explore" else "guest") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun resetNavigation(target: String) {
        (tabs + guestTabs).forEach { nav.clearBackStack(it) }
        importJson = null
        nav.navigate(target) { popUpTo(nav.graph.id) { inclusive = true } }
    }
    fun edit(item: WoodWasteItem) {
        go("edit/${item.id}")
    }
    fun logout() {
        onNotificationsConsumed()
        resetNavigation("login")
    }
    fun enterGuest() {
        AuthRepository.loginAsGuest()
        resetNavigation("guest")
    }
    fun openExploreMap() {
        if (runCatching { nav.getBackStackEntry("explore") }.isFailure) resetNavigation("explore")
        nav.getBackStackEntry("explore").savedStateHandle["openMap"] = true
        if (nav.currentDestination?.route != "explore") nav.popBackStack("explore", inclusive = false)
    }

    // The navigation back stack can outlive the in-memory session after process recreation.
    LaunchedEffect(route) {
        if (sessionRouteReady || route.isBlank()) return@LaunchedEffect
        if (route in guestTabs && user == null) AuthRepository.loginAsGuest()
        else if (route !in publicRoutes && user == null) AuthRepository.restoreSession()
        sessionRouteReady = true
    }
    LaunchedEffect(sessionRouteReady, authenticated, route) {
        if (sessionRouteReady && !authenticated && route !in publicRoutes) resetNavigation("login")
    }
    LaunchedEffect(pendingNotice, authenticated, route) {
        val notice = pendingNotice ?: return@LaunchedEffect
        val activeUid = user?.uid ?: return@LaunchedEffect
        if (!authenticated || route in publicRoutes) return@LaunchedEffect
        onNotificationsConsumed()
        if (notice.recipientId != null && notice.recipientId != activeUid) return@LaunchedEffect
        val isOpen = when {
            notice.caseId != null -> route == "support/{id}" && back?.arguments?.getString("id") == notice.caseId
            notice.requestId != null -> route == "request/{id}" && back?.arguments?.getString("id") == notice.requestId
            else -> route == "notifications"
        }
        if (!isOpen) {
            if (route != "notifications" && !nav.popBackStack("notifications", inclusive = false)) go("notifications")
            if (notice.route != "notifications") go(notice.route)
        }
        notice.id?.let { id ->
            scope.launch { runCatching { PilotApi.call("markNotificationRead", mapOf("id" to id)) } }
        }
    }
    Scaffold(
        bottomBar = {
            if (authenticated && route in tabs) WoodMatchBottomNav(route, onNavigate = ::navigateTopLevel)
            if (!authenticated && route in guestTabs) WoodMatchBottomNav(route, guest = true, onNavigate = ::navigateTopLevel)
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
        NavHost(
            navController = nav,
            startDestination = "splash",
            enterTransition = { fadeIn(tween(180)) },
            exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(tween(180)) },
            popExitTransition = { fadeOut(tween(120)) },
            modifier = Modifier.fillMaxSize(),
        ) {
            composable("splash") {
                SplashScreen(
                    onNavigateToDashboard = {
                        resetNavigation(if (AuthRepository.isAuthenticated) "explore" else "login")
                    },
                    onNavigateToLogin = {
                        nav.navigate("login") { popUpTo("splash") { inclusive = true } }
                    },
                    onNavigateToOnboarding = {
                        nav.navigate("onboarding") { popUpTo("splash") { inclusive = true } }
                    },
                )
            }
            composable("onboarding") {
                OnboardingScreen(
                    onFinish = {
                        PilotPreferences.completeOnboarding(context)
                        nav.navigate("login") { popUpTo("onboarding") { inclusive = true } }
                    },
                    onLogin = {
                        PilotPreferences.completeOnboarding(context)
                        nav.navigate("login") { popUpTo("onboarding") { inclusive = true } }
                    },
                    onExplore = {
                        PilotPreferences.completeOnboarding(context)
                        enterGuest()
                    },
                )
            }
            composable("login") {
                LoginScreen(
                    onLoginSuccess = {
                        val signedIn = AuthRepository.isAuthenticated
                        resetNavigation(if (signedIn) "explore" else "guest")
                    },
                    onNavigateToRegister = { go("register") },
                    onNavigateToForgotPassword = { go("forgot_password") },
                )
            }
            composable("register") {
                RegisterScreen(
                    onRegisterSuccess = {
                        resetNavigation(if (AuthRepository.isAuthenticated) "explore" else "login")
                    },
                    onNavigateBackToLogin = { nav.popBackStack() },
                )
            }
            composable("forgot_password") {
                ForgotPasswordScreen(onNavigateBack = { nav.popBackStack() })
            }
            composable("dashboard") {
                if (authenticated) PilotHome(
                    onMap = ::openExploreMap,
                    onCreate = { go("report_tree") },
                    onSpecies = { go("species") },
                    onCatalog = { nav.popBackStack("explore", inclusive = false) },
                    onEntities = { go("entities") },
                )
            }
            composable("guest") {
                GuestExploreScreen(
                    onRegister = { go("register") },
                    onLogin = { go("login") },
                    onMap = { navigateTopLevel("guest_map") },
                )
            }
            composable("guest_map") {
                GuestMapScreen(onRegister = { go("register") })
            }
            composable("explore") { entry ->
                if (authenticated) {
                    val openMap by entry.savedStateHandle.getStateFlow("openMap", false).collectAsState()
                    Column(Modifier.fillMaxSize()) {
                        ExploreActions(
                            role = user?.typedRole,
                            onCreate = { go("report_tree") },
                            onOverview = { go("dashboard") },
                            onSpecies = { go("species") },
                            onEntities = { go("entities") },
                        )
                        CommunityScreen(
                            onCreate = { go("report_tree") },
                            onEdit = ::edit,
                            onEntities = { go("entities") },
                            openMap = openMap,
                            onMapOpened = { entry.savedStateHandle["openMap"] = false },
                        )
                    }
                }
            }
            composable("entities") {
                EntityDirectoryScreen(onBack = { nav.popBackStack() })
            }
            composable("report_tree") {
                if (authenticated && user?.typedRole in communityRoles) PublicationWizard(
                    onDone = {
                        nav.popBackStack("report_tree", inclusive = true)
                        navigateTopLevel("my_activity")
                    },
                    onBack = { nav.popBackStack() },
                ) else AccessMessage("Tu cuenta no puede crear publicaciones.") { nav.popBackStack() }
            }
            composable(
                "edit/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val item = items.find { it.id == entry.arguments?.getString("id") }
                if (authenticated && item != null && item.authorId == user?.uid)
                    PublicationWizard(
                        existing = item,
                        onDone = { nav.popBackStack() },
                        onBack = { nav.popBackStack() },
                    )
                else
                    AccessMessage("La publicación no está disponible para editar.") {
                        nav.popBackStack()
                    }
            }
            composable(
                "import/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val report =
                    importJson
                        ?.let { LegacyReports.decode(it) }
                        ?.takeIf { it.id == entry.arguments?.getString("id") }
                if (authenticated && report != null)
                    PublicationWizard(
                        imported = report,
                        onDone = { nav.popBackStack() },
                        onBack = { nav.popBackStack() },
                    )
                else
                    AccessMessage("Vuelve a seleccionar el reporte que quieres importar.") {
                        nav.popBackStack()
                    }
            }
            composable("my_activity") {
                if (authenticated) MyActivityScreen(
                    onExplore = { navigateTopLevel("explore") },
                    onEdit = ::edit,
                    onImport = {
                        importJson = LegacyReports.encode(it)
                        go("import/${it.id}")
                    },
                )
            }
            composable("request/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = noticeId(entry.arguments?.getString("id"))
                if (authenticated && id != null) MyActivityScreen(
                    onExplore = { navigateTopLevel("explore") },
                    focusedRequestId = id,
                    onBack = { nav.popBackStack() },
                    onList = {
                        nav.navigate("my_activity") {
                            popUpTo("request/{id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable("profile") {
                if (authenticated) PilotProfile(
                    seasonMode = seasonMode,
                    appearance = appearance,
                    textScale = textScale,
                    onSeason = onSeason,
                    onAppearance = onAppearance,
                    onTextScale = onTextScale,
                    onEditProfile = { go("edit_profile") },
                    onChangePassword = { go("change_password") },
                    onSupport = { go("support") },
                    onNotifications = { go("notifications") },
                    onLogout = ::logout,
                )
            }
            composable("settings") {
                if (authenticated) PilotProfile(
                    seasonMode = seasonMode,
                    appearance = appearance,
                    textScale = textScale,
                    onSeason = onSeason,
                    onAppearance = onAppearance,
                    onTextScale = onTextScale,
                    onEditProfile = { go("edit_profile") },
                    onChangePassword = { go("change_password") },
                    onSupport = { go("support") },
                    onNotifications = { go("notifications") },
                    onLogout = ::logout,
                )
            }
            composable("edit_profile") {
                if (authenticated) EditProfileScreen(onBack = { nav.popBackStack() })
            }
            composable("change_password") {
                if (authenticated) ChangePasswordScreen(
                    onNavigateBack = { nav.popBackStack() },
                    onRecoverPassword = { go("forgot_password") },
                )
            }
            composable("notifications") {
                if (authenticated) NotificationsScreen(
                    onBack = { nav.popBackStack() },
                    onOpen = { requestId, caseId ->
                        val target = NoticeTarget(requestId = noticeId(requestId), caseId = noticeId(caseId))
                        if (target.route == "notifications") navigateTopLevel("explore") else go(target.route)
                    },
                ) else AccessMessage("Inicia sesión para consultar tus avisos.") { nav.popBackStack() }
            }
            composable("support") { if (authenticated) SupportScreen(onBack = { nav.popBackStack() }) }
            composable("support/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                val id = noticeId(entry.arguments?.getString("id"))
                if (authenticated && id != null) SupportScreen(
                    onBack = { nav.popBackStack() },
                    focusedCaseId = id,
                    onList = {
                        nav.navigate("support") {
                            popUpTo("support/{id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable("species") {
                SpeciesScreen(onNavigateBack = { nav.popBackStack() })
            }
        }
        if (!sessionRouteReady && route !in publicRoutes) {
            Surface(Modifier.fillMaxSize()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text("Verificando tu sesión…")
                }
            }
        }
        }
    }
}

private val communityRoles = setOf(UserRole.GENERADOR, UserRole.RECEPTOR, UserRole.MIXTO)

@Composable
private fun ExploreActions(
    role: UserRole?,
    onCreate: () -> Unit,
    onOverview: () -> Unit,
    onSpecies: () -> Unit,
    onEntities: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (role in communityRoles) FilledTonalButton(onClick = onCreate) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(if (role == UserRole.RECEPTOR) "Compartir hallazgo" else "Publicar")
        } else Spacer(Modifier.width(1.dp))
        Box {
            IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, "Recursos del piloto") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("Resumen del piloto") }, onClick = { expanded = false; onOverview() })
                DropdownMenuItem(text = { Text("Álbum botánico") }, onClick = { expanded = false; onSpecies() })
                DropdownMenuItem(text = { Text("Entidades de Suba") }, onClick = { expanded = false; onEntities() })
            }
        }
    }
}

