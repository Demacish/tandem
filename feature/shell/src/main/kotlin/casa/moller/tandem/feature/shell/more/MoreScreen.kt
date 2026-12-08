package casa.moller.tandem.feature.shell.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import casa.moller.tandem.core.designsystem.component.StatusChip
import casa.moller.tandem.core.designsystem.component.TandemButtonSize
import casa.moller.tandem.core.designsystem.component.TandemPrimaryButton
import casa.moller.tandem.core.designsystem.component.TandemSecondaryButton
import casa.moller.tandem.core.designsystem.component.TandemTextButton
import casa.moller.tandem.core.designsystem.component.TandemTone
import casa.moller.tandem.core.designsystem.icon.CollectionsBookmark
import casa.moller.tandem.core.designsystem.icon.Countertops
import casa.moller.tandem.core.designsystem.icon.Inbox
import casa.moller.tandem.core.designsystem.icon.NotificationsActive
import casa.moller.tandem.core.designsystem.icon.Restaurant
import casa.moller.tandem.core.designsystem.icon.Share
import casa.moller.tandem.core.designsystem.icon.Sync
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.model.account.SpaceRole
import casa.moller.tandem.core.model.account.TokenOrigin
import casa.moller.tandem.core.model.server.ServerCompatibility
import casa.moller.tandem.core.model.server.ServerFeature
import casa.moller.tandem.core.model.timer.TimerMode
import casa.moller.tandem.core.ui.AppStatus
import casa.moller.tandem.core.ui.AppStatusChip
import casa.moller.tandem.core.ui.DemoBanner
import casa.moller.tandem.core.ui.household.HouseholdMissingCard
import casa.moller.tandem.core.ui.language.AppLanguage
import casa.moller.tandem.core.ui.layout.LabelRow
import casa.moller.tandem.core.ui.toErrorText
import casa.moller.tandem.feature.mealplan.R as MealPlanR
import casa.moller.tandem.feature.mealplan.navigation.MealCalendarKey
import casa.moller.tandem.feature.pantry.navigation.PantryKey
import casa.moller.tandem.feature.recipes.R as RecipesR
import casa.moller.tandem.feature.recipes.navigation.BooksKey
import casa.moller.tandem.feature.recipes.navigation.RecipeInboxSettingsKey
import casa.moller.tandem.feature.scan.navigation.AiSettingsKey
import casa.moller.tandem.feature.shell.AccountSummary
import casa.moller.tandem.feature.shell.R
import casa.moller.tandem.feature.shell.SettingsSummary
import casa.moller.tandem.feature.shell.ShellActions
import casa.moller.tandem.feature.shell.ShellMode
import casa.moller.tandem.feature.shell.ShellUiState
import casa.moller.tandem.feature.shell.accounts.roleLabel
import casa.moller.tandem.feature.shell.navigation.AboutKey
import casa.moller.tandem.feature.shell.navigation.AccountsKey
import casa.moller.tandem.feature.shell.navigation.AppLockKey
import casa.moller.tandem.feature.shell.navigation.AppearanceSettingsKey
import casa.moller.tandem.feature.shell.navigation.AssistantSettingsKey
import casa.moller.tandem.feature.shell.navigation.CookingSettingsKey
import casa.moller.tandem.feature.shell.navigation.DiagnosticsKey
import casa.moller.tandem.feature.shell.navigation.LanguageKey
import casa.moller.tandem.feature.shell.navigation.PendingChangesKey
import casa.moller.tandem.feature.shell.navigation.PermissionsKey
import casa.moller.tandem.feature.shell.navigation.SyncSettingsKey
import casa.moller.tandem.feature.shell.navigation.WatchKey
import casa.moller.tandem.feature.shell.settings.label
import casa.moller.tandem.feature.shell.ui.GroupDivider
import casa.moller.tandem.feature.shell.ui.SectionHeader
import casa.moller.tandem.feature.shell.ui.SettingsGroup
import casa.moller.tandem.feature.shell.ui.SettingsRow
import casa.moller.tandem.feature.shell.ui.ShellScreenScaffold
import casa.moller.tandem.feature.shopping.R as ShoppingR
import casa.moller.tandem.feature.shopping.navigation.StoreReminderKey

/**
 * "Mer" (plan 6.2 "Inställningar", design mer_inst_llningar with the corrections in
 * docs/design/README.md): the account with server address, space and the Tandoor version (checked
 * again by pull-to-refresh), the settings sub-screens with a short summary each (Phase 1b: sync
 * and storage, appearance, cook mode and timers, permissions, language), diagnostics, About and
 * logout. [onOpenPage] opens a sub-screen's key; on wide windows the shell shows it beside this
 * list (design mer_inst_llningar_surfplatta) and [selectedPage] is highlighted.
 *
 * In demo mode the account card is replaced by the demo banner, and "Reset demo data" puts the
 * sample recipes back. [crashNotice] (the app's "Tandem crashed last time" card, plan 4.2 p7)
 * comes first when there is a crash log.
 */
@Composable
internal fun MoreScreen(
    state: ShellUiState,
    actions: ShellActions,
    language: AppLanguage,
    onOpenPage: (NavKey) -> Unit,
    onConnectTandoor: () -> Unit,
    modifier: Modifier = Modifier,
    selectedPage: NavKey? = null,
    // Fas 5 (butik lane): Inställningar → Påminnelse nära butiken (TandemShell passes true).
    storeReminderInMore: Boolean = false,
    // Fas 5 (rss lane): Inställningar → Inkorg för recept (TandemShell passes true).
    recipeInboxInMore: Boolean = false,
    // Fas 5 (funktioner lane): Mer → Assistenten (the row draws itself and its divider; TandemShell passes it).
    assistantRow: @Composable (selected: Boolean) -> Unit = {},
    crashNotice: @Composable () -> Unit = {},
    onOpenKitchen: (() -> Unit)? = null,
    // Fas 5 (wear lane): Mer → Klockan (the row draws itself only with a watch or a pairing).
    watchRow: @Composable (selected: Boolean) -> Unit = {},
    // Fas 5 (las lane): Mer → Säkerhet → Lås appen (the section draws itself; TandemShell passes it).
    appLockSection: @Composable (selected: Boolean) -> Unit = {},
    // Mer → Väntande ändringar, and "Visa ändringar" in the logout dialog (TandemShell passes true).
    pendingChangesInMore: Boolean = false,
) {
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    val spacing = TandemTheme.spacing
    val connected = state.mode as? ShellMode.Connected

    ShellScreenScaffold(title = stringResource(R.string.shell_tab_more), state = state, modifier = modifier) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = actions::refreshServerInfo,
            modifier = Modifier.fillMaxSize().padding(padding),
            enabled = connected != null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = TandemTheme.sizes.maxReadingWidth)
                        .fillMaxWidth()
                        .padding(bottom = spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(spacing.lg),
                ) {
                    crashNotice()
                    when (val mode = state.mode) {
                        is ShellMode.Connected -> AccountCard(
                            account = mode.account,
                            state = state,
                            onCheckAgain = actions::refreshServerInfo,
                        )

                        ShellMode.Demo -> DemoBanner(onConnect = onConnectTandoor)

                        ShellMode.Unavailable -> Unit
                    }

                    // Phase 2 (konto lane): Mer → Konton och servrar (also in demo mode with stored accounts).
                    if (connected != null || state.storedAccounts > 0) {
                        SettingsGroup {
                            SettingsRow(
                                icon = TandemIcons.Dns,
                                title = stringResource(R.string.accounts_more_row),
                                supporting = state.storedAccounts.takeIf { it > 0 }?.let { count ->
                                    pluralStringResource(R.plurals.accounts_more_row_count, count, count)
                                },
                                onClick = { onOpenPage(AccountsKey) },
                                selected = selectedPage == AccountsKey,
                            )
                        }
                    }

                    // Mer → Väntande ändringar: what waits to be sent, with a count while anything does.
                    if (connected != null && pendingChangesInMore) {
                        SettingsGroup {
                            PendingChangesRow(state = state, selected = selectedPage == PendingChangesKey) {
                                onOpenPage(PendingChangesKey)
                            }
                        }
                    }

                    // Fas S (hemma-ui lane, plan §6.1, §8.8): Mer → Hemma first, before the books.
                    SettingsGroup {
                        SettingsRow(
                            icon = TandemIcons.Home,
                            title = stringResource(R.string.shell_more_pantry),
                            supporting = stringResource(R.string.shell_more_pantry_supporting),
                            onClick = { onOpenPage(PantryKey) },
                            selected = selectedPage == PantryKey,
                        )
                    }

                    // Fas 5 (kok lane, plan §8.7 #41): Mer → Köksskärm (full screen, not a page beside the list).
                    if (onOpenKitchen != null) {
                        SettingsGroup {
                            SettingsRow(
                                icon = TandemIcons.Countertops,
                                title = stringResource(R.string.shell_more_kitchen),
                                supporting = stringResource(R.string.shell_more_kitchen_supporting),
                                onClick = onOpenKitchen,
                            )
                        }
                    }

                    // Fas 5 (wear lane, plan §7 #33): Mer → Klockan.
                    watchRow(selectedPage == WatchKey)

                    // Phase 2 (books lane): Mer → Receptböcker (plan 6.1 "Mer: Böcker").
                    SettingsGroup {
                        SettingsRow(
                            icon = TandemIcons.CollectionsBookmark,
                            title = stringResource(R.string.shell_more_books),
                            supporting = stringResource(R.string.shell_more_books_supporting),
                            onClick = { onOpenPage(BooksKey) },
                            selected = selectedPage == BooksKey,
                        )
                    }

                    // Phase 1b (inställningar lane): the settings sub-screens (plan 6.2 "Inställningar").
                    SectionHeader(stringResource(R.string.settings_section))
                    SettingsGroup {
                        SettingsRow(
                            icon = TandemIcons.Sync,
                            title = stringResource(R.string.settings_sync),
                            supporting = syncSummary(state.settings),
                            onClick = { onOpenPage(SyncSettingsKey) },
                            selected = selectedPage == SyncSettingsKey,
                        )
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.DarkMode,
                            title = stringResource(R.string.settings_appearance),
                            supporting = stringResource(
                                if (state.settings.dynamicColor) {
                                    R.string.settings_appearance_summary_dynamic
                                } else {
                                    R.string.settings_appearance_summary_brand
                                },
                                stringResource(state.themeMode.label()),
                            ),
                            onClick = { onOpenPage(AppearanceSettingsKey) },
                            selected = selectedPage == AppearanceSettingsKey,
                        )
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.Restaurant,
                            title = stringResource(R.string.settings_cooking),
                            supporting = stringResource(
                                when (state.settings.timerMode) {
                                    TimerMode.IN_APP -> R.string.settings_cooking_summary_in_app
                                    TimerMode.CLOCK_APP -> R.string.settings_cooking_summary_clock_app
                                },
                            ),
                            onClick = { onOpenPage(CookingSettingsKey) },
                            selected = selectedPage == CookingSettingsKey,
                        )
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.Shield,
                            title = stringResource(R.string.settings_permissions),
                            supporting = stringResource(
                                if (state.settings.timersNeedAttention) {
                                    R.string.settings_permissions_summary_attention
                                } else {
                                    R.string.settings_permissions_summary_ok
                                },
                            ),
                            onClick = { onOpenPage(PermissionsKey) },
                            selected = selectedPage == PermissionsKey,
                        )
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.Language,
                            title = stringResource(R.string.shell_language),
                            supporting = languageLabel(language),
                            onClick = { onOpenPage(LanguageKey) },
                            selected = selectedPage == LanguageKey,
                        )
                        // Fas S (ai-foto lane, B22): Settings → AI (experimental), feature:scan's page.
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.Key,
                            title = stringResource(R.string.shell_more_ai),
                            supporting = stringResource(R.string.shell_more_ai_supporting),
                            onClick = { onOpenPage(AiSettingsKey) },
                            selected = selectedPage == AiSettingsKey,
                        )
                        // Fas 5 (kalender lane, plan §7 #36): feature:mealplan's "Matsedeln i kalendern".
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.CalendarMonth,
                            title = stringResource(MealPlanR.string.calendar_menu),
                            supporting = stringResource(MealPlanR.string.calendar_more_supporting),
                            onClick = { onOpenPage(MealCalendarKey) },
                            selected = selectedPage == MealCalendarKey,
                        )
                        // Fas 5 (butik lane, plan §7 #34): feature:shopping's "Påminnelse nära butiken".
                        if (storeReminderInMore) {
                            GroupDivider()
                            SettingsRow(
                                icon = TandemIcons.NotificationsActive,
                                title = stringResource(ShoppingR.string.store_reminder_title),
                                supporting = stringResource(ShoppingR.string.store_reminder_more_supporting),
                                onClick = { onOpenPage(StoreReminderKey) },
                                selected = selectedPage == StoreReminderKey,
                            )
                        }
                        // Fas 5 (rss lane, plan §7 #35): feature:recipes' "Inkorg för recept" (off by default).
                        if (recipeInboxInMore) {
                            GroupDivider()
                            SettingsRow(
                                icon = TandemIcons.Inbox,
                                title = stringResource(RecipesR.string.inbox_title),
                                supporting = stringResource(RecipesR.string.inbox_more_supporting),
                                onClick = { onOpenPage(RecipeInboxSettingsKey) },
                                selected = selectedPage == RecipeInboxSettingsKey,
                            )
                        }
                        // Fas 5 (funktioner lane, plan §8.7): Mer → Assistenten (App Functions, off by default).
                        assistantRow(selectedPage == AssistantSettingsKey)
                    }

                    // Fas 5 (las lane, plan §5.5): Mer → Säkerhet → Lås appen.
                    appLockSection(selectedPage == AppLockKey)

                    if (state.isDemo) {
                        SectionHeader(stringResource(R.string.shell_more_section_demo))
                        SettingsGroup {
                            SettingsRow(
                                icon = TandemIcons.Refresh,
                                title = stringResource(R.string.shell_reset_demo_data),
                                supporting = stringResource(R.string.shell_reset_demo_data_body),
                                onClick = actions::resetDemoData,
                            )
                        }
                    }

                    SectionHeader(stringResource(R.string.settings_section_about))
                    SettingsGroup {
                        SettingsRow(
                            icon = TandemIcons.Science,
                            title = stringResource(R.string.settings_diagnostics),
                            supporting = stringResource(R.string.settings_diagnostics_summary),
                            onClick = { onOpenPage(DiagnosticsKey) },
                            selected = selectedPage == DiagnosticsKey,
                        )
                        GroupDivider()
                        SettingsRow(
                            icon = TandemIcons.Info,
                            title = stringResource(R.string.shell_about),
                            supporting = stringResource(R.string.shell_about_version, state.appVersion.name),
                            onClick = { onOpenPage(AboutKey) },
                            selected = selectedPage == AboutKey,
                        )
                    }

                    if (connected != null) {
                        TandemSecondaryButton(
                            text = stringResource(R.string.shell_log_out_of, connected.account.serverAddress),
                            onClick = { confirmLogout = true },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.loggingOut,
                            leadingIcon = TandemIcons.Logout,
                        )
                    }
                }
            }
        }
    }

    if (confirmLogout && connected != null) {
        LogoutDialog(
            tokenOrigin = connected.account.tokenOrigin,
            pendingChanges = state.pendingChanges,
            canSendNow = !state.syncOffline && !state.loginExpired && (!state.isSafeMode || state.sendsAnyway),
            onSendFirst = actions::retrySync,
            onExport = actions::exportPendingChanges,
            onShowChanges = if (pendingChangesInMore) {
                {
                    confirmLogout = false
                    onOpenPage(PendingChangesKey)
                }
            } else {
                null
            },
            onConfirm = { revoke ->
                confirmLogout = false
                actions.logout(revoke)
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

/** Account, server and the server's Tandoor version (Fas 0 "Klart när" #3). */
@Composable
private fun AccountCard(account: AccountSummary, state: ShellUiState, onCheckAgain: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = TandemTheme.spacing
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(name = account.displayName)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.shell_account_signed_in_as, account.username),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DetailLine(icon = TandemIcons.Dns, label = stringResource(R.string.shell_account_server), value = account.serverUrl)
            account.spaceName?.let {
                DetailLine(icon = TandemIcons.Home, label = stringResource(R.string.shell_account_space), value = it)
            }
            // Phase 2 (konto lane): the household (plan 8.6) and the role; a guest is shown clearly (#42).
            state.household?.let {
                DetailLine(icon = TandemIcons.HomeFilled, label = stringResource(R.string.accounts_household), value = it)
            }
            // 0.3.0 review (fix-data, plan 6.2 "kontroll av hushåll", 8.6).
            if (state.householdMissing) HouseholdMissingCard()
            if (state.role == SpaceRole.GUEST) {
                StatusChip(label = stringResource(R.string.accounts_role_guest), icon = TandemIcons.Lock, tone = TandemTone.Warning)
            } else {
                roleLabel(state.role)?.let {
                    DetailLine(icon = TandemIcons.Shield, label = stringResource(R.string.accounts_role), value = it)
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = account.serverVersion?.let { stringResource(R.string.shell_account_version, it) }
                        ?: stringResource(R.string.shell_account_version_unknown),
                    style = MaterialTheme.typography.titleMedium,
                )
                CompatibilityChip(account.compatibility)
            }
            if (state.serverFeatures.isNotEmpty()) {
                ServerFeatures(features = state.serverFeatures)
            }
            if (account.compatibility.isSafeMode) {
                val note = if (account.sendsAnyway) R.string.shell_safe_mode_note_sending else R.string.shell_safe_mode_note
                Text(
                    text = stringResource(note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val error = state.refreshError
            when {
                state.refreshing -> Text(
                    text = stringResource(R.string.shell_account_checking),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                error != null -> Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val text = error.toErrorText()
                    Icon(text.icon, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    // B22 sweep: "Check again" moves under the error when both do not fit on one line.
                    LabelRow(
                        modifier = Modifier.weight(1f),
                        gap = spacing.sm,
                        stackedGap = 0.dp,
                        label = {
                            Text(
                                text = stringResource(R.string.shell_account_check_failed, text.title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        trailing = {
                            TandemTextButton(
                                text = stringResource(R.string.shell_account_check_again),
                                onClick = onCheckAgain,
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * What Tandem found on the server (plan 3.6 capability map, §6.2 "Konto/server" kapabiliteter):
 * the optional features in plain words, so a missing one (e.g. AI import switched off in the
 * space) explains a hidden button. Never the API's own names.
 */
@Composable
private fun ServerFeatures(features: Set<ServerFeature>) {
    val names = ServerFeature.entries.filter { it in features }.map { stringResource(it.label()) }
    DetailLine(
        icon = TandemIcons.CheckCircle,
        label = stringResource(R.string.shell_account_features),
        value = names.joinToString(", "),
        maxLines = Int.MAX_VALUE,
    )
}

/** A server feature in the user's words. */
internal fun ServerFeature.label(): Int = when (this) {
    ServerFeature.RECIPE_INDEX -> R.string.shell_feature_recipe_index
    ServerFeature.VIEW_LOG -> R.string.shell_feature_view_log
    ServerFeature.COOK_LOG -> R.string.shell_feature_cook_log
    ServerFeature.SHARE_LINK -> R.string.shell_feature_share_link
    ServerFeature.HOUSEHOLDS -> R.string.shell_feature_households
    ServerFeature.AI_IMPORT -> R.string.shell_feature_ai_import
    ServerFeature.AUTO_PLAN -> R.string.shell_feature_auto_plan
    ServerFeature.ICAL -> R.string.shell_feature_ical
    ServerFeature.INVENTORY -> R.string.shell_feature_inventory
}

/** First letter of the name on a tomato circle; decorative (the name is next to it). */
@Composable
internal fun Avatar(name: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().take(1).uppercase(),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/**
 * Label and value with an icon, read as one TalkBack item. [mergeDescendants] false (Phase 2, konto
 * lane): the line is part of a larger item that is read as one (an account in the switcher).
 */
@Composable
internal fun DetailLine(icon: ImageVector, label: String, value: String, maxLines: Int = 2, mergeDescendants: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (mergeDescendants) Modifier.semantics(mergeDescendants = true) {} else Modifier),
        horizontalArrangement = Arrangement.spacedBy(TandemTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = value, style = MaterialTheme.typography.bodyLarge, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun CompatibilityChip(compatibility: ServerCompatibility) {
    when (compatibility) {
        ServerCompatibility.SUPPORTED -> StatusChip(
            label = stringResource(R.string.shell_compat_supported),
            contentDescription = stringResource(R.string.shell_compat_supported_description),
            icon = TandemIcons.CheckCircle,
            tone = TandemTone.Success,
        )

        ServerCompatibility.UNTESTED_NEWER,
        ServerCompatibility.UNTESTED_OLDER,
        ServerCompatibility.UNRECOGNIZED,
        -> AppStatusChip(AppStatus.SafeMode)

        ServerCompatibility.TOO_OLD -> StatusChip(
            label = stringResource(R.string.shell_compat_too_old),
            contentDescription = stringResource(R.string.shell_compat_too_old_description),
            icon = TandemIcons.Error,
            tone = TandemTone.Error,
        )
    }
}

/** "Every 15 minutes", with "all recipes offline" when they are all kept on the phone. */
@Composable
private fun syncSummary(settings: SettingsSummary): String {
    val interval = stringResource(settings.syncInterval.label())
    return if (settings.downloadAllRecipes) {
        stringResource(R.string.settings_sync_summary, interval, stringResource(R.string.settings_sync_summary_all_offline))
    } else {
        interval
    }
}

/** "Väntande ändringar" with "3 ändringar väntar, 1 behöver åtgärd" and a count badge while anything waits. */
@Composable
private fun PendingChangesRow(state: ShellUiState, selected: Boolean, onClick: () -> Unit) {
    val pending = state.pendingChanges
    val stopped = state.stoppedChanges
    SettingsRow(
        icon = TandemIcons.Schedule,
        title = stringResource(R.string.pending_title),
        supporting = when {
            pending == 0 -> stringResource(R.string.pending_more_none)
            stopped > 0 -> pluralStringResource(R.plurals.pending_more_attention, pending, pending, stopped)
            else -> pluralStringResource(R.plurals.pending_more_waiting, pending, pending)
        },
        onClick = onClick,
        selected = selected,
        badge = pending.takeIf { it > 0 }?.toString(),
    )
}

@Composable
internal fun languageLabel(language: AppLanguage): String = stringResource(
    when (language) {
        AppLanguage.SYSTEM -> R.string.shell_language_system
        AppLanguage.ENGLISH -> R.string.shell_language_name_en
        AppLanguage.SWEDISH -> R.string.shell_language_name_sv
    },
)

/**
 * "Log out?" (plan 4.2 step 4). With [pendingChanges] waiting in the outbox (cook log entries with
 * their rating and comment, "recently viewed") it says how many and that logging out deletes them
 * (fix-ui, 0.2.0 review), and offers "Send first" while a sync could send them ([canSendNow]); the
 * dialog stays open and the count goes down as they are sent. Logging out stays possible ("Log out
 * anyway"); "Show changes" opens Mer → Väntande ändringar.
 */
@Composable
private fun LogoutDialog(
    tokenOrigin: TokenOrigin,
    pendingChanges: Int,
    canSendNow: Boolean,
    onSendFirst: () -> Unit,
    onExport: () -> Unit,
    onShowChanges: (() -> Unit)?,
    onConfirm: (revokeToken: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // A token Tandem created: revoked by default (plan 4.2 step 4), only this device's token.
    // A pasted token belongs to the user and may be in use elsewhere: the app never deletes it,
    // so there is no checkbox, only a note.
    val canRevoke = tokenOrigin == TokenOrigin.CREATED
    var revoke by rememberSaveable { mutableStateOf(true) }
    val spacing = TandemTheme.spacing
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(TandemIcons.Logout, contentDescription = null) },
        title = { Text(stringResource(R.string.shell_logout_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                if (pendingChanges > 0) {
                    PendingChangesWarning(
                        count = pendingChanges,
                        canSendNow = canSendNow,
                        onSendFirst = onSendFirst,
                        onExport = onExport,
                        onShowChanges = onShowChanges,
                    )
                    Text(stringResource(R.string.shell_logout_body_pending))
                } else {
                    Text(stringResource(R.string.shell_logout_body))
                }
                if (canRevoke) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TandemTheme.sizes.minTouchTarget)
                            .toggleable(value = revoke, role = Role.Checkbox, onValueChange = { revoke = it }),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Checkbox(checked = revoke, onCheckedChange = null)
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                            Text(text = stringResource(R.string.shell_logout_revoke), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = stringResource(R.string.shell_logout_revoke_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.shell_logout_pasted_token_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        // Filled and tonal: a text button's colour is too faint on the dialog's surface (ATF contrast 4.2:1).
        confirmButton = {
            TandemPrimaryButton(
                // Väntande ändringar: with unsent changes it says what it does to them.
                text = stringResource(if (pendingChanges > 0) R.string.shell_logout_confirm_anyway else R.string.shell_logout_confirm),
                onClick = { onConfirm(canRevoke && revoke) },
                size = TandemButtonSize.Small,
            )
        },
        dismissButton = {
            TandemSecondaryButton(text = stringResource(R.string.shell_cancel), onClick = onDismiss, size = TandemButtonSize.Small)
        },
    )
}

/**
 * "2 changes have not been sent" with what logging out does to them, "Export changes" (Phase 2,
 * konto lane: never deleted without a way to keep them) and "Send first".
 */
@Composable
private fun PendingChangesWarning(
    count: Int,
    canSendNow: Boolean,
    onSendFirst: () -> Unit,
    onExport: () -> Unit,
    onShowChanges: (() -> Unit)?,
) {
    val spacing = TandemTheme.spacing
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.testTag(LOGOUT_PENDING_TAG),
    ) {
        Column(modifier = Modifier.padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(TandemIcons.Warning, contentDescription = null)
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    Text(
                        text = pluralStringResource(R.plurals.shell_logout_pending, count, count),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(text = stringResource(R.string.shell_logout_pending_body), style = MaterialTheme.typography.bodyMedium)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                TandemPrimaryButton(
                    text = stringResource(R.string.accounts_export),
                    onClick = onExport,
                    size = TandemButtonSize.Small,
                    leadingIcon = TandemIcons.Share,
                )
                if (canSendNow) {
                    TandemPrimaryButton(
                        text = stringResource(R.string.shell_logout_send_first),
                        onClick = onSendFirst,
                        size = TandemButtonSize.Small,
                        leadingIcon = TandemIcons.Sync,
                    )
                }
                if (onShowChanges != null) {
                    TandemPrimaryButton(
                        text = stringResource(R.string.shell_logout_show_changes),
                        onClick = onShowChanges,
                        size = TandemButtonSize.Small,
                    )
                }
            }
        }
    }
}

/** Test tag of the logout dialog's warning about unsent changes. */
internal const val LOGOUT_PENDING_TAG = "shell_logout_pending"
