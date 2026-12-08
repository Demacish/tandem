package casa.moller.tandem.feature.shell.pending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.testing.accessibility.assertAccessible
import casa.moller.tandem.feature.shell.settings.PHONE_TALL
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ATF accessibility checks (core:testing `assertAccessible`) of Mer → Väntande ändringar in its states. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE_TALL)
class PendingChangesAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mixed() = check { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    fun mixedDark() = check(darkTheme = true) { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    fun mixedFontScale2() = check(fontScale = 2f) { FixedPendingChangesPage().PendingChanges({}, {}, {}) }

    @Test
    fun paused() = check { FixedPendingChangesPage(PENDING_PAUSED).PendingChanges({}, {}, {}) }

    @Test
    fun empty() = check { FixedPendingChangesPage(PENDING_EMPTY).PendingChanges({}, {}, {}) }

    @Test
    fun demo() = check(darkTheme = true) { FixedPendingChangesPage(PENDING_DEMO).PendingChanges({}, {}, {}) }

    private fun check(darkTheme: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale * density.fontScale)) {
                TandemTheme(darkTheme = darkTheme, content = content)
            }
        }
        composeRule.waitForIdle()
        composeRule.assertAccessible()
    }
}
