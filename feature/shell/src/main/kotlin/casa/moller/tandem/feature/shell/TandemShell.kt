package casa.moller.tandem.feature.shell

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
import casa.moller.tandem.core.model.error.isConnectivityProblem
import casa.moller.tandem.core.model.server.ServerCompatibility
import casa.moller.tandem.core.ui.AppStatus
import casa.moller.tandem.core.ui.drink.LocalDrinkSuggestion
import casa.moller.tandem.core.ui.language.AppLanguage
import casa.moller.tandem.core.ui.language.LanguageController
import casa.moller.tandem.core.ui.language.rememberLanguageController
import casa.moller.tandem.core.ui.navigation.AppChrome
import casa.moller.tandem.core.ui.navigation.FullScreenDestination
import casa.moller.tandem.core.ui.navigation.LocalAppChrome
import casa.moller.tandem.core.ui.status.SafeModeInfoScreen
import casa.moller.tandem.core.ui.status.SendAnywayState
import casa.moller.tandem.core.ui.status.TANDEM_RELEASES_URL
import casa.moller.tandem.feature.cook.navigation.CookKey
import casa.moller.tandem.feature.cook.navigation.KitchenKey
import casa.moller.tandem.feature.cook.navigation.TimersKey
import casa.moller.tandem.feature.cook.navigation.cookKeyAlongside
import casa.moller.tandem.feature.mealplan.navigation.MealCalendarKey
import casa.moller.tandem.feature.mealplan.navigation.PlanMealKey
import casa.moller.tandem.feature.mealplan.navigation.WeekAgendaKey
import casa.moller.tandem.feature.mealplan.navigation.WeekShoppingKey
import casa.moller.tandem.feature.pantry.navigation.MakeNowKey
import casa.moller.tandem.feature.pantry.navigation.PantryDestination
import casa.moller.tandem.feature.pantry.navigation.PantryEntryKey
import casa.moller.tandem.feature.pantry.navigation.PantryKey
import casa.moller.tandem.feature.pantry.navigation.PantryLocationKey
import casa.moller.tandem.feature.pantry.navigation.StaplesKey
import casa.moller.tandem.feature.pantry.navigation.UnpackKey
import casa.moller.tandem.feature.recipes.books.BookPanePlaceholder
import casa.moller.tandem.feature.recipes.books.FAVORITES_SELECTION
import casa.moller.tandem.feature.recipes.books.RecipeCollection
import casa.moller.tandem.feature.recipes.books.WANT_TO_COOK_SELECTION
import casa.moller.tandem.feature.recipes.navigation.BookDetailKey
import casa.moller.tandem.feature.recipes.navigation.BooksKey
import casa.moller.tandem.feature.recipes.navigation.CreateDrinkKey
import casa.moller.tandem.feature.recipes.navigation.DrinkDestination
import casa.moller.tandem.feature.recipes.navigation.DrinkDetailKey
import casa.moller.tandem.feature.recipes.navigation.DrinksKey
import casa.moller.tandem.feature.recipes.navigation.FavoritesKey
import casa.moller.tandem.feature.recipes.navigation.PairingPickerKey
import casa.moller.tandem.feature.recipes.navigation.RecipeDetailKey
import casa.moller.tandem.feature.recipes.navigation.RecipeEditorKey
import casa.moller.tandem.feature.recipes.navigation.RecipeImportKey
import casa.moller.tandem.feature.recipes.navigation.RecipeInboxKey
import casa.moller.tandem.feature.recipes.navigation.RecipeInboxSettingsKey
import casa.moller.tandem.feature.recipes.navigation.WantToCookKey
import casa.moller.tandem.feature.scan.navigation.AiSettingsKey
import casa.moller.tandem.feature.scan.navigation.BarcodeScanKey
import casa.moller.tandem.feature.scan.navigation.FridgeScanKey
import casa.moller.tandem.feature.scan.navigation.ReceiptScanKey
import casa.moller.tandem.feature.scan.navigation.RecipeTextScanKey
import casa.moller.tandem.feature.scan.navigation.ScanDestination
import casa.moller.tandem.feature.scan.navigation.ScanReviewKey
import casa.moller.tandem.feature.shell.accounts.AccountsPage
import casa.moller.tandem.feature.shell.accounts.RouteAccountsPage
import casa.moller.tandem.feature.shell.accounts.sharePendingChanges
import casa.moller.tandem.feature.shell.assistant.AssistantPage
import casa.moller.tandem.feature.shell.assistant.NoAssistantPage
import casa.moller.tandem.feature.shell.assistant.RouteAssistantPage
import casa.moller.tandem.feature.shell.lock.AppLockPage
import casa.moller.tandem.feature.shell.lock.NoAppLockPage
import casa.moller.tandem.feature.shell.lock.RouteAppLockPage
import casa.moller.tandem.feature.shell.more.AboutScreen
import casa.moller.tandem.feature.shell.more.LanguageScreen
import casa.moller.tandem.feature.shell.more.LicenseTextScreen
import casa.moller.tandem.feature.shell.more.LicensesScreen
import casa.moller.tandem.feature.shell.more.MoreScreen
import casa.moller.tandem.feature.shell.navigation.AboutKey
import casa.moller.tandem.feature.shell.navigation.AccountsKey
import casa.moller.tandem.feature.shell.navigation.AppLockKey
import casa.moller.tandem.feature.shell.navigation.AppearanceSettingsKey
import casa.moller.tandem.feature.shell.navigation.AssistantSettingsKey
import casa.moller.tandem.feature.shell.navigation.CookingSettingsKey
import casa.moller.tandem.feature.shell.navigation.DiagnosticsKey
import casa.moller.tandem.feature.shell.navigation.FastPushSettingsKey
import casa.moller.tandem.feature.shell.navigation.LanguageKey
import casa.moller.tandem.feature.shell.navigation.LicenseTextKey
import casa.moller.tandem.feature.shell.navigation.LicensesKey
import casa.moller.tandem.feature.shell.navigation.MoreKey
import casa.moller.tandem.feature.shell.navigation.PendingChangesKey
import casa.moller.tandem.feature.shell.navigation.PermissionsKey
import casa.moller.tandem.feature.shell.navigation.RecipesKey
import casa.moller.tandem.feature.shell.navigation.RouteShellFeatures
import casa.moller.tandem.feature.shell.navigation.SafeModeInfoKey
import casa.moller.tandem.feature.shell.navigation.ShareImportRequest
import casa.moller.tandem.feature.shell.navigation.ShellFeatures
import casa.moller.tandem.feature.shell.navigation.ShellNavigationState
import casa.moller.tandem.feature.shell.navigation.ShellOpenRequest
import casa.moller.tandem.feature.shell.navigation.ShellTab
import casa.moller.tandem.feature.shell.navigation.ShoppingKey
import casa.moller.tandem.feature.shell.navigation.SyncSettingsKey
import casa.moller.tandem.feature.shell.navigation.TimerOpenRequest
import casa.moller.tandem.feature.shell.navigation.TodayKey
import casa.moller.tandem.feature.shell.navigation.WatchKey
import casa.moller.tandem.feature.shell.navigation.WeekKey
import casa.moller.tandem.feature.shell.navigation.isBookPage
import casa.moller.tandem.feature.shell.navigation.isMorePage
import casa.moller.tandem.feature.shell.navigation.rememberShellNavigationState
import casa.moller.tandem.feature.shell.pending.PendingChangesPage
import casa.moller.tandem.feature.shell.pending.RoutePendingChangesPage
import casa.moller.tandem.feature.shell.push.FastPushPage
import casa.moller.tandem.feature.shell.push.RouteFastPushPage
import casa.moller.tandem.feature.shell.settings.RouteSettingsPages
import casa.moller.tandem.feature.shell.settings.SettingsPages
import casa.moller.tandem.feature.shell.settings.SettingsPanePlaceholder
import casa.moller.tandem.feature.shell.status.ServerNotice
import casa.moller.tandem.feature.shell.status.ServerStatusFrame
import casa.moller.tandem.feature.shell.status.serverNotice
import casa.moller.tandem.feature.shell.timer.TimerHudFrame
import casa.moller.tandem.feature.shell.watch.NoWatchPage
import casa.moller.tandem.feature.shell.watch.RouteWatchPage
import casa.moller.tandem.feature.shell.watch.WatchPage
import casa.moller.tandem.feature.shopping.navigation.ShoppingHistoryKey
import casa.moller.tandem.feature.shopping.navigation.ShoppingListChoiceKey
import casa.moller.tandem.feature.shopping.navigation.ShoppingListKey
import casa.moller.tandem.feature.shopping.navigation.StoreModeKey
import casa.moller.tandem.feature.shopping.navigation.StoreReminderKey
import java.time.LocalDate

/**
 * The app after the intro (logged in or demo mode): five tabs in a [NavigationSuiteScaffold]
 * (plan 6.1/6.5) with one Navigation 3 back stack per tab.
 *
 * @param onConnectTandoor "Anslut din Tandoor" in demo mode: the app leaves demo mode and opens
 *   the intro at the server step (plan 6.2).
 * @param crashNotice shown at the top of Mer: the app's "Tandem crashed last time" card while a
 *   crash log is stored (plan 4.2 p7); emits nothing otherwise.
 * @param onLogInAgain "Log in again" on the banner after Tandoor refused the token: the app opens
 *   the intro at the server step for the same server (plan 4.1, 5.4).
 * @param timerRequest a tapped timer notification or lock-screen alarm (Phase 1b): opened once
 *   with [ShellNavigationState.openTimer], then [onTimerRequestHandled] is called.
 * @param onAddAccount Phase 2 (konto lane): "Add account" under Mer → Konton och servrar; the app
 *   opens the intro at the server step, cancellable back to the current account.
 * @param importRequest Fas 3 (import lane): a link, text, photo or PDF another app shared to
 *   Tandem (`ACTION_SEND`), opened once in "Importera recept"; then [onImportRequestHandled].
 * @param openRequest Fas 3 (widgets lane): where a shortcut, widget or the tile wants the app
 *   opened, done once ([ShellNavigationState.open]); then [onOpenRequestHandled].
 */
@Composable
fun TandemShell(
    onConnectTandoor: () -> Unit,
    modifier: Modifier = Modifier,
    onLogInAgain: (serverUrl: String) -> Unit = {},
    onAddAccount: () -> Unit = {},
    viewModel: ShellViewModel = hiltViewModel(),
    languageController: LanguageController = rememberLanguageController(),
    crashNotice: @Composable () -> Unit = {},
    timerRequest: TimerOpenRequest? = null,
    onTimerRequestHandled: () -> Unit = {},
    importRequest: ShareImportRequest? = null,
    onImportRequestHandled: () -> Unit = {},
    openRequest: ShellOpenRequest? = null,
    onOpenRequestHandled: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Plan 3.6 point 3: check the server version again when the app comes back to the
    // foreground (throttled to once per 15 minutes in the ViewModel).
    LifecycleResumeEffect(viewModel) {
        viewModel.onAppResumed()
        onPauseOrDispose { }
    }
    val navigation = rememberShellNavigationState()
    val currentOnTimerRequestHandled by rememberUpdatedState(onTimerRequestHandled)
    // Waits until the shell knows its source (demo or which account), so a timer of another
    // source opens the timer list, not that source's recipe id here (fix-ui, 0.2.0 review).
    val sourceKnown = state.mode !is ShellMode.Unavailable
    LaunchedEffect(navigation, timerRequest, sourceKnown) {
        if (timerRequest != null && sourceKnown) {
            navigation.openTimer(timerRequest, activeSource = state.timerSource)
            currentOnTimerRequestHandled()
        }
    }
    // Fas 3 (import lane): something shared to Tandem opens "Importera recept" on the Recipes tab.
    val currentOnImportRequestHandled by rememberUpdatedState(onImportRequestHandled)
    LaunchedEffect(navigation, importRequest, sourceKnown) {
        if (importRequest != null && sourceKnown) {
            navigation.openImport(importRequest)
            currentOnImportRequestHandled()
        }
    }
    // Fas 3 (widgets lane): a shortcut, a widget or the tile opened the app somewhere.
    val currentOnOpenRequestHandled by rememberUpdatedState(onOpenRequestHandled)
    LaunchedEffect(navigation, openRequest, sourceKnown) {
        if (openRequest != null && sourceKnown) {
            navigation.open(openRequest) { cookKeyAlongside(it, null, state.timers, state.timerSource) }
            currentOnOpenRequestHandled()
        }
    }
    // Phase 2 (konto lane): "Export changes" in the logout dialog opens the share sheet.
    val context = LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.pendingExports.collect { sharePendingChanges(context, it) }
    }
    var language by remember(languageController) { mutableStateOf(languageController.current) }
    ShellScaffold(
        state = state,
        navigation = navigation,
        actions = viewModel,
        language = language,
        onLanguageSelected = {
            language = it
            languageController.select(it)
        },
        onConnectTandoor = onConnectTandoor,
        features = RouteShellFeatures,
        modifier = modifier,
        crashNotice = crashNotice,
        onLogInAgain = onLogInAgain,
        // Fas 5 (butik lane): Mer → Inställningar → Påminnelse nära butiken (the shell's tests leave it out).
        storeReminderInMore = true,
        // Fas 5 (rss lane): Mer → Inställningar → Inkorg för recept (the shell's tests leave it out).
        recipeInboxInMore = true,
        // Fas 5 (funktioner lane): Mer → Assistenten with its ViewModels (tests leave the default NoAssistantPage).
        assistantPage = RouteAssistantPage,
        onAddAccount = onAddAccount,
        // Fas 5 (wear lane): Mer → Klockan with its ViewModels (tests leave the default NoWatchPage).
        watchPage = RouteWatchPage,
        // Fas 5 (las lane): Mer → Säkerhet → Lås appen (tests leave the default NoAppLockPage).
        appLockPage = RouteAppLockPage,
        // Mer → Väntande ändringar and the banner of stopped changes (the shell's tests leave them out).
        pendingChangesInMore = true,
    )
}

/** Test tag prefix of the shell root; the suffix is the [NavigationSuiteType] in use. */
const val SHELL_TEST_TAG_PREFIX = "tandem_shell:"

/** From this window width the rail is expanded with labels beside the icons (plan 6.5). */
const val EXPANDED_RAIL_MIN_WIDTH_DP: Int = 1000

/** Below this width (compact, i.e. phones in portrait) the shell uses a bottom bar. */
const val RAIL_MIN_WIDTH_DP: Int = 600

/** An expanded rail lists five tabs with labels; below this height it stays collapsed. */
const val EXPANDED_RAIL_MIN_HEIGHT_DP: Int = 480

/**
 * Navigation component for the window (plan 6.5, decided from the window size, never from "is
 * it a tablet"):
 * - width below 600 dp (phones in portrait): a short bottom bar;
 * - from 600 dp (phones in landscape, small tablets, split screen): a collapsed navigation rail,
 *   which keeps the full height for content (a propped-up phone in the kitchen);
 * - from 1000 dp, if the window is at least 480 dp tall: the rail expanded with labels beside the
 *   icons. The M3 Expressive expanded rail takes the place of the permanent navigation drawer
 *   from the plan's table.
 * - a collapsed rail on a window under 480 dp tall (a phone in landscape) is the shell's short rail
 *   ([shellUsesShortRail], device test 2026-11-14 B21): all five tabs in view, labels only when they fit.
 *
 * The raw window width is used, not the size class: the V2 size classes have no bucket at
 * 1000 dp (only 600/840/1200/1600). There is deliberately no exception for the tabletop posture.
 */
fun shellNavigationSuiteType(windowSize: DpSize): NavigationSuiteType = when {
    windowSize.width < RAIL_MIN_WIDTH_DP.dp -> NavigationSuiteType.ShortNavigationBarCompact

    windowSize.width >= EXPANDED_RAIL_MIN_WIDTH_DP.dp && windowSize.height >= EXPANDED_RAIL_MIN_HEIGHT_DP.dp ->
        NavigationSuiteType.WideNavigationRailExpanded

    else -> NavigationSuiteType.WideNavigationRailCollapsed
}

/** The current window size in dp (from the window's container size, like the adaptive library). */
@Composable
internal fun currentShellWindowSize(): DpSize = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }

/**
 * The status chip feature screens show next to their title ([LocalAppChrome]). "Offline" when the
 * last server check could not reach the server (Phase 1, idag-ui lane) or the sync pauses for a
 * missing network (sync lane); never in demo mode.
 */
internal val ShellUiState.appStatus: AppStatus?
    get() = when {
        isDemo -> AppStatus.Demo
        refreshError?.isConnectivityProblem == true || syncOffline -> AppStatus.Offline
        isSafeMode -> AppStatus.SafeMode
        else -> null
    }

/**
 * Stateless shell for previews and screenshot tests.
 *
 * Navigation (plan 6.1, docs/BYGGE.md "Navigering"):
 * - Every tab has its own back stack ([ShellNavigationState]); feature routes come from
 *   [features] and their callbacks become keys here.
 * - Recipes tab: the list is the list pane of a Navigation 3 list-detail scene
 *   ([ListDetailSceneStrategy]). On medium/expanded windows a recipe opened from the list shows
 *   in the detail pane beside it (a new pick replaces it); on compact windows the detail is a
 *   single pane.
 * - A [casa.moller.tandem.core.ui.navigation.FullScreenDestination] on top (recipe detail, later
 *   cook mode) hides the bottom bar on compact windows; the rail stays on wider windows unless
 *   the destination hides it on all widths.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun ShellScaffold(
    state: ShellUiState,
    navigation: ShellNavigationState,
    actions: ShellActions,
    language: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit,
    onConnectTandoor: () -> Unit,
    features: ShellFeatures,
    modifier: Modifier = Modifier,
    settingsPages: SettingsPages = RouteSettingsPages,
    // Device test 2026-11-14, round 3 (B21, B22): the window decides the rail's and the bar's labels too.
    windowSize: DpSize = currentShellWindowSize(),
    navigationSuiteType: NavigationSuiteType = shellNavigationSuiteType(windowSize),
    crashNotice: @Composable () -> Unit = {},
    onLogInAgain: (serverUrl: String) -> Unit = {},
    // Phase 2 (konto lane): Mer → Konton och servrar.
    accountsPage: AccountsPage = RouteAccountsPage,
    onAddAccount: () -> Unit = {},
    // Fas 5 (butik lane): the row "Påminnelse nära butiken" in Mer (off in tests, so Mer's references stay as they were).
    storeReminderInMore: Boolean = false,
    // Fas 5 (rss lane): the row "Inkorg för recept" in Mer (off in tests, so Mer's references stay as they were).
    recipeInboxInMore: Boolean = false,
    // Fas 5 (funktioner lane): Mer → Assistenten. No row and no page unless the caller passes RouteAssistantPage.
    assistantPage: AssistantPage = NoAssistantPage,
    // Fas 4 (push lane): Mer → Synk och lagring → Snabb push.
    fastPushPage: FastPushPage = RouteFastPushPage,
    // Fas 5 (wear lane): Mer → Klockan. No row and no page unless the caller passes RouteWatchPage.
    watchPage: WatchPage = NoWatchPage,
    // Fas 5 (las lane): Mer → Säkerhet → Lås appen. No section and no page unless the caller passes RouteAppLockPage.
    appLockPage: AppLockPage = NoAppLockPage,
    // Mer → Väntande ändringar.
    pendingChangesPage: PendingChangesPage = RoutePendingChangesPage,
    // The row in Mer, "Show changes" on logout and the banner of stopped changes (off in tests, so the references stay).
    pendingChangesInMore: Boolean = false,
) {
    // The demo banner can be put away for this session; the "Demo" chip in the top bar stays.
    var demoBannerDismissed by rememberSaveable { mutableStateOf(false) }
    val showDemoBanner = state.isDemo && !demoBannerDismissed
    val chrome = remember(state.appStatus, showDemoBanner, onConnectTandoor) {
        AppChrome(
            status = state.appStatus,
            showDemoBanner = showDemoBanner,
            onConnectTandoor = onConnectTandoor,
            onDismissDemoBanner = { demoBannerDismissed = true },
        )
    }

    // Full-screen destinations (recipe detail, later cook mode) cover the tab bar on phones.
    val compactWidth = navigationSuiteType == NavigationSuiteType.ShortNavigationBarCompact
    val hideNavigation = navigation.hidesNavigation(compactWidth)
    val suiteState = rememberNavigationSuiteScaffoldState(
        if (hideNavigation) NavigationSuiteScaffoldValue.Hidden else NavigationSuiteScaffoldValue.Visible,
    )
    LaunchedEffect(suiteState, hideNavigation) {
        if (hideNavigation) suiteState.hide() else suiteState.show()
    }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val openOnWeb: (String) -> Unit = { url ->
        // A Custom Tab keeps the user in the app's task (the Tandoor web app for editing, a
        // recipe's source); without a Custom Tabs browser, the default browser. No browser at
        // all must not crash the app.
        runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url)) }
            .onFailure { runCatching { uriHandler.openUri(url) } }
    }

    // B21/B22 (device test 2026-11-14, round 3): the short rail of a phone in landscape and labels
    // that never break inside a word; see ShellNavigationSuite.
    ShellNavigationSuite(
        navigationSuiteType = navigationSuiteType,
        shortRail = shellUsesShortRail(navigationSuiteType, windowSize),
        windowWidth = windowSize.width,
        state = suiteState,
        currentTab = navigation.currentTab,
        onSelectTab = { navigation.selectTab(it) },
        modifier = modifier.testTag(SHELL_TEST_TAG_PREFIX + navigationSuiteType),
    ) {
        // --- Phase 2 (grund lane): the Handla list at the tab root and for a ShoppingListKey. ---
        val shopping: @Composable (Long?, Long?) -> Unit = { listId, supermarketId ->
            features.Shopping(
                listId = listId,
                supermarketId = supermarketId,
                onOpenStoreMode = { navigation.navigate(it, replace = { key -> key is StoreModeKey }) },
                onOpenListChoice = { navigation.navigate(ShoppingListChoiceKey) },
                onOpenHistory = { navigation.navigate(ShoppingHistoryKey) },
                onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) },
                // Fas S (hemma-ui lane, #46): "Packa upp" after shopping.
                onOpenUnpack = { navigation.navigate(UnpackKey) },
                // The shortcut "Ny vara" opens the tab's add panel.
                openAddRequested = listId == null && navigation.addItemRequested,
                onOpenAddHandled = { navigation.onAddItemHandled() },
            )
        }
        // Fas 4 (two recipes at once, plan 8.1): "Laga" while another recipe's timers run opens
        // cook mode with both recipes (feature:cook cookKeyAlongside).
        val startCooking: (Long, Double?) -> Unit = { id, servings ->
            navigation.navigate(cookKeyAlongside(id, servings, state.timers, state.timerSource))
        }
        val week: @Composable (String?) -> Unit = { weekStart ->
            features.Week(
                weekStart = weekStart,
                onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) },
                onPlanMeal = { navigation.navigate(it, replace = { key -> key is PlanMealKey }) },
                onWeekShopping = { navigation.navigate(it, replace = { key -> key is WeekShoppingKey }) },
                onStartCooking = startCooking,
                // Fas 5 (kalender lane): "Matsedeln i kalendern" from the menu.
                onOpenCalendar = { navigation.navigate(MealCalendarKey, replace = { key -> key == MealCalendarKey }) },
            )
        }
        // --- Fas 5 (rss lane, #35): the recipe inbox lives on Recept, its settings under Mer. ---
        // Selecting the tab that is already shown would return it to its first screen: only another tab is selected.
        val openInbox: (Long?) -> Unit = { entryId ->
            if (navigation.currentTab != ShellTab.RECIPES) navigation.selectTab(ShellTab.RECIPES)
            navigation.navigate(RecipeInboxKey(entryId), replace = { it is RecipeInboxKey || it is RecipeImportKey })
        }
        val openInboxSettings: () -> Unit = {
            if (navigation.currentTab != ShellTab.MORE) navigation.selectTab(ShellTab.MORE)
            navigation.navigate(RecipeInboxSettingsKey, replace = { it.isMorePage })
        }
        // --- Fas S (grund lane): Hemma, scanning and drinks, each through its module's one route. ---
        val openKey: (NavKey) -> Unit = { navigation.navigate(it) }
        val openRecipe: (Long) -> Unit = { navigation.navigate(RecipeDetailKey(it)) }
        val pantry: @Composable (PantryDestination) -> Unit = { key ->
            features.Pantry(
                key = key,
                onNavigate = openKey,
                onOpenRecipe = openRecipe,
                onBack = { navigation.goBack() },
                onOpenShoppingList = { navigation.selectTab(ShellTab.SHOPPING) },
                onStartCooking = startCooking,
            )
        }
        val scan: @Composable (ScanDestination) -> Unit = { key ->
            features.Scan(
                key = key,
                onNavigate = openKey,
                onBack = { navigation.goBack() },
                // Fas 4 (textigenkänning av recept): the photographed text opens the import in the scanner's place.
                onRecipeText = { text ->
                    navigation.navigate(
                        RecipeImportKey(sharedText = text, scanned = true),
                        replace = { it is RecipeTextScanKey || it is RecipeImportKey },
                    )
                },
            )
        }
        val drinks: @Composable (DrinkDestination) -> Unit = { key ->
            features.Drinks(
                key = key,
                onNavigate = openKey,
                onOpenRecipe = openRecipe,
                onBack = { navigation.goBack() },
                selectedDrinkId = null,
            )
        }
        val entryProvider = entryProvider<NavKey> {
            entry<PantryKey> { pantry(it) }
            entry<PantryLocationKey> { pantry(it) }
            entry<PantryEntryKey> { pantry(it) }
            entry<UnpackKey> { pantry(it) }
            entry<MakeNowKey> { pantry(it) }
            entry<StaplesKey> { pantry(it) }
            entry<BarcodeScanKey> { scan(it) }
            entry<ReceiptScanKey> { scan(it) }
            entry<FridgeScanKey> { scan(it) }
            entry<RecipeTextScanKey> { scan(it) }
            entry<ScanReviewKey> { scan(it) }
            // Settings → AI is a page of the More list (beside it on wide windows), like the other settings.
            entry<AiSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) { scan(it) }
            // Fas 5 (kalender lane): "Matsedeln i kalendern", beside Mer on wide windows like the settings.
            entry<MealCalendarKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                features.MealCalendar(onBack = { navigation.goBack() })
            }
            // Fas 5 (butik lane): "Påminnelse nära butiken", beside Mer on wide windows like the settings.
            entry<StoreReminderKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                features.StoreReminder(onBack = { navigation.goBack() })
            }
            // Fas 5 (rss lane, #35): "Inkorg för recept" on the Recipes tab and its settings beside Mer.
            entry<RecipeInboxKey> { key ->
                features.RecipeInbox(
                    key = key,
                    // Tap 2: the import review on top of the inbox (back returns to it; an accepted
                    // import opens the editor in the review's place).
                    onOpenImport = { importKey -> navigation.navigate(importKey, replace = { it is RecipeImportKey }) },
                    onOpenSettings = { openInboxSettings() },
                    onBack = { navigation.goBack() },
                )
            }
            entry<RecipeInboxSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                features.RecipeInboxSettings(onBack = { navigation.goBack() }, onOpenInbox = { openInbox(null) })
            }
            // drycker lane: "Drycker" is a list-detail scene of its own on wide windows (a picked drink
            // replaces the open one); a drink is a recipe, shown by the recipe detail.
            entry<DrinksKey>(
                metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { features.EmptyRecipePane() }),
            ) { key ->
                val open = navigation.stackOf(navigation.currentTab).lastOrNull { it is DrinkDetailKey } as? DrinkDetailKey
                features.Drinks(
                    key = key,
                    onNavigate = { next ->
                        // A picked drink replaces the one open beside the list.
                        val replace: (NavKey) -> Boolean = { open -> next is DrinkDetailKey && open is DrinkDetailKey }
                        navigation.navigate(next, replace = replace)
                    },
                    onOpenRecipe = openRecipe,
                    onBack = { navigation.goBack() },
                    selectedDrinkId = open?.recipeId,
                )
            }
            entry<DrinkDetailKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                features.RecipeDetail(
                    recipeId = key.recipeId,
                    onBack = { navigation.goBack() },
                    onOpenRecipe = openRecipe,
                    onOpenOnWeb = openOnWeb,
                    onStartCooking = startCooking,
                    onOpenShoppingList = { navigation.selectTab(ShellTab.SHOPPING) },
                    onPlanMeal = { id -> navigation.navigate(PlanMealKey(date = LocalDate.now().toString(), recipeId = id)) },
                    onNavigate = openKey,
                    // Fas 3 (redigerare lane): a drink is a recipe, so it is edited and deleted the same way.
                    onEdit = { navigation.navigate(RecipeEditorKey(it)) },
                    onDeleted = { navigation.goBack() },
                )
            }
            entry<PairingPickerKey> { drinks(it) }
            entry<CreateDrinkKey> { drinks(it) }
            entry<TodayKey> {
                features.Today(
                    onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) },
                    onOpenRecipes = { navigation.selectTab(ShellTab.RECIPES) },
                    onOpenWeek = { navigation.selectTab(ShellTab.WEEK) },
                    onStartCooking = startCooking,
                    // Phase 2 (books lane): "Visa alla" on the "Vill laga" row.
                    onOpenWantToCook = { navigation.navigate(WantToCookKey) },
                    // Phase 2 (integration lane): the favourites row and tonight's "Handla".
                    onOpenFavorites = { navigation.navigate(FavoritesKey) },
                    onOpenShoppingList = { navigation.selectTab(ShellTab.SHOPPING) },
                    // Fas S (hemma-ui lane): "Kan laga nu" and "Går ut snart" (#23, #28).
                    onOpenMakeNow = { useUpFirst -> navigation.navigate(MakeNowKey(useUpFirst)) },
                    // Fas 5 (kok lane, #41): the kitchen display over Idag.
                    onOpenKitchen = { navigation.navigate(KitchenKey, replace = { it is KitchenKey }) },
                    // Fas 5 (rss lane, #35): "Nytt i inkorgen" opens the inbox (a post's preview) on Recept.
                    onOpenInbox = openInbox,
                )
            }
            entry<RecipesKey>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { features.EmptyRecipePane() })) {
                // The recipe open beside the list (wide windows) is highlighted in it.
                val selected = navigation.stackOf(ShellTab.RECIPES).lastOrNull { it is RecipeDetailKey && it.inListDetail }
                features.Recipes(
                    onOpenRecipe = { id ->
                        navigation.navigate(RecipeDetailKey(id, inListDetail = true), replace = { it is RecipeDetailKey })
                    },
                    selectedRecipeId = (selected as? RecipeDetailKey)?.recipeId,
                    // Fas 3 (redigerare lane): "Nytt recept"; (import lane): "Importera recept".
                    onCreateRecipe = { navigation.navigate(RecipeEditorKey()) },
                    onImportRecipe = { navigation.navigate(RecipeImportKey()) },
                    // Fas 5 (rss lane, #35): "Inkorg för recept".
                    onOpenInbox = { openInbox(null) },
                    // Phase 2 (books lane): the collections row; on wide windows beside the list.
                    onOpenCollection = { collection ->
                        val key = when (collection) {
                            RecipeCollection.FAVORITES -> FavoritesKey
                            RecipeCollection.WANT_TO_COOK -> WantToCookKey
                            RecipeCollection.BOOKS -> BooksKey
                            RecipeCollection.DRINKS -> DrinksKey()
                        }
                        navigation.navigate(key, replace = { it is RecipeDetailKey || it.isBookPage || it.isDrinksPage })
                    },
                )
            }
            entry<RecipeDetailKey>(
                metadata = { key -> if (key.inListDetail) ListDetailSceneStrategy.detailPane() else emptyMap() },
            ) { key ->
                features.RecipeDetail(
                    recipeId = key.recipeId,
                    onBack = { navigation.goBack() },
                    // A sub-recipe opens on top, in the same pane as the recipe that links to it.
                    onOpenRecipe = { navigation.navigate(RecipeDetailKey(it, inListDetail = key.inListDetail)) },
                    onOpenOnWeb = openOnWeb,
                    onStartCooking = startCooking,
                    // Phase 2 (koppling lane): "Visa listan" after "Lägg på inköpslistan".
                    onOpenShoppingList = { navigation.selectTab(ShellTab.SHOPPING) },
                    // fix-ui: "Planera" plans the recipe from today, as "Vill laga" does (the page picks the day).
                    onPlanMeal = { id -> navigation.navigate(PlanMealKey(date = LocalDate.now().toString(), recipeId = id)) },
                    // Fas S (drycker lane): the pairing picker from "Passar med".
                    onNavigate = openKey,
                    // Fas 3 (redigerare lane): the editor over the detail; a deleted recipe closes it.
                    onEdit = { navigation.navigate(RecipeEditorKey(it)) },
                    onDeleted = { navigation.goBack() },
                )
            }
            // Fas 3 (redigerare lane): the editor, full screen over whatever opened it. A new recipe
            // opens its detail in the editor's place; an edit goes back to the detail.
            entry<RecipeEditorKey> { key ->
                features.RecipeEditor(
                    key = key,
                    onSaved = { recipeId, isNew ->
                        if (isNew) {
                            navigation.navigate(RecipeDetailKey(recipeId), replace = { it is RecipeEditorKey })
                        } else {
                            navigation.goBack()
                        }
                    },
                    onBack = { navigation.goBack() },
                )
            }
            // Fas 3 (import lane): the import, full screen; an accepted import opens the editor in its place.
            entry<RecipeImportKey> { key ->
                features.RecipeImport(
                    key = key,
                    onOpenEditor = { draft, sourcePath ->
                        navigation.navigate(
                            RecipeEditorKey(importedDraft = draft, sourcePath = sourcePath),
                            replace = { it is RecipeImportKey },
                        )
                    },
                    onBack = { navigation.goBack() },
                    // Fas 4: "Fota recept" on top of the import; its text comes back as a new import (above).
                    onScanText = { navigation.navigate(RecipeTextScanKey) },
                )
            }
            // --- Phase 1b (kokläge lane): cook mode over the tab it was opened from, and all timers. ---
            entry<CookKey> { key ->
                // fix-ui (0.2.0 review): a timer of this open cook mode turns it to the timer's step;
                // Fas 4: of either of its recipes.
                val pageRequest = navigation.cookPageRequest?.takeIf { it.recipeId in navigation.cookRecipesOf(key) }
                features.Cook(
                    key = key,
                    onClose = { navigation.goBack() },
                    pageRequest = pageRequest,
                    onPageRequestHandled = { pageRequest?.let { navigation.onCookPageRequestHandled(it.recipeId) } },
                    onOpenShoppingList = { navigation.selectTab(ShellTab.SHOPPING) },
                    onRecipesChanged = { navigation.onCookRecipesChanged(key, it) },
                )
            }
            entry<TimersKey> {
                features.Timers(
                    onBack = { navigation.goBack() },
                    onOpenCook = { timer -> navigation.openTimerOf(timer, state.timerSource) },
                    activeSource = state.timerSource,
                )
            }
            // --- Fas 5 (kok lane, plan §8.7 #41): the kitchen display; cook mode opens on top of it. ---
            entry<KitchenKey> {
                features.Kitchen(
                    onClose = { navigation.goBack() },
                    onStartCooking = startCooking,
                    onOpenTimer = { timer -> navigation.openTimerOf(timer, state.timerSource) },
                )
            }
            // --- Phase 2 (grund lane): Handla, Veckan and books; the lanes fill the routes. ---
            entry<WeekKey> { week(null) }
            entry<WeekAgendaKey> { key -> week(key.weekStart) }
            entry<PlanMealKey> { key -> features.PlanMeal(key = key, onDone = { navigation.goBack() }) }
            entry<WeekShoppingKey> { key ->
                features.WeekShopping(
                    key = key,
                    onDone = { navigation.goBack() },
                    onOpenShoppingList = { navigation.selectTab(ShellTab.SHOPPING) },
                )
            }
            entry<ShoppingKey> { shopping(null, null) }
            entry<ShoppingListKey> { key -> shopping(key.listId, key.supermarketId) }
            entry<StoreModeKey> { key -> features.StoreMode(key = key, onClose = { navigation.goBack() }) }
            entry<ShoppingListChoiceKey> {
                features.ShoppingListChoice(
                    onChosen = { listId, supermarketId ->
                        navigation.goBack()
                        if (listId != null || supermarketId != null) {
                            navigation.navigate(ShoppingListKey(listId, supermarketId), replace = { it is ShoppingListKey })
                        }
                    },
                    onDismiss = { navigation.goBack() },
                    // Fas 5 (butik lane): the reminder near the store, opened over the chooser.
                    onOpenStoreReminder = { navigation.navigate(StoreReminderKey, replace = { it == StoreReminderKey }) },
                )
            }
            entry<ShoppingHistoryKey> { features.ShoppingHistory(onBack = { navigation.goBack() }) }
            // Phase 2 (books lane): the books are a list-detail scene of their own on wide windows
            // (Stitch receptbok_master_detail_surfplatta): a picked book replaces the open one.
            entry<BooksKey>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { BookPanePlaceholder() })) {
                val open = navigation.stackOf(navigation.currentTab).lastOrNull { it.isBookPage }
                val replaceOpen: (NavKey) -> Boolean = { key -> key.isBookPage || key is RecipeDetailKey }
                features.Books(
                    onOpenBook = { navigation.navigate(BookDetailKey(it), replace = replaceOpen) },
                    onOpenFavorites = { navigation.navigate(FavoritesKey, replace = replaceOpen) },
                    onOpenWantToCook = { navigation.navigate(WantToCookKey, replace = replaceOpen) },
                    onBack = { navigation.goBack() },
                    selectedBookId = when (open) {
                        is BookDetailKey -> open.bookId
                        FavoritesKey -> FAVORITES_SELECTION
                        WantToCookKey -> WANT_TO_COOK_SELECTION
                        else -> null
                    },
                )
            }
            // Beside its list on wide windows the book needs no back arrow of its own (the list has one).
            val bookBack: (NavKey) -> (() -> Unit)? = { key ->
                val stack = navigation.stackOf(navigation.currentTab)
                val below = stack.getOrNull(stack.lastIndexOf(key) - 1)
                val besideList = !compactWidth && (below == BooksKey || below == RecipesKey)
                if (besideList) null else ({ navigation.goBack() })
            }
            entry<BookDetailKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                features.BookDetail(
                    bookId = key.bookId,
                    onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) },
                    onBack = bookBack(key),
                )
            }
            entry<FavoritesKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                features.Favorites(onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) }, onBack = bookBack(FavoritesKey))
            }
            entry<WantToCookKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                features.WantToCook(
                    onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) },
                    // The plan-meal sheet for today; the sheet lets the user pick the day.
                    onPlanMeal = { id -> navigation.navigate(PlanMealKey(date = LocalDate.now().toString(), recipeId = id)) },
                    onBack = bookBack(WantToCookKey),
                )
            }
            // More is the list pane of a list-detail scene (Phase 1b, design
            // mer_inst_llningar_surfplatta): on medium/expanded windows its pages open beside it.
            entry<MoreKey>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { SettingsPanePlaceholder() })) {
                MoreScreen(
                    state = state,
                    actions = actions,
                    language = language,
                    // A page picked in the list replaces the open one (and whatever was opened from it).
                    onOpenPage = { page -> navigation.navigate(page, replace = { it.isMorePage }) },
                    onConnectTandoor = onConnectTandoor,
                    // Fas 5 (kok lane, #41): Mer → Köksskärm, full screen over the More tab.
                    onOpenKitchen = { navigation.navigate(KitchenKey, replace = { it is KitchenKey }) },
                    selectedPage = navigation.stackOf(ShellTab.MORE).getOrNull(1),
                    storeReminderInMore = storeReminderInMore,
                    recipeInboxInMore = recipeInboxInMore,
                    // Fas 5 (funktioner lane, plan §8.7): Mer → Assistenten.
                    assistantRow = { selected ->
                        assistantPage.MoreRow(
                            selected = selected,
                            onOpen = { navigation.navigate(AssistantSettingsKey, replace = { it.isMorePage }) },
                        )
                    },
                    crashNotice = crashNotice,
                    // Fas 5 (wear lane, plan §7 #33): Mer → Klockan, only with a watch or a pairing.
                    watchRow = { selected ->
                        watchPage.MoreRow(selected = selected, onOpen = { navigation.navigate(WatchKey, replace = { it.isMorePage }) })
                    },
                    // Fas 5 (las lane, plan §5.5): Mer → Säkerhet → Lås appen.
                    appLockSection = { selected ->
                        appLockPage.MoreSection(
                            selected = selected,
                            onOpen = { navigation.navigate(AppLockKey, replace = { it.isMorePage }) },
                        )
                    },
                    pendingChangesInMore = pendingChangesInMore,
                )
            }
            // Mer → Väntande ändringar; a conflict is solved at its recipe or in Veckan.
            entry<PendingChangesKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                pendingChangesPage.PendingChanges(
                    onNavigateBack = { navigation.goBack() },
                    onOpenRecipe = { navigation.navigate(RecipeDetailKey(it)) },
                    onOpenWeek = { navigation.selectTab(ShellTab.WEEK) },
                )
            }
            // --- Phase 1b (inställningar lane): the settings sub-screens. ---
            entry<SyncSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                settingsPages.Sync(
                    onNavigateBack = { navigation.goBack() },
                    onOpenFastPush = { navigation.navigate(FastPushSettingsKey) },
                )
            }
            // Fas 5 (wear lane): Mer → Klockan.
            entry<WatchKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                watchPage.Watch(onNavigateBack = { navigation.goBack() })
            }
            // Fas 5 (las lane): Mer → Lås appen.
            entry<AppLockKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                appLockPage.AppLock(onNavigateBack = { navigation.goBack() })
            }
            // Fas 5 (funktioner lane): Mer → Assistenten.
            entry<AssistantSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                assistantPage.Assistant(onNavigateBack = { navigation.goBack() })
            }
            // Fas 4 (push lane): the optional fast push, opened from the sync page.
            entry<FastPushSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                fastPushPage.FastPush(
                    onNavigateBack = { navigation.goBack() },
                    onOpenPermissions = { navigation.navigate(PermissionsKey) },
                )
            }
            entry<AppearanceSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                settingsPages.Appearance(onNavigateBack = { navigation.goBack() })
            }
            entry<CookingSettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                settingsPages.Cooking(
                    onNavigateBack = { navigation.goBack() },
                    onOpenPermissions = { navigation.navigate(PermissionsKey) },
                    onOpenAppearance = { navigation.navigate(AppearanceSettingsKey) },
                )
            }
            entry<PermissionsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                settingsPages.Permissions(onNavigateBack = { navigation.goBack() })
            }
            entry<DiagnosticsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                settingsPages.Diagnostics(onNavigateBack = { navigation.goBack() })
            }
            entry<LanguageKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                LanguageScreen(
                    language = language,
                    onLanguageSelected = onLanguageSelected,
                    onNavigateBack = { navigation.goBack() },
                )
            }
            entry<AboutKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                AboutScreen(
                    version = state.appVersion,
                    onOpenLicenses = { navigation.navigate(LicensesKey) },
                    onNavigateBack = { navigation.goBack() },
                )
            }
            entry<LicensesKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                LicensesScreen(
                    onOpenLicense = { navigation.navigate(LicenseTextKey(it)) },
                    onNavigateBack = { navigation.goBack() },
                )
            }
            entry<LicenseTextKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                LicenseTextScreen(license = key.license, onNavigateBack = { navigation.goBack() })
            }
            // --- Phase 2 (konto lane): the stored accounts, beside the More list on wide windows. ---
            entry<AccountsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                accountsPage.Accounts(
                    onNavigateBack = { navigation.goBack() },
                    onAddAccount = onAddAccount,
                    onConnectTandoor = onConnectTandoor,
                )
            }
            // --- Phase 1 (idag-ui lane): what safe mode means (feature #2), from the banner. ---
            entry<SafeModeInfoKey> {
                val notice = state.serverNotice as? ServerNotice.SafeMode
                SafeModeInfoScreen(
                    version = notice?.version,
                    compatibility = notice?.compatibility ?: ServerCompatibility.UNTESTED_NEWER,
                    onBack = { navigation.goBack() },
                    onOpenReleases = { openOnWeb(TANDEM_RELEASES_URL) },
                    // Utkorg (underhåll 2026-12): "Send anyway" for this account and version.
                    sendAnyway = notice?.sendAnyway ?: SendAnywayState.UNAVAILABLE,
                    onSendAnywayChange = actions::setSendAnyway,
                )
            }
        }
        val listDetail = rememberListDetailSceneStrategy<NavKey>(backNavigationBehavior = BackNavigationBehavior.PopLatest)
        // Fas S (drycker lane): the drink suggestion under tonight's meal and Veckan's meals.
        val drinkSuggestion = remember(features, navigation) { features.drinkSuggestion { navigation.navigate(RecipeDetailKey(it)) } }
        CompositionLocalProvider(LocalAppChrome provides chrome, LocalDrinkSuggestion provides drinkSuggestion) {
            // Phase 1 (idag-ui lane): the server status (safe mode banner, too old) around the tabs.
            ServerStatusFrame(
                state = state,
                navigation = navigation,
                onOpenSafeModeInfo = { navigation.navigate(SafeModeInfoKey) },
                onCheckAgain = actions::refreshServerInfo,
                onLogInAgain = { (state.mode as? ShellMode.Connected)?.let { onLogInAgain(it.account.serverUrl) } },
                onDismissServerUpdate = actions::dismissServerUpdate,
                onRetrySync = actions::retrySync,
                // Väntande ändringar: "Visa" on the banner opens the page on the More tab.
                onOpenPendingChanges = if (pendingChangesInMore) {
                    {
                        if (navigation.currentTab != ShellTab.MORE) navigation.selectTab(ShellTab.MORE)
                        navigation.navigate(PendingChangesKey, replace = { it.isMorePage })
                    }
                } else {
                    null
                },
            ) {
                // Phase 1b (inställningar lane): the timer bar on every tab while timers run; not in
                // cook mode or the timer list, which show the timers themselves.
                val current = navigation.currentKey
                TimerHudFrame(
                    timers = state.timers,
                    visible = current !is TimersKey && (current as? FullScreenDestination)?.hidesNavigationOnAllWidths != true,
                    onOpenTimer = { timer -> navigation.openTimerOf(timer, state.timerSource) },
                    onOpenAll = { navigation.navigate(TimersKey, replace = { it is TimersKey }) },
                    onStop = actions::stopTimer,
                ) {
                    ShellNavDisplay(navigation = navigation, entryProvider = entryProvider, sceneStrategy = listDetail)
                }
            }
        }
    }
}

/**
 * Shows [navigation]'s visible entries (Today's stack, then the current tab's stack on top).
 *
 * Every tab's stack is decorated on its own and stays decorated while the shell is shown, also
 * when the tab is hidden (the Navigation 3 "multiple back stacks" pattern). A hidden tab's
 * entries are therefore still "in the back stack" for their decorators: their saved UI state
 * (scroll position, an open dialog, later a search query) is kept until the entry is really popped
 * from its own tab, instead of being thrown away on every tab switch.
 */
@Composable
internal fun ShellNavDisplay(
    navigation: ShellNavigationState,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
    sceneStrategy: SceneStrategy<NavKey> = SinglePaneSceneStrategy(),
) {
    val entriesByTab: Map<ShellTab, List<NavEntry<NavKey>>> = ShellTab.entries.associateWith { tab ->
        key(tab) {
            // Saved UI state and a ViewModelStore per entry, per tab: a screen's ViewModel
            // (hiltViewModel()) lives while its entry is on its tab's stack, also while the tab
            // is hidden, and is cleared when the entry is popped.
            val decorators: List<NavEntryDecorator<NavKey>> = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            )
            rememberDecoratedNavEntries(navigation.stackOf(tab), decorators, entryProvider)
        }
    }
    val today = entriesByTab.getValue(ShellTab.TODAY)
    val entries = if (navigation.currentTab == ShellTab.TODAY) {
        today
    } else {
        today + entriesByTab.getValue(navigation.currentTab)
    }
    NavDisplay(
        entries = entries,
        modifier = modifier,
        sceneStrategies = listOf(sceneStrategy),
        // Calm cross-fades: tabs are siblings, not a forward/backward journey.
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        popTransitionSpec = { fadeIn() togetherWith fadeOut() },
        onBack = { navigation.goBack() },
    )
}

/** Fas S (drycker lane): "Drycker" and a drink beside it, replaced like the books when another collection opens. */
private val NavKey.isDrinksPage: Boolean
    get() = this is DrinksKey || this is DrinkDetailKey
