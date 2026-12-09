package casa.moller.tandem.feature.shell.pending

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.ui.language.AppLanguage
import casa.moller.tandem.feature.shell.CONNECTED_STATE
import casa.moller.tandem.feature.shell.DEMO_STATE
import casa.moller.tandem.feature.shell.FrozenTimers
import casa.moller.tandem.feature.shell.PHONE
import casa.moller.tandem.feature.shell.PlaceholderShellFeatures
import casa.moller.tandem.feature.shell.R
import casa.moller.tandem.feature.shell.RecordingActions
import casa.moller.tandem.feature.shell.ShellScaffold
import casa.moller.tandem.feature.shell.ShellUiState
import casa.moller.tandem.feature.shell.navigation.PendingChangesKey
import casa.moller.tandem.feature.shell.navigation.ShellNavigationState
import casa.moller.tandem.feature.shell.navigation.ShellTab
import casa.moller.tandem.feature.shell.navigationAt
import casa.moller.tandem.feature.shell.settings.FixedSettingsPages
import casa.moller.tandem.feature.shell.status.STOPPED_CHANGES_BANNER_TAG
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Väntande ändringar in the shell: the banner of stopped changes ("Visa" opens the page on the More
 * tab, "Dölj" hides it until more stop), the Mer row with its counts, and neither in demo mode or
 * when the caller leaves the feature out.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
class PendingChangesShellTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val stopped = CONNECTED_STATE.copy(pendingChanges = 5, stoppedChanges = 2)

    private fun setShell(state: ShellUiState, navigation: ShellNavigationState, enabled: Boolean = true) {
        composeRule.setContent {
            TandemTheme {
                FrozenTimers {
                    ShellScaffold(
                        state = state,
                        navigation = navigation,
                        actions = RecordingActions(),
                        language = AppLanguage.SYSTEM,
                        onLanguageSelected = {},
                        onConnectTandoor = {},
                        features = PlaceholderShellFeatures(state),
                        settingsPages = FixedSettingsPages(),
                        pendingChangesPage = FixedPendingChangesPage(),
                        pendingChangesInMore = enabled,
                    )
                }
            }
        }
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun string(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = context.resources.getQuantityString(id, count, *args)

    @Test
    fun theBannerOpensThePageOnTheMoreTab() {
        val navigation = navigationAt(ShellTab.TODAY)
        setShell(stopped, navigation)

        composeRule.onNodeWithText(plural(R.plurals.pending_banner_title, 2, 2)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pending_banner_open)).performClick()

        assertEquals(ShellTab.MORE, navigation.currentTab)
        assertEquals(PendingChangesKey, navigation.currentKey)
        composeRule.onNodeWithTag(STOPPED_CHANGES_BANNER_TAG).assertDoesNotExist()
    }

    @Test
    fun hidingTheBannerKeepsItAwayUntilMoreStop() {
        setShell(stopped, navigationAt(ShellTab.TODAY))

        composeRule.onNodeWithContentDescription(string(R.string.pending_banner_dismiss)).performClick()

        composeRule.onNodeWithTag(STOPPED_CHANGES_BANNER_TAG).assertDoesNotExist()
    }

    @Test
    fun theMoreRowSaysHowManyWaitAndHowManyNeedAction() {
        setShell(stopped, navigationAt(ShellTab.MORE))

        composeRule.onNodeWithText(string(R.string.pending_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.pending_more_attention, 5, 5, 2)).assertIsDisplayed()
    }

    @Test
    fun neitherBannerNorRowWhenTheFeatureIsLeftOut() {
        setShell(stopped, navigationAt(ShellTab.MORE), enabled = false)

        composeRule.onNodeWithTag(STOPPED_CHANGES_BANNER_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pending_title)).assertDoesNotExist()
    }

    @Test
    fun demoModeHasNoPendingChanges() {
        setShell(DEMO_STATE, navigationAt(ShellTab.MORE))

        composeRule.onNodeWithTag(STOPPED_CHANGES_BANNER_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pending_title)).assertDoesNotExist()
    }
}
