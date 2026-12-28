package com.example.kotlinapp

import android.os.Bundle
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.kotlinapp.data.model.*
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
    LaunchedEffect(user?.uid) { WoodWasteRepository.refreshSession() }
    val nav = rememberNavController()
    val back by nav.currentBackStackEntryAsState()
    val route = back?.destination?.route.orEmpty()
    val scope = rememberCoroutineScope()
    // Wait for session restoration/login and the normal landing route before opening the
    // notice destination. This avoids racing SplashScreen's navigation and consuming a tap
    // before authentication. A notice addressed to another account is dropped, never opened.
    LaunchedEffect(pendingNotice, user?.uid, route) {
        val notice = pendingNotice ?: return@LaunchedEffect
        val startup = setOf("", "splash", "login", "register", "onboarding", "forgot_password")
        val activeUid = user?.uid ?: return@LaunchedEffect
        if (!AuthRepository.isAuthenticated || route in startup) return@LaunchedEffect
        onNotificationsConsumed()
        if (notice.recipientId != null && notice.recipientId != activeUid) return@LaunchedEffect
        val isOpen = when {
            notice.caseId != null -> route == "support/{id}" && back?.arguments?.getString("id") == notice.caseId
            notice.requestId != null -> route == "request/{id}" && back?.arguments?.getString("id") == notice.requestId
            else -> route == "notifications"
        }
        if (!isOpen) {
            if (route != "notifications" && !nav.popBackStack("notifications", inclusive = false))
                nav.navigate("notifications") { launchSingleTop = true }
            if (notice.route != "notifications") nav.navigate(notice.route) { launchSingleTop = true }
        }
        notice.id?.let { id ->
            scope.launch {
                runCatching {
                    com.example.kotlinapp.data.network.PilotApi.call("markNotificationRead", mapOf("id" to id))
                }
            }
        }
    }
    val tabs = listOf("dashboard", "tree_map", "report_tree", "view_reports", "my_activity", "profile", "entities", "species", "guest", "guest_map")
    val items by WoodWasteRepository.items.collectAsState()
    var importJson by rememberSaveable { mutableStateOf<String?>(null) }
    fun go(target: String) {
        nav.navigate(target) { launchSingleTop = true }
    }
    fun navigateTopLevel(target: String) {
        nav.navigate(target) {
            popUpTo("dashboard") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun edit(item: WoodWasteItem) {
        go("edit/${item.id}")
    }
    fun logout() {
        onNotificationsConsumed()
        nav.navigate("login") { popUpTo(0) { inclusive = true } }
    }
    fun enterGuest() {
        AuthRepository.loginAsGuest()
        nav.navigate("guest") { popUpTo(0) { inclusive = true } }
    }
    Scaffold(
        bottomBar = {
            if (route in tabs)
                WoodMatchBottomNav(route, user?.navigationRole.orEmpty(), ::navigateTopLevel)
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "splash",
            enterTransition = { fadeIn(tween(180)) },
            exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(tween(180)) },
            popExitTransition = { fadeOut(tween(120)) },
            modifier = Modifier.padding(padding),
        ) {
            composable("splash") {
                SplashScreen(
                    onNavigateToDashboard = {
                        nav.navigate("dashboard") { popUpTo("splash") { inclusive = true } }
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
                        nav.navigate("dashboard") { popUpTo("login") { inclusive = true } }
                    },
                    onNavigateToRegister = { go("register") },
                    onNavigateToForgotPassword = { go("forgot_password") },
                )
            }
            composable("register") {
                RegisterScreen(
                    onRegisterSuccess = {
                        nav.navigate("dashboard") { popUpTo("login") { inclusive = true } }
                    },
                    onNavigateBackToLogin = { nav.popBackStack() },
                )
            }
            composable("forgot_password") {
                ForgotPasswordScreen(onNavigateBack = { nav.popBackStack() })
            }
            composable("dashboard") {
                PilotHome(
                    onMap = { navigateTopLevel("tree_map") },
                    onCreate = { go("report_tree") },
                    onSpecies = { navigateTopLevel("species") },
                    onCatalog = { navigateTopLevel("view_reports") },
                    onEntities = { navigateTopLevel("entities") },
                    onNotifications = { go("notifications") },
                    onProfile = { navigateTopLevel("profile") },
                    onEdit = ::edit,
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
            composable("tree_map") {
                CommunityScreen(mapFirst = true, onCreate = { go("report_tree") }, onEdit = ::edit,
                    onEntities = { navigateTopLevel("entities") })
            }
            composable("view_reports") {
                CommunityScreen(onCreate = { go("report_tree") }, onEdit = ::edit,
                    onEntities = { navigateTopLevel("entities") })
            }
            composable("entities") {
                EntityDirectoryScreen(onBack = { nav.popBackStack() })
            }
            composable("report_tree") {
                PublicationWizard(
                    onDone = {
                        nav.navigate("my_activity") {
                            popUpTo("report_tree") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onBack = { nav.popBackStack() },
                )
            }
            composable(
                "edit/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val item = items.find { it.id == entry.arguments?.getString("id") }
                if (item != null && item.authorId == user?.uid)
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
                if (report != null)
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
                MyActivityScreen(
                    onExplore = { go("view_reports") },
                    onEdit = ::edit,
                    onImport = {
                        importJson = LegacyReports.encode(it)
                        go("import/${it.id}")
                    },
                )
            }
            composable(
                "request/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = noticeId(entry.arguments?.getString("id"))
                if (AuthRepository.isAuthenticated && id != null) MyActivityScreen(
                    onExplore = { go("view_reports") },
                    onEdit = ::edit,
                    focusedRequestId = id,
                    onBack = { nav.popBackStack() },
                    onList = {
                        nav.navigate("my_activity") {
                            popUpTo("request/{id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                ) else AccessMessage("Inicia sesión para ver esta solicitud.") { nav.popBackStack() }
            }
            composable("profile") {
                PilotProfile(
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
                PilotProfile(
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
                EditProfileScreen(onBack = { nav.popBackStack() })
            }
            composable("change_password") {
                ChangePasswordScreen(
                    onNavigateBack = { nav.popBackStack() },
                    onRecoverPassword = { go("forgot_password") },
                )
            }
            composable("notifications") {
                if (AuthRepository.isAuthenticated) NotificationsScreen(
                    onBack = { nav.popBackStack() },
                    onOpen = { requestId, caseId ->
                        val target = NoticeTarget(requestId = noticeId(requestId), caseId = noticeId(caseId))
                        if (target.route == "notifications") go("dashboard") else go(target.route)
                    },
                ) else AccessMessage("Inicia sesión para consultar tus avisos.") { nav.popBackStack() }
            }
            composable("support") { SupportScreen(onBack = { nav.popBackStack() }) }
            composable(
                "support/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = noticeId(entry.arguments?.getString("id"))
                if (AuthRepository.isAuthenticated && id != null) SupportScreen(
                    onBack = { nav.popBackStack() },
                    focusedCaseId = id,
                    onList = {
                        nav.navigate("support") {
                            popUpTo("support/{id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                ) else AccessMessage("Inicia sesión para ver este caso.") { nav.popBackStack() }
            }
            composable("species") {
                SpeciesScreen(onNavigateBack = { nav.popBackStack() })
            }
        }
    }
}

