package casa.moller.tandem.feature.shell.pending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.ui.language.AppLanguage
import casa.moller.tandem.feature.shell.CONNECTED_STATE
import casa.moller.tandem.feature.shell.PHONE
import casa.moller.tandem.feature.shell.PHONE_SV
import casa.moller.tandem.feature.shell.PlaceholderShellFeatures
import casa.moller.tandem.feature.shell.RecordingActions
import casa.moller.tandem.feature.shell.ShellScaffold
import casa.moller.tandem.feature.shell.TABLET_SV
import casa.moller.tandem.feature.shell.navigation.PendingChangesKey
import casa.moller.tandem.feature.shell.navigation.ShellNavigationState
import casa.moller.tandem.feature.shell.navigation.ShellTab
import casa.moller.tandem.feature.shell.navigationAt
import casa.moller.tandem.feature.shell.settings.FixedSettingsPages
import com.github.takahirom.roborazzi.DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of Mer → Väntande ändringar: a queue with every status (waiting with the next try,
 * sending, stopped with its reason, a conflict), paused sync, empty, demo, and the two discard
 * dialogs (one change with the ones that depend on it, all); light, dark, Swedish and English, font
 * scale 2, on a phone and a tablet; the banner of stopped changes and the Mer row in the shell.
 * CI verifies them against the goldens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE_SV)
class PendingChangesScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mixed() = page("phone_mixed_light_sv") { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    fun mixedDark() = page("phone_mixed_dark_sv", darkTheme = true) { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    fun mixedFontScale2() = page("phone_mixed_font2_light_sv", fontScale = 2f) { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    @Config(qualifiers = PHONE)
    fun mixedEnglish() = page("phone_mixed_light") { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    fun paused() = page("phone_paused_light_sv") { FixedPendingChangesPage(PENDING_PAUSED).PendingChanges({}, {}, {}) }

    @Test
    fun empty() = page("phone_empty_light_sv") { FixedPendingChangesPage(PENDING_EMPTY).PendingChanges({}, {}, {}) }

    @Test
    fun demo() = page("phone_demo_dark_sv", darkTheme = true) { FixedPendingChangesPage(PENDING_DEMO).PendingChanges({}, {}, {}) }

    @Test
    fun discardOne() = dialog("phone_discard_one_light_sv") { FixedPendingChangesPage(PENDING_DISCARD_ONE).PendingChanges({}, {}, {}) }

    @Test
    fun discardAllDark() = dialog("phone_discard_all_dark_sv", darkTheme = true) {
        FixedPendingChangesPage(PENDING_DISCARD_ALL).PendingChanges({}, {}, {})
    }

    @Test
    @Config(qualifiers = TABLET_SV)
    fun tablet() = page("tablet_mixed_light_sv") { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    /** The banner of stopped changes over Mer, with the row and its count. */
    @Test
    fun shellBanner() = page("phone_shell_banner_light_sv") { Shell(navigationAt(ShellTab.MORE)) }

    @Test
    @Config(qualifiers = PHONE)
    fun shellBannerDark() = page("phone_shell_banner_dark", darkTheme = true) { Shell(navigationAt(ShellTab.TODAY)) }

    /** The page beside the More list: the row is selected, the banner stays away on the page itself. */
    @Test
    @Config(qualifiers = TABLET_SV)
    fun tabletShell() = page("tablet_shell_page_light_sv") { Shell(navigationAt(ShellTab.MORE, PendingChangesKey)) }

    private fun page(name: String, darkTheme: Boolean = false, fontScale: Float? = null, content: @Composable () -> Unit) {
        set(darkTheme, fontScale, content)
        composeRule.onRoot().captureRoboImage(path(name))
    }

    /** The page with its dialog open (the dialog is a window of its own). */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun dialog(name: String, darkTheme: Boolean = false, content: @Composable () -> Unit) {
        set(darkTheme, fontScale = null, content = content)
        composeRule.waitForIdle()
        captureScreenRoboImage(path(name))
    }

    private fun set(darkTheme: Boolean, fontScale: Float?, content: @Composable () -> Unit) {
        composeRule.setContent {
            TandemTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                val scaled = if (fontScale == null) density else Density(density.density, fontScale)
                CompositionLocalProvider(LocalDensity provides scaled, content = content)
            }
        }
    }

    private fun path(name: String) = "$DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/shell/pending_$name.png"
}

/** The shell with 5 changes waiting, 2 of them stopped, and the feature on (as TandemShell has it). */
@Composable
internal fun Shell(navigation: ShellNavigationState) {
    val state = CONNECTED_STATE.copy(pendingChanges = 5, stoppedChanges = 2)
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
        pendingChangesInMore = true,
    )
}
