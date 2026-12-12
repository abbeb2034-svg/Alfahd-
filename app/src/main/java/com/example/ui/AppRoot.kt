package com.example.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.auth.authStateFlow
import com.example.auth.signOutGoogleAccount
import com.example.data.local.UserRole
import com.example.data.remote.FirestoreCloudRepository
import com.example.data.sync.SyncWorker
import com.example.ui.components.FahdTopBar
import com.example.ui.navigation.*
import com.example.ui.screens.*
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.flowOf

private fun hasValidatedInternet(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
private fun RequiredInternetScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.WifiOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(52.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "الاتصال بالإنترنت مطلوب",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "تطبيق سجل الفهد يعمل عبر الإنترنت فقط. اتصل بالإنترنت للمتابعة؛ لن تُنفذ أي عملية دون اتصال بالخادم.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RequiredCloudServiceScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(52.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(text = "تعذر تهيئة الاتصال بالخادم", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "لا يمكن تشغيل سجل الفهد في الوضع المحلي. يلزم الاتصال بخدمات التطبيق السحابية.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class TopLevelNavTab(
    val label: String,
    val icon: ImageVector,
    val route: Any,
    val testTag: String
)

@Composable
fun AppRoot() {
    // A cloud-authenticated session is mandatory; local-only mode is intentionally disabled.
    val context = LocalContext.current
    val connectivityManager = remember(context) {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    var hasInternet by remember(context) { mutableStateOf(hasValidatedInternet(context)) }
    DisposableEffect(connectivityManager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                hasInternet = hasValidatedInternet(context)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }

            override fun onLost(network: Network) {
                hasInternet = hasValidatedInternet(context)
            }
        }
        connectivityManager.registerDefaultNetworkCallback(callback)
        hasInternet = hasValidatedInternet(context)
        onDispose {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }
    if (!hasInternet) {
        RequiredInternetScreen()
        return
    }

    val auth = remember(context) {
        FirebaseApp.getApps(context).firstOrNull()?.let { app ->
            FirebaseAuth.getInstance(app)
        }
    }
    if (auth == null) {
        RequiredCloudServiceScreen()
        return
    }
    val authState = remember(auth) { auth.authStateFlow() }
    val currentGoogleUser by authState.collectAsStateWithLifecycle(
        initialValue = auth?.currentUser
    )

    val gUser = currentGoogleUser
    LaunchedEffect(gUser?.uid) {
        if (gUser != null) {
            // Re-enqueue a cloud round-trip whenever an authenticated session is restored.
            SyncWorker.scheduleImmediateOnConnect(context)
            SyncWorker.schedulePeriodic(context)
        }
    }
    // Employee accounts authenticate against the online callable backend; no local login fallback.
    val mainViewModel: MainViewModel = viewModel(key = "local_device")
    if (gUser == null) {
        AuthenticatedAppContent(
            viewModel = mainViewModel,
            cloudSyncViewModel = null,
            googleEmail = null,
            googleDisplayName = null,
            isGoogleEmailVerified = false
        )
        return
    }

    // Firebase is required for every authenticated session.
    val firebaseAuth = auth
    val uid = gUser.uid
    val googleEmail = gUser.email
    key(uid) {
        val cloudSyncViewModel: CloudSyncViewModel = viewModel(
            key = uid,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) {
                        "APPLICATION_KEY missing from CreationExtras"
                    }
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val firestore = FirebaseFirestore.getInstance(databaseId)
                    CloudSyncViewModel(
                        cloudRepo = FirestoreCloudRepository(firestore, firebaseAuth),
                        currentUserId = uid,
                        localDb = mainViewModel.localDb,
                        deviceId = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID)
                            ?: "android-device"
                    )
                }
            }
        )
        AuthenticatedAppContent(
            viewModel = mainViewModel,
            cloudSyncViewModel = cloudSyncViewModel,
            googleEmail = googleEmail,
            googleDisplayName = gUser.displayName,
            isGoogleEmailVerified = gUser.isEmailVerified
        )
    }
}

@Composable
private fun AuthenticatedAppContent(
    viewModel: MainViewModel,
    cloudSyncViewModel: CloudSyncViewModel?,
    googleEmail: String?,
    googleDisplayName: String?,
    isGoogleEmailVerified: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val permissions by viewModel.currentPermissions.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val loginError by viewModel.loginError.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val isVerifiedBootstrapAdmin = isGoogleEmailVerified &&
        !googleEmail.isNullOrBlank() &&
        googleEmail.equals(FirestoreCloudRepository.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)
    var hasTriedAutoAdminLogin by remember(googleEmail) { mutableStateOf(false) }

    LaunchedEffect(isVerifiedBootstrapAdmin, currentUser) {
        if (isVerifiedBootstrapAdmin && currentUser == null && !hasTriedAutoAdminLogin) {
            hasTriedAutoAdminLogin = true
            viewModel.loginAsVerifiedCloudAdmin(googleEmail ?: "", googleDisplayName ?: "")
        }
    }

    val user = currentUser
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    LaunchedEffect(user?.id, cloudSyncViewModel, metrics.pendingSyncCount) {
        if (user != null && cloudSyncViewModel != null) {
            // Run a cloud round-trip at login and whenever a local write enters the pending queue.
            // A mutex in CloudSyncViewModel prevents overlapping passes.
            cloudSyncViewModel.syncNow(viewModel.localDb) { message ->
                viewModel.showMessage(message)
            }
        }
    }
    if (user == null) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { _ ->
            LoginScreen(
                isBusy = isBusy,
                errorMessage = loginError,
                verifiedCloudAdminEmail = if (isVerifiedBootstrapAdmin) googleEmail else null,
                onQuickCloudAdminLogin = if (isVerifiedBootstrapAdmin) {
                    { viewModel.loginAsVerifiedCloudAdmin(googleEmail ?: "", googleDisplayName ?: "") }
                } else null,
                onLogin = { u, p -> viewModel.login(u, p) },
                onClearError = { viewModel.clearLoginError() }
            )
        }
        return
    }

    val performCloudSync = {
        val cloudSync = cloudSyncViewModel
        if (cloudSync == null) {
            viewModel.showMessage("تعذر الاتصال بالخادم؛ يرجى إعادة تسجيل الدخول عبر الإنترنت")
        } else {
            cloudSync.syncNow(viewModel.localDb) { msg -> viewModel.showMessage(msg) }
        }
    }

    val performGoogleSignOut = {
        viewModel.logout()
        if (cloudSyncViewModel != null) signOutGoogleAccount(credentialManager, scope)
    }

    val isAdmin = UserRole.fromDb(user.role) == UserRole.ADMIN
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    var menuExpanded by remember { mutableStateOf(false) }

    val topTabs = remember {
        listOf(
            TopLevelNavTab("الرئيسية", Icons.Filled.Home, HomeRoute, "nav_home"),
            TopLevelNavTab("المواطنون", Icons.Filled.People, CitizensRoute, "nav_citizens"),
            TopLevelNavTab("المساعدات", Icons.Filled.VolunteerActivism, AidProgramsRoute, "nav_aid"),
            TopLevelNavTab("التقارير", Icons.Filled.Assessment, ReportsRoute, "nav_reports")
        )
    }

    val currentTitle = when {
        currentDest?.hasRoute<HomeRoute>() == true -> "سجل الفهد"
        currentDest?.hasRoute<CitizensRoute>() == true -> "إدارة المواطنين"
        currentDest?.hasRoute<CitizensImportRoute>() == true -> "استيراد المواطنين من إكسل"
        currentDest?.hasRoute<MissingCitizensRoute>() == true -> "نواقص المواطنين"
        currentDest?.hasRoute<NewCardsRoute>() == true -> "إصدار بطاقات جديدة"
        currentDest?.hasRoute<NewFormsRoute>() == true -> "إصدار استمارات جديدة"
        currentDest?.hasRoute<CitizenFormRoute>() == true -> "نموذج بيانات المواطن"
        currentDest?.hasRoute<CitizenDetailRoute>() == true -> "ملف المواطن"
        currentDest?.hasRoute<NeighborhoodsRoute>() == true -> "الحارات والمربعات السكنية"
        currentDest?.hasRoute<AddNeighborhoodRoute>() == true -> "إضافة حارة جديدة"
        currentDest?.hasRoute<AddSquareRoute>() == true -> "إضافة مربع جديد"
        currentDest?.hasRoute<AqilsRoute>() == true -> "إدارة عقال الحارات"
        currentDest?.hasRoute<RepresentativesRoute>() == true -> "إدارة مندوبي المربعات"
        currentDest?.hasRoute<UsersRoute>() == true -> "المستخدمون والصلاحيات"
        currentDest?.hasRoute<ChatRoute>() == true -> "المحادثات"
        currentDest?.hasRoute<AidProgramsRoute>() == true -> "المساعدات والإعانات"
        currentDest?.hasRoute<AidDetailRoute>() == true -> "المستفيدون والتوزيع"
        currentDest?.hasRoute<IdCardRoute>() == true -> "البطاقة التعريفية"
        currentDest?.hasRoute<CardLookupRoute>() == true -> "قراءة رمز البطاقة"
        currentDest?.hasRoute<CitizenFormExportRoute>() == true -> "استمارة المواطن الرسمية"
        currentDest?.hasRoute<ReportsRoute>() == true -> "الكشوفات والتقارير"
        currentDest?.hasRoute<SearchFilterRoute>() == true -> "البحث والتصفية"
        currentDest?.hasRoute<BackupRestoreRoute>() == true -> "النسخ الاحتياطي والاستعادة"
        currentDest?.hasRoute<SettingsRoute>() == true -> "الهوية البصرية والإعدادات"
        currentDest?.hasRoute<AuditLogsRoute>() == true -> "سجل العمليات"
        else -> "سجل الفهد"
    }

    val isTopLevel = currentDest?.hasRoute<HomeRoute>() == true ||
        currentDest?.hasRoute<CitizensRoute>() == true ||
        currentDest?.hasRoute<AidProgramsRoute>() == true ||
        currentDest?.hasRoute<ReportsRoute>() == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            topBar = {
                FahdTopBar(
                    title = currentTitle,
                    subtitle = "${user.fullName} (${UserRole.fromDb(user.role).arabicLabel})",
                    canNavigateBack = !isTopLevel,
                    onBack = { navController.popBackStack() },
                    pendingSyncCount = metrics.pendingSyncCount,
                    onSyncClick = performCloudSync,
                    actions = {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    menuExpanded = false
                                    navController.navigate(HomeRoute) {
                                        popUpTo(HomeRoute) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                },
                                modifier = Modifier.testTag("global_home_button")
                            ) {
                                Icon(Icons.Filled.Home, contentDescription = "العودة إلى الرئيسية")
                            }
                            Box {
                            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("main_sections_menu")) {
                                Icon(Icons.Filled.Menu, contentDescription = "القائمة الرئيسية")
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                fun go(route: Any) {
                                    menuExpanded = false
                                    navController.navigate(route) { launchSingleTop = true }
                                }
                                DropdownMenuItem(text = { Text("المواطنون", color = MaterialTheme.colorScheme.primary) }, onClick = {}, enabled = false)
                                DropdownMenuItem(text = { Text("قائمة المواطنين") }, onClick = { go(CitizensRoute) })
                                DropdownMenuItem(text = { Text("إضافة مواطن") }, onClick = { go(CitizenFormRoute(null)) })
                                DropdownMenuItem(text = { Text("نواقص المواطنين") }, onClick = { go(MissingCitizensRoute) })
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text("الحارات") }, onClick = {}, enabled = false)
                                DropdownMenuItem(text = { Text("إدارة الحارات والمربعات") }, onClick = { go(NeighborhoodsRoute) })
                                DropdownMenuItem(text = { Text("إضافة حارة جديدة") }, onClick = { go(AddNeighborhoodRoute) })
                                DropdownMenuItem(text = { Text("إضافة مربع جديد") }, onClick = { go(AddSquareRoute) })
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text("الملفات") }, onClick = {}, enabled = false)
                                DropdownMenuItem(text = { Text("التقارير") }, onClick = { go(ReportsRoute) })
                                DropdownMenuItem(text = { Text("إصدار بطاقات جديدة") }, onClick = { go(NewCardsRoute) })
                                DropdownMenuItem(text = { Text("إصدار استمارات جديدة") }, onClick = { go(NewFormsRoute) })
                                HorizontalDivider()
                                DropdownMenuItem(text = { Text("لوحة التحكم") }, onClick = {}, enabled = false)
                                DropdownMenuItem(text = { Text("الهوية البصرية") }, onClick = { go(SettingsRoute) })
                                DropdownMenuItem(text = { Text("المستخدمون") }, onClick = { go(UsersRoute) })
                                DropdownMenuItem(text = { Text("المحادثات الخاصة والمجموعات") }, onClick = { go(ChatRoute) })
                            }
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail && isTopLevel) {
                    NavigationBar {
                        topTabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(HomeRoute) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        topTabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(HomeRoute) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute
                    ) {
                        composable<HomeRoute> {
                            val settings by viewModel.settings.collectAsStateWithLifecycle()
                            HomeScreen(
                                user = user,
                                permissions = permissions,
                                settings = settings,
                                metrics = metrics,
                                googleEmail = googleEmail,
                                onNavigateCitizens = { navController.navigate(CitizensRoute) },
                                onAddCitizen = { navController.navigate(CitizenFormRoute(null)) },
                                onImportExcel = { navController.navigate(CitizensImportRoute) },
                                onNavigateSearch = { navController.navigate(SearchFilterRoute) },
                                onNavigateNeighborhoods = { navController.navigate(NeighborhoodsRoute) },
                                onNavigateAqils = { navController.navigate(AqilsRoute) },
                                onNavigateReps = { navController.navigate(RepresentativesRoute) },
                                onNavigateUsers = { navController.navigate(UsersRoute) },
                                onNavigateAid = { navController.navigate(AidProgramsRoute) },
                                onNavigateReports = { navController.navigate(ReportsRoute) },
                                onNavigateBackup = { navController.navigate(BackupRestoreRoute) },
                                onNavigateSettings = { navController.navigate(SettingsRoute) },
                                onNavigateAuditLogs = { navController.navigate(AuditLogsRoute) },
                                onSyncNow = performCloudSync,
                                onLogout = { viewModel.logout() },
                                onGoogleSignOut = performGoogleSignOut
                            )
                        }
                        composable<CitizensRoute> {
                            CitizensListScreen(
                                viewModel = viewModel,
                                canAdd = isAdmin || permissions.canAddCitizen,
                                onAddCitizen = { navController.navigate(CitizenFormRoute(null)) },
                                onImportExcel = { navController.navigate(CitizensImportRoute) },
                                onScanCard = { navController.navigate(CardLookupRoute) },
                                onSelectCitizen = { id -> navController.navigate(CitizenDetailRoute(id)) }
                            )
                        }
                        composable<MissingCitizensRoute> {
                            MissingCitizensScreen(viewModel = viewModel, onSelectCitizen = { id ->
                                navController.navigate(CitizenFormRoute(id))
                            })
                        }
                        composable<NewCardsRoute> {
                            CitizenDocumentPickerScreen(
                                viewModel = viewModel,
                                title = "إصدار بطاقات جديدة",
                                documentLabel = "البطاقة التعريفية",
                                onSelectCitizen = { id -> navController.navigate(IdCardRoute(id)) }
                            )
                        }
                        composable<NewFormsRoute> {
                            CitizenDocumentPickerScreen(
                                viewModel = viewModel,
                                title = "إصدار استمارات جديدة",
                                documentLabel = "الاستمارة الرسمية",
                                onSelectCitizen = { id -> navController.navigate(CitizenFormExportRoute(id)) }
                            )
                        }
                        composable<CitizensImportRoute> {
                            CitizensImportScreen(
                                viewModel = viewModel,
                                onTriggerCloudSync = performCloudSync,
                                onDoneNavigateCitizens = {
                                    navController.navigate(CitizensRoute) {
                                        popUpTo(HomeRoute) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable<CitizenFormRoute> { entry ->
                            val args = entry.toRoute<CitizenFormRoute>()
                            CitizenFormScreen(
                                existingPersonId = args.personId,
                                viewModel = viewModel,
                                onSaved = { savedId ->
                                    navController.navigate(CitizenDetailRoute(savedId)) {
                                        popUpTo(CitizensRoute) { inclusive = false }
                                    }
                                }
                            )
                        }
                        composable<CitizenDetailRoute> { entry ->
                            val args = entry.toRoute<CitizenDetailRoute>()
                            CitizenDetailScreen(
                                personId = args.personId,
                                viewModel = viewModel,
                                isAdmin = isAdmin,
                                canEdit = isAdmin || permissions.canEditCitizen,
                                canDelete = isAdmin || permissions.canDeleteCitizen,
                                onEdit = { id -> navController.navigate(CitizenFormRoute(id)) },
                                onOpenIdCard = { id -> navController.navigate(IdCardRoute(id)) },
                                onOpenOfficialForm = { id -> navController.navigate(CitizenFormExportRoute(id)) },
                                onDeleted = { navController.popBackStack() }
                            )
                        }
                        composable<NeighborhoodsRoute> {
                            NeighborhoodsScreen(
                                viewModel = viewModel,
                                canManage = isAdmin || permissions.canManageAreas
                            )
                        }
                        composable<AddNeighborhoodRoute> {
                            NeighborhoodsScreen(viewModel = viewModel, canManage = isAdmin || permissions.canManageAreas, initialAction = "neighborhood")
                        }
                        composable<AddSquareRoute> {
                            NeighborhoodsScreen(viewModel = viewModel, canManage = isAdmin || permissions.canManageAreas, initialAction = "square")
                        }
                        composable<AqilsRoute> {
                            AqilsScreen(viewModel = viewModel)
                        }
                        composable<RepresentativesRoute> {
                            RepresentativesScreen(viewModel = viewModel)
                        }
                        composable<ChatRoute> {
                            ChatScreen(viewModel = viewModel, firestore = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id)))
                        }
                        composable<UsersRoute> {
                            UsersScreen(
                                viewModel = viewModel,
                                onProfileSaved = { savedProfile ->
                                    if (savedProfile.syncStatus == "Synced") {
                                        viewModel.showMessage("تم إنشاء حساب المستخدم وتفعيله على الخادم")
                                    }
                                }
                            )
                        }
                        composable<AidProgramsRoute> {
                            AidProgramsScreen(
                                viewModel = viewModel,
                                canManageAid = isAdmin || permissions.canManageAid,
                                onOpenProgram = { progId -> navController.navigate(AidDetailRoute(progId)) },
                                onCloudSync = performCloudSync
                            )
                        }
                        composable<AidDetailRoute> { entry ->
                            val args = entry.toRoute<AidDetailRoute>()
                            AidDetailScreen(
                                programId = args.programId,
                                viewModel = viewModel,
                                canManageAid = isAdmin || permissions.canManageAid,
                                onOpenDelivery = { progId -> navController.navigate(AidDeliveryRoute(progId)) },
                                onCloudSync = performCloudSync
                            )
                        }
                        composable<AidDeliveryRoute> { entry ->
                            val args = entry.toRoute<AidDeliveryRoute>()
                            AidDeliveryScreen(programId = args.programId, viewModel = viewModel)
                        }
                        composable<CardLookupRoute> {
                            CardLookupScreen(
                                viewModel = viewModel,
                                onCitizenFound = { id -> navController.navigate(CitizenDetailRoute(id)) }
                            )
                        }
                        composable<IdCardRoute> { entry ->
                            val args = entry.toRoute<IdCardRoute>()
                            IdCardScreen(personId = args.personId, viewModel = viewModel)
                        }
                        composable<CitizenFormExportRoute> { entry ->
                            val args = entry.toRoute<CitizenFormExportRoute>()
                            CitizenFormExportScreen(personId = args.personId, viewModel = viewModel)
                        }
                        composable<ReportsRoute> {
                            ReportsScreen(
                                viewModel = viewModel,
                                canExport = isAdmin || permissions.canExport
                            )
                        }
                        composable<SearchFilterRoute> {
                            SearchFilterScreen(
                                viewModel = viewModel,
                                onSelectCitizen = { id -> navController.navigate(CitizenDetailRoute(id)) }
                            )
                        }
                        composable<BackupRestoreRoute> {
                            BackupRestoreScreen(viewModel = viewModel)
                        }
                        composable<SettingsRoute> {
                            SettingsScreen(
                                viewModel = viewModel,
                                isAdmin = isAdmin,
                                googleEmail = googleEmail,
                                isCloudConnected = cloudSyncViewModel != null,
                                onCloudSync = performCloudSync
                            )
                        }
                        composable<AuditLogsRoute> {
                            AuditLogsScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}
