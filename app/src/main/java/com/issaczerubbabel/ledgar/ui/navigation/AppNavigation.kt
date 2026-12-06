package com.issaczerubbabel.ledgar.ui.navigation

import androidx.compose.material.icons.automirrored.filled.MenuBook
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import com.issaczerubbabel.ledgar.ui.screens.BucketDetailScreen
import com.issaczerubbabel.ledgar.ui.screens.BudgetHomeScreen
import com.issaczerubbabel.ledgar.ui.screens.FundDetailScreen
import com.issaczerubbabel.ledgar.ui.screens.FundsScreen
import com.issaczerubbabel.ledgar.ui.screens.HistoryScreen
import com.issaczerubbabel.ledgar.viewmodel.HistoryViewModel
import com.issaczerubbabel.ledgar.ui.screens.TripExpenseScreen
import com.issaczerubbabel.ledgar.ui.screens.TripReviewScreen
import com.issaczerubbabel.ledgar.ui.screens.TripScreen
import com.issaczerubbabel.ledgar.ui.screens.TripsScreen
import com.issaczerubbabel.ledgar.ui.screens.PlanBucketsScreen
import com.issaczerubbabel.ledgar.ui.screens.StartCycleScreen
import com.issaczerubbabel.ledgar.ui.screens.InsightsScreen
import com.issaczerubbabel.ledgar.ui.screens.LogScreen
import com.issaczerubbabel.ledgar.ui.screens.AccountDetailScreen
import com.issaczerubbabel.ledgar.ui.screens.AccountsScreen
import com.issaczerubbabel.ledgar.ui.screens.AccountFormScreen
import com.issaczerubbabel.ledgar.ui.screens.BookmarksScreen
import com.issaczerubbabel.ledgar.ui.screens.DropdownManagementScreen
import com.issaczerubbabel.ledgar.ui.screens.NetWorthScreen
import com.issaczerubbabel.ledgar.ui.screens.SearchScreen
import com.issaczerubbabel.ledgar.ui.screens.RepeatingScreen
import com.issaczerubbabel.ledgar.ui.screens.SplitsScreen
import com.issaczerubbabel.ledgar.ui.screens.MoreScreen
import com.issaczerubbabel.ledgar.ui.screens.SettingsScreen
import androidx.hilt.navigation.compose.hiltViewModel
import com.issaczerubbabel.ledgar.ui.screens.AppsScriptSetupScreen
import com.issaczerubbabel.ledgar.ui.screens.ChangelogScreen
import com.issaczerubbabel.ledgar.ui.screens.CaptureInboxScreen
import com.issaczerubbabel.ledgar.ui.screens.CaptureSettingsScreen
import com.issaczerubbabel.ledgar.ui.screens.UnparsedAlertsScreen
import com.issaczerubbabel.ledgar.viewmodel.CaptureBadgeViewModel
import com.issaczerubbabel.ledgar.data.preferences.AppLockAuthMode
import com.issaczerubbabel.ledgar.viewmodel.AccountFormResult
import com.issaczerubbabel.ledgar.viewmodel.AppLockViewModel
import kotlinx.coroutines.launch

sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    object Log : Screen(
        "log?transactionId={transactionId}&copyTransactionId={copyTransactionId}&copyDateMode={copyDateMode}" +
            "&prefillType={prefillType}&prefillAccountId={prefillAccountId}&prefillDate={prefillDate}" +
            "&repeatRuleId={repeatRuleId}&repeatMode={repeatMode}&captureId={captureId}",
        "Log",
        Icons.Filled.AddCircle
    )
    object Trans : Screen("trans", "Ledger", Icons.AutoMirrored.Filled.MenuBook)
    object Search : Screen("search", "Search", Icons.Filled.MoreHoriz)
    object Bookmarks : Screen("bookmarks", "Bookmarks", Icons.Filled.Star)
    object Stats : Screen("stats", "Stats", Icons.Filled.BarChart)
    object Budget : Screen("budget", "Budget", Icons.Filled.AccountBalanceWallet)
    object StartCycle : Screen("start_cycle", "StartCycle", Icons.Filled.AccountBalanceWallet)
    object PlanBuckets : Screen("plan_buckets", "PlanBuckets", Icons.Filled.AccountBalanceWallet)
    object BucketDetail : Screen("bucket/{bucketId}", "BucketDetail", Icons.Filled.AccountBalanceWallet)
    object Accounts : Screen("accounts", "Accounts", Icons.Filled.Paid)
    object AccountDetail : Screen("account_detail/{accountId}", "AccountDetail", Icons.Filled.Paid)
    object NetWorth : Screen("net_worth", "NetWorth", Icons.Filled.BarChart)
    object AccountForm : Screen("account_form?accountId={accountId}", "AccountForm", Icons.Filled.Paid)
    object More : Screen("more", "More", Icons.Filled.MoreHoriz)
    object Settings : Screen("settings", "Settings", Icons.Filled.Settings)
    object DropdownManagement : Screen("dropdown_management", "DropdownManagement", Icons.Filled.Settings)
    object AppsScriptSetup : Screen("apps_script_setup", "AppsScriptSetup", Icons.Filled.Settings)
    object Changelog : Screen("changelog", "Changelog", Icons.Filled.Settings)
    object CaptureInbox : Screen("capture_inbox", "CaptureInbox", Icons.Filled.Settings)
    object Repeating : Screen("repeating?ruleId={ruleId}", "Repeating", Icons.Filled.Settings)
    object CaptureSettings : Screen("capture_settings", "CaptureSettings", Icons.Filled.Settings)
    object CaptureUnparsed : Screen("capture_unparsed", "CaptureUnparsed", Icons.Filled.Settings)
    object Trips : Screen("trips", "Trips", Icons.Filled.Settings)
    object Trip : Screen("trip/{tripId}", "Trip", Icons.Filled.Settings)
    object TripExpense : Screen("trip_expense/{tripId}?expenseId={expenseId}&captureId={captureId}", "TripExpense", Icons.Filled.Settings)
    object TripReview : Screen("trip_review/{tripId}", "TripReview", Icons.Filled.Settings)
    object Funds : Screen("funds", "Funds", Icons.Filled.Settings)
    object FundDetail : Screen("fund/{fundId}", "FundDetail", Icons.Filled.Settings)
    object Splits : Screen("splits", "Splits", Icons.Filled.Settings)
}

private fun tripExpenseRoute(tripId: Long, expenseId: Long = 0L, captureId: Long = 0L) =
    "trip_expense/$tripId?expenseId=$expenseId&captureId=$captureId"

/** Screens reached from More (trips, repeats and settings); the tab stays highlighted while you are on them. */
private val MORE_SUB_ROUTES = setOf(
    Screen.Settings.route,
    Screen.Repeating.route,
    Screen.Trips.route,
    Screen.Trip.route,
    Screen.TripExpense.route,
    Screen.TripReview.route,
    Screen.Funds.route,
    Screen.FundDetail.route,
    Screen.Splits.route
)

private const val LOG_BASE_ROUTE = "log"

/** Screens reached from the Budget tab; the tab stays highlighted while you are on them. */
private val BUDGET_SUB_ROUTES = setOf(Screen.StartCycle.route, Screen.PlanBuckets.route, Screen.BucketDetail.route)
private const val APP_LOCK_AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

private fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

private fun buildSystemAuthIssueMessage(code: Int): Pair<String, String> {
    return when (code) {
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
            "Security Setup Required" to
                "No biometric or device credential is configured. Set up fingerprint/face or a lock screen pattern/PIN/password in system settings."

        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
            "Biometric Hardware Missing" to
                "This device has no biometric hardware. Use a device credential lock (pattern/PIN/password) or switch app lock mode to App PIN."

        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
            "Biometric Temporarily Unavailable" to
                "Biometric hardware is currently unavailable. Try again in a few seconds or use App PIN mode."

        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
            "Security Update Required" to
                "The device requires a security update before biometric authentication can be used."

        BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED ->
            "Authentication Unsupported" to
                "This device or OEM policy does not support the requested system authentication mode."

        BiometricManager.BIOMETRIC_STATUS_UNKNOWN ->
            "Authentication Status Unknown" to
                "The system could not determine biometric availability. Check lock screen and biometric enrollment in settings."

        else ->
            "Authentication Unavailable" to
                "System biometric/device credential authentication is unavailable (code: $code)."
    }
}

private fun Context.openSystemSecuritySettings() {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
            putExtra(
                Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                APP_LOCK_AUTHENTICATORS
            )
        }
    } else {
        Intent(Settings.ACTION_SECURITY_SETTINGS)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(intent) }
}

private fun logRoute(
    transactionId: Long? = null,
    copyTransactionId: Long? = null,
    useTodayDateForCopy: Boolean = false,
    prefillType: String? = null,
    prefillAccountId: Long? = null,
    /** A date for this one Transaction (the Calendar's "Add on <day>"); it never pins the date. */
    prefillDate: java.time.LocalDate? = null,
    /** With [repeatMode] "occurrence" (Edit & add) or "rule" (edit the Repeat rule). */
    repeatRuleId: Long? = null,
    repeatMode: String? = null,
    /** Edit on a To review card: Save confirms that capture. */
    captureId: Long? = null
): String {
    val params = mutableListOf<String>()
    transactionId?.let { params += "transactionId=$it" }
    copyTransactionId?.let {
        params += "copyTransactionId=$it"
        params += "copyDateMode=${if (useTodayDateForCopy) "today" else "original"}"
    }
    prefillType?.let { params += "prefillType=$it" }
    prefillAccountId?.let { params += "prefillAccountId=$it" }
    prefillDate?.let { params += "prefillDate=$it" }
    repeatRuleId?.let {
        params += "repeatRuleId=$it"
        params += "repeatMode=${repeatMode.orEmpty()}"
    }
    captureId?.let { params += "captureId=$it" }
    return if (params.isEmpty()) LOG_BASE_ROUTE else "$LOG_BASE_ROUTE?${params.joinToString("&")}" 
}

/** Screens reached from the Ledger: its tab stays highlighted on them. */
private val LEDGER_SUB_ROUTES = setOf(Screen.Search.route, Screen.Bookmarks.route, Screen.CaptureInbox.route)

val bottomNavItems = listOf(Screen.Trans, Screen.Stats, Screen.Budget, Screen.Accounts, Screen.More)

@Composable
fun AppNavigation(
    openAddTransaction: Boolean = false,
    onAddTransactionOpened: () -> Unit = {},
    openCaptureInbox: Boolean = false,
    onCaptureInboxOpened: () -> Unit = {}
) {
    val navController = rememberNavController()
    // What a transaction sheet's Edit and Copy buttons open, wherever the sheet is.
    val editTransaction: (Long) -> Unit = { id ->
        navController.navigate(logRoute(transactionId = id)) { launchSingleTop = true }
    }
    val copyTransaction: (Long, Boolean) -> Unit = { id, useToday ->
        navController.navigate(logRoute(copyTransactionId = id, useTodayDateForCopy = useToday)) { launchSingleTop = true }
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val appLockViewModel: AppLockViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val lockConfig by appLockViewModel.config.collectAsStateWithLifecycle()
    val captureBadgeViewModel: CaptureBadgeViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val pendingCaptures by captureBadgeViewModel.pendingCount.collectAsStateWithLifecycle()
    if (!lockConfig.isLoaded) return

    val startDestination = if (lockConfig.enabled) LOG_BASE_ROUTE else Screen.Trans.route
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    var authInProgress by remember { mutableStateOf(false) }
    var lockRedirectInProgress by remember { mutableStateOf(false) }
    var showPinUnlockDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinErrorMessage by remember { mutableStateOf<String?>(null) }
    var showSystemAuthIssueDialog by remember { mutableStateOf(false) }
    var systemAuthIssueTitle by remember { mutableStateOf("") }
    var systemAuthIssueMessage by remember { mutableStateOf("") }
    val isRootLogScreen =
        currentDest?.route?.startsWith(LOG_BASE_ROUTE) == true && navController.previousBackStackEntry == null

    val showBottomBar =
        currentDest?.route != Screen.Log.route &&
            currentDest?.route != Screen.AccountForm.route

    val navigateToTransactionsAfterUnlock = {
        appLockViewModel.markUnlocked()
        val navigated = runCatching {
            navController.navigate(Screen.Trans.route) {
                if (lockConfig.enabled) {
                    popUpTo(LOG_BASE_ROUTE) { inclusive = true }
                } else {
                    popUpTo(Screen.Trans.route) { inclusive = false }
                }
                launchSingleTop = true
            }
        }.isSuccess

        if (!navigated) {
            runCatching {
                navController.navigate(Screen.Trans.route) {
                    launchSingleTop = true
                }
            }
        }
    }

    val launchSystemAuth: () -> Unit = launchSystemAuth@{
        val activity = context.findFragmentActivity() ?: run {
            Toast.makeText(context, "Unable to start authentication", Toast.LENGTH_SHORT).show()
            return@launchSystemAuth
        }

        val biometricManager = BiometricManager.from(activity)
        val authStatus = biometricManager.canAuthenticate(APP_LOCK_AUTHENTICATORS)
        if (authStatus != BiometricManager.BIOMETRIC_SUCCESS) {
            val (title, message) = buildSystemAuthIssueMessage(authStatus)
            systemAuthIssueTitle = title
            systemAuthIssueMessage = message
            showSystemAuthIssueDialog = true
            if (lockConfig.authMode == AppLockAuthMode.SYSTEM_OR_PIN && lockConfig.hasPinConfigured) {
                pinErrorMessage = null
                pinInput = ""
                showPinUnlockDialog = true
            }
            return@launchSystemAuth
        }

        authInProgress = true
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    authInProgress = false
                    navigateToTransactionsAfterUnlock()
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) {
                    authInProgress = false
                }

                override fun onAuthenticationFailed() {
                    // Keep the prompt open for another attempt.
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock L-Edgar")
            .setSubtitle("Authenticate to open your main screens")
            .setAllowedAuthenticators(APP_LOCK_AUTHENTICATORS)
            .build()

        prompt.authenticate(promptInfo)
    }

    val startUnlockFromLog: () -> Unit = startUnlockFromLog@{
        if (!lockConfig.enabled) {
            navigateToTransactionsAfterUnlock()
            return@startUnlockFromLog
        }
        if (authInProgress) return@startUnlockFromLog

        // Root Log -> main app entry always goes through system credentials.
        launchSystemAuth()
    }

    val enterAppFromLog: () -> Unit = {
        startUnlockFromLog()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> appLockViewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> appLockViewModel.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // A launch that asked for Add Transaction. With App Lock on, Add Transaction is already where
    // the app opens, so the lock gate is unchanged.
    LaunchedEffect(openAddTransaction, currentDest?.route) {
        if (!openAddTransaction || currentDest == null) return@LaunchedEffect
        if (currentDest.route?.startsWith(LOG_BASE_ROUTE) != true) {
            navController.navigate(logRoute()) { launchSingleTop = true }
        }
        onAddTransactionOpened()
    }

    // A launch that asked for To review. With App Lock on, it waits for the unlock: the lock gate
    // would send any other screen straight back to Add Transaction.
    LaunchedEffect(openCaptureInbox, lockConfig.enabled, appLockViewModel.isUnlocked, currentDest?.route) {
        if (!openCaptureInbox || currentDest == null) return@LaunchedEffect
        if (lockConfig.enabled && !appLockViewModel.isUnlocked) return@LaunchedEffect
        if (currentDest.route != Screen.CaptureInbox.route) {
            navController.navigate(Screen.CaptureInbox.route) { launchSingleTop = true }
        }
        onCaptureInboxOpened()
    }

    LaunchedEffect(lockConfig.enabled, appLockViewModel.isUnlocked, currentDest?.route) {
        val route = currentDest?.route ?: return@LaunchedEffect
        val isLogRoute = route.startsWith(LOG_BASE_ROUTE)
        val shouldRedirectToLockGate =
            lockConfig.enabled && !appLockViewModel.isUnlocked && !isLogRoute

        if (!shouldRedirectToLockGate) {
            lockRedirectInProgress = false
            return@LaunchedEffect
        }

        if (!lockRedirectInProgress) {
            lockRedirectInProgress = true
            navController.navigate(logRoute()) {
                popUpTo(navController.graph.findStartDestination().id)
                launchSingleTop = true
            }
        }
    }

    if (showPinUnlockDialog) {
        AlertDialog(
            onDismissRequest = {
                showPinUnlockDialog = false
                pinInput = ""
                pinErrorMessage = null
            },
            title = { Text("Enter App PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { value ->
                            pinInput = value.filter(Char::isDigit).take(8)
                            pinErrorMessage = null
                        },
                        singleLine = true,
                        label = { Text("PIN") },
                        isError = pinErrorMessage != null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword
                        )
                    )
                    pinErrorMessage?.let { message ->
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val verified = appLockViewModel.verifyPin(pinInput)
                        if (verified) {
                            showPinUnlockDialog = false
                            pinInput = ""
                            pinErrorMessage = null
                            navigateToTransactionsAfterUnlock()
                        } else {
                            pinErrorMessage = "Incorrect PIN"
                        }
                    }
                }) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPinUnlockDialog = false
                    pinInput = ""
                    pinErrorMessage = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSystemAuthIssueDialog) {
        AlertDialog(
            onDismissRequest = { showSystemAuthIssueDialog = false },
            title = { Text(systemAuthIssueTitle) },
            text = { Text(systemAuthIssueMessage) },
            confirmButton = {
                TextButton(onClick = {
                    showSystemAuthIssueDialog = false
                    context.openSystemSecuritySettings()
                }) {
                    Text("Open Security Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSystemAuthIssueDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = fadeIn(animationSpec = tween(220)) +
                    slideInVertically(
                        animationSpec = tween(220),
                        initialOffsetY = { it / 2 }
                    ),
                exit = fadeOut(animationSpec = tween(180)) +
                    slideOutVertically(
                        animationSpec = tween(180),
                        targetOffsetY = { it / 2 }
                    )
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    bottomNavItems.forEach { screen ->
                        val selected = currentDest?.hierarchy?.any { it.route == screen.route } == true ||
                            (screen == Screen.Budget && currentDest?.route in BUDGET_SUB_ROUTES) ||
                            (screen == Screen.Trans && currentDest?.route in LEDGER_SUB_ROUTES) ||
                            (screen == Screen.More && currentDest?.route in MORE_SUB_ROUTES)
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (screen != Screen.Trans) {
                                    // Leaving the Ledger clears its filter, even if Back later returns to it.
                                    runCatching { navController.getBackStackEntry(Screen.Trans.route) }.getOrNull()
                                        ?.savedStateHandle?.set(HistoryViewModel.LEFT_LEDGER, true)
                                }
                                navController.navigate(screen.route) {
                                    popUpTo(screen.route) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            icon = {
                                if (screen == Screen.Trans && pendingCaptures > 0) {
                                    BadgedBox(badge = { Badge { Text(pendingCaptures.toString()) } }) {
                                        Icon(screen.icon, contentDescription = "${screen.label}, $pendingCaptures to review")
                                    }
                                } else {
                                    Icon(screen.icon, contentDescription = screen.label)
                                }
                            },
                            label = { Text(screen.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = {
                fadeIn(animationSpec = tween(220)) +
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(220)
                    )
            },
            exitTransition = {
                fadeOut(animationSpec = tween(180)) +
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(180)
                    )
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(180)) +
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(180)
                    )
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(160)) +
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(160)
                    )
            }
        ) {
            composable(
                route = Screen.Log.route,
                arguments = listOf(
                    navArgument("transactionId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("copyTransactionId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("copyDateMode") {
                        type = NavType.StringType
                        defaultValue = "original"
                    },
                    navArgument("prefillType") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("prefillAccountId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("prefillDate") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("repeatRuleId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("repeatMode") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("captureId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                LogScreen(
                    showEnterAppButton = isRootLogScreen,
                    onEnterApp = enterAppFromLog,
                    onBack = {
                        if (isRootLogScreen) {
                            startUnlockFromLog()
                            return@LogScreen
                        }

                        if (appLockViewModel.isUnlocked) {
                            val popped = navController.popBackStack()
                            if (!popped && isRootLogScreen) {
                                enterAppFromLog()
                            }
                            return@LogScreen
                        }

                        startUnlockFromLog()
                    },
                    onSaved = { navController.popBackStack() },
                    onOpenRepeatRule = { ruleId ->
                        navController.navigate("repeating?ruleId=$ruleId") { launchSingleTop = true }
                    }
                )
            }
            composable(
                route = Screen.Repeating.route,
                arguments = listOf(navArgument("ruleId") { type = NavType.LongType; defaultValue = -1L })
            ) { entry ->
                RepeatingScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onEditAndAdd = { ruleId ->
                        navController.navigate(logRoute(repeatRuleId = ruleId, repeatMode = "occurrence")) { launchSingleTop = true }
                    },
                    onEditRule = { ruleId ->
                        navController.navigate(logRoute(repeatRuleId = ruleId, repeatMode = "rule")) { launchSingleTop = true }
                    },
                    initialRuleId = entry.arguments?.getLong("ruleId")?.takeIf { it > 0L }
                )
            }
            composable(Screen.Trans.route) {
                HistoryScreen(
                    navInsets = innerPadding,
                    onNavigateToLog = {
                        navController.navigate(logRoute()) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true; restoreState = true
                        }
                    },
                    onAddOnDate = { date ->
                        navController.navigate(logRoute(prefillDate = date)) { launchSingleTop = true }
                    },
                    onNavigateToEditTransaction = editTransaction,
                    onNavigateToCopyTransaction = copyTransaction,
                    onNavigateToBookmarks = {
                        navController.navigate(Screen.Bookmarks.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToSearch = {
                        navController.navigate(Screen.Search.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToCaptureInbox = {
                        navController.navigate(Screen.CaptureInbox.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToRepeating = {
                        navController.navigate(MoreFeatures.REPEATING_ROUTE) { launchSingleTop = true }
                    },
                    onNavigateToSplits = {
                        navController.navigate(Screen.Splits.route) { launchSingleTop = true }
                    },
                    onOpenTrip = { tripId -> navController.navigate("trip/$tripId") { launchSingleTop = true } },
                    onAddTripExpense = { tripId -> navController.navigate(tripExpenseRoute(tripId)) { launchSingleTop = true } }
                )
            }
            composable(Screen.Stats.route) {
                InsightsScreen(
                    innerPadding = innerPadding,
                    onSetUpCycle = { navController.navigate(Screen.StartCycle.route) { launchSingleTop = true } },
                    onOpenFund = { fundId -> navController.navigate("fund/$fundId") { launchSingleTop = true } }
                )
            }
            composable(Screen.Budget.route) {
                BudgetHomeScreen(
                    innerPadding = innerPadding,
                    onOpenBucket = { bucketId ->
                        navController.navigate("bucket/$bucketId") { launchSingleTop = true }
                    },
                    onPlanBuckets = {
                        navController.navigate(Screen.PlanBuckets.route) { launchSingleTop = true }
                    },
                    onStartCycle = {
                        navController.navigate(Screen.StartCycle.route) { launchSingleTop = true }
                    },
                    onOpenFund = { fundId -> navController.navigate("fund/$fundId") { launchSingleTop = true } },
                    onManageRepeats = { navController.navigate(MoreFeatures.REPEATING_ROUTE) { launchSingleTop = true } },
                    onOpenSplits = { navController.navigate(Screen.Splits.route) { launchSingleTop = true } }
                )
            }
            composable(Screen.StartCycle.route) {
                StartCycleScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onDone = { navController.popBackStack() }
                )
            }
            composable(Screen.PlanBuckets.route) {
                PlanBucketsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onOpenBucket = { bucketId ->
                        navController.navigate("bucket/$bucketId") { launchSingleTop = true }
                    },
                    onStartCycle = {
                        navController.navigate(Screen.StartCycle.route) { launchSingleTop = true }
                    }
                )
            }
            composable(
                route = Screen.BucketDetail.route,
                arguments = listOf(navArgument("bucketId") { type = NavType.LongType })
            ) {
                BucketDetailScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Accounts.route) {
                AccountsScreen(
                    innerPadding = innerPadding,
                    onOpenAccountDetail = { accountId ->
                        navController.navigate("account_detail/$accountId")
                    },
                    onOpenNetWorth = {
                        navController.navigate(Screen.NetWorth.route) {
                            launchSingleTop = true
                        }
                    },
                    onAddAccount = { navController.navigate("account_form") { launchSingleTop = true } },
                    onOpenTransaction = { transactionId ->
                        navController.navigate(logRoute(transactionId = transactionId)) { launchSingleTop = true }
                    },
                )
            }
            composable(
                route = Screen.AccountForm.route,
                arguments = listOf(
                    navArgument("accountId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                AccountFormScreen(
                    onClose = { navController.popBackStack() },
                    onFinished = { result ->
                        // An archived or deleted Account's page is gone too: go back to the Accounts tab.
                        val backToAccounts = result != AccountFormResult.Saved &&
                            navController.popBackStack(Screen.Accounts.route, inclusive = false)
                        if (!backToAccounts) navController.popBackStack()
                    }
                )
            }
            composable(Screen.More.route) {
                MoreScreen(
                    innerPadding = innerPadding,
                    onNavigateToSettings = {
                        navController.navigate(Screen.Settings.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToFeature = { route ->
                        navController.navigate(route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToDropdownManagement = {
                        navController.navigate(Screen.DropdownManagement.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToAppsScriptSetup = {
                        navController.navigate(Screen.AppsScriptSetup.route) {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(Screen.Settings.route) { entry ->
                // Share More's SettingsViewModel so a running backup or restore keeps its state across both screens.
                val moreEntry = remember(entry) { navController.getBackStackEntry(Screen.More.route) }
                SettingsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onNavigateToAppsScriptSetup = {
                        navController.navigate(Screen.AppsScriptSetup.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToChangelog = {
                        navController.navigate(Screen.Changelog.route) {
                            launchSingleTop = true
                        }
                    },
                    vm = hiltViewModel(moreEntry)
                )
            }
            composable(Screen.CaptureInbox.route) {
                CaptureInboxScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onAddToTrip = { tripId, captureId ->
                        navController.navigate(tripExpenseRoute(tripId, captureId = captureId)) { launchSingleTop = true }
                    },
                    onEdit = { captureId ->
                        navController.navigate(logRoute(captureId = captureId)) { launchSingleTop = true }
                    }
                )
            }
            composable(Screen.Trips.route) {
                TripsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onOpenTrip = { tripId -> navController.navigate("trip/$tripId") { launchSingleTop = true } }
                )
            }
            composable(
                route = Screen.Trip.route,
                arguments = listOf(navArgument("tripId") { type = NavType.LongType })
            ) { entry ->
                val tripId = entry.arguments?.getLong("tripId") ?: 0L
                TripScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onAddExpense = { navController.navigate(tripExpenseRoute(tripId)) { launchSingleTop = true } },
                    onEditExpense = { expenseId -> navController.navigate(tripExpenseRoute(tripId, expenseId)) { launchSingleTop = true } },
                    onReview = { navController.navigate("trip_review/$tripId") { launchSingleTop = true } }
                )
            }
            composable(
                route = Screen.TripExpense.route,
                arguments = listOf(
                    navArgument("tripId") { type = NavType.LongType },
                    navArgument("expenseId") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("captureId") { type = NavType.LongType; defaultValue = 0L }
                )
            ) {
                TripExpenseScreen(
                    innerPadding = innerPadding,
                    onDone = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.TripReview.route,
                arguments = listOf(navArgument("tripId") { type = NavType.LongType })
            ) {
                TripReviewScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onPosted = { navController.popBackStack() }
                )
            }
            composable(Screen.Funds.route) {
                FundsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onOpenFund = { fundId -> navController.navigate("fund/$fundId") { launchSingleTop = true } }
                )
            }
            composable(Screen.Splits.route) {
                SplitsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.FundDetail.route,
                arguments = listOf(navArgument("fundId") { type = NavType.LongType })
            ) {
                FundDetailScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onEditTransaction = editTransaction,
                    onCopyTransaction = copyTransaction
                )
            }
            composable(Screen.CaptureSettings.route) {
                CaptureSettingsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onNavigateToUnparsed = {
                        navController.navigate(Screen.CaptureUnparsed.route) {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(Screen.CaptureUnparsed.route) {
                UnparsedAlertsScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Changelog.route) {
                ChangelogScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.DropdownManagement.route) {
                DropdownManagementScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.AppsScriptSetup.route) {
                AppsScriptSetupScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Bookmarks.route) {
                BookmarksScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onEditTransaction = editTransaction,
                    onCopyTransaction = copyTransaction
                )
            }
            composable(Screen.Search.route) {
                SearchScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onEditTransaction = editTransaction,
                    onCopyTransaction = copyTransaction
                )
            }
            composable("account_detail/{accountId}") {
                AccountDetailScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                    onEditTransaction = editTransaction,
                    onCopyTransaction = copyTransaction,
                    onAddTransaction = { type, accountId ->
                        navController.navigate(logRoute(prefillType = type, prefillAccountId = accountId)) {
                            launchSingleTop = true
                        }
                    },
                    onEditAccount = { accountId ->
                        navController.navigate("account_form?accountId=$accountId") { launchSingleTop = true }
                    }
                )
            }
            composable(Screen.NetWorth.route) {
                NetWorthScreen(
                    innerPadding = innerPadding,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
