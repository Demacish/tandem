package casa.moller.tandem.feature.recipes.editor

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import casa.moller.tandem.core.ui.navigation.AppChrome
import casa.moller.tandem.feature.recipes.PHONE
import casa.moller.tandem.feature.recipes.PHONE_TALL
import casa.moller.tandem.feature.recipes.TABLET
import casa.moller.tandem.feature.recipes.TestFrame
import casa.moller.tandem.feature.recipes.books.PHONE_LANDSCAPE
import casa.moller.tandem.feature.recipes.books.TABLET_PORTRAIT
import com.github.takahirom.roborazzi.DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Reference images of the recipe editor (#22, plan §8.9; `src/test/screenshots/editor/`): a new
 * recipe empty and without a name, a stored recipe being edited (phone, tall phone, landscape,
 * tablet in both orientations, dark, font scale 2, Swedish and English), the kept edit after a
 * conflict, a guest, "Bygger på" on a later step, "Fördela ingredienserna på stegen" (the
 * suggestion and the sheet), and the loading and unknown states.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class RecipeEditorScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun editingPicture() = capture("phone_editor_picture_light_sv", RecipeEditorShot.EDITING_PICTURE)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun editingPictureRemoved() = capture("phone_editor_picture_removed_light_sv", RecipeEditorShot.EDITING_PICTURE_REMOVED)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingOptions() = capture("phone_tall_editor_options_light_sv", RecipeEditorShot.EDITING_OPTIONS)

    @Test
    @Config(qualifiers = PHONE_TALL)
    fun editingOptionsDark() = capture("phone_tall_editor_options_dark", RecipeEditorShot.EDITING_OPTIONS, darkTheme = true)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingOptionsFontScale2() = capture("phone_tall_editor_options_font2_light_sv", RecipeEditorShot.EDITING_OPTIONS, fontScale = 2f)

    @Test
    @Config(qualifiers = "sv-$TABLET")
    fun editingOptionsTablet() = capture("tablet_editor_options_light_sv", RecipeEditorShot.EDITING_OPTIONS)

    /** "Bygger på" on the third step, scrolled into view: both earlier steps chosen. */
    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingBuildsOn() =
        capture("phone_tall_editor_builds_on_light_sv", RecipeEditorShot.EDITING_BUILDS_ON, scrollTo = stepBuildsOnTag(2))

    @Test
    @Config(qualifiers = PHONE_TALL)
    fun editingBuildsOnDark() =
        capture("phone_tall_editor_builds_on_dark", RecipeEditorShot.EDITING_BUILDS_ON, darkTheme = true, scrollTo = stepBuildsOnTag(2))

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingBuildsOnFontScale2() = capture(
        "phone_tall_editor_builds_on_font2_light_sv",
        RecipeEditorShot.EDITING_BUILDS_ON,
        fontScale = 2f,
        scrollTo = stepBuildsOnTag(2),
    )

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun linkPicker() = capture("phone_editor_link_picker_light_sv", RecipeEditorShot.LINK_PICKER)

    @Test
    fun linkPickerDark() = capture("phone_editor_link_picker_dark", RecipeEditorShot.LINK_PICKER, darkTheme = true)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun linkPickerEmpty() = capture("phone_editor_link_picker_empty_light_sv", RecipeEditorShot.LINK_PICKER_EMPTY)

    /** "Fördela ingredienserna på stegen": the suggestion above the steps of an import with every line in step 1. */
    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun distributionSuggested() = capture(
        "phone_tall_editor_distribution_suggested_light_sv",
        RecipeEditorShot.DISTRIBUTION_SUGGESTED,
        scrollTo = EDITOR_DISTRIBUTION_SUGGESTION_TAG,
    )

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun distributionSheet() = capture("phone_tall_editor_distribution_sheet_light_sv", RecipeEditorShot.DISTRIBUTION_SHEET)

    @Test
    @Config(qualifiers = PHONE_TALL)
    fun distributionSheetDark() =
        capture("phone_tall_editor_distribution_sheet_dark", RecipeEditorShot.DISTRIBUTION_SHEET, darkTheme = true)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun distributionSheetFontScale2() =
        capture("phone_tall_editor_distribution_sheet_font2_light_sv", RecipeEditorShot.DISTRIBUTION_SHEET, fontScale = 2f)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun distributionSheetSkipped() =
        capture("phone_tall_editor_distribution_sheet_skipped_light_sv", RecipeEditorShot.DISTRIBUTION_SHEET_SKIPPED)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun newEmpty() = capture("phone_editor_new_light_sv", RecipeEditorShot.NEW_EMPTY)

    @Test
    fun newEmptyDark() = capture("phone_editor_new_dark", RecipeEditorShot.NEW_EMPTY, darkTheme = true)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun newNameMissing() = capture("phone_editor_new_name_missing_light_sv", RecipeEditorShot.NEW_NAME_MISSING)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editing() = capture("phone_tall_editor_editing_light_sv", RecipeEditorShot.EDITING)

    @Test
    @Config(qualifiers = PHONE_TALL)
    fun editingDark() = capture("phone_tall_editor_editing_dark", RecipeEditorShot.EDITING, darkTheme = true)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingFontScale2() = capture("phone_tall_editor_editing_font2_light_sv", RecipeEditorShot.EDITING, fontScale = 2f)

    @Test
    @Config(qualifiers = PHONE_LANDSCAPE)
    fun editingLandscape() = capture("phone_landscape_editor_editing_light", RecipeEditorShot.EDITING)

    @Test
    @Config(qualifiers = "sv-$TABLET")
    fun editingTablet() = capture("tablet_editor_editing_light_sv", RecipeEditorShot.EDITING)

    @Test
    @Config(qualifiers = "sv-$TABLET_PORTRAIT")
    fun editingTabletPortrait() = capture("tablet_portrait_editor_editing_light_sv", RecipeEditorShot.EDITING)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingKeptEdit() = capture("phone_tall_editor_kept_edit_light_sv", RecipeEditorShot.EDITING_KEPT_EDIT)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun editingGuest() = capture("phone_editor_guest_light_sv", RecipeEditorShot.EDITING_GUEST)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun loading() = capture("phone_editor_loading_light_sv", RecipeEditorShot.LOADING)

    @Test
    @Config(qualifiers = "sv-$PHONE")
    fun unknown() = capture("phone_editor_unknown_light_sv", RecipeEditorShot.UNKNOWN)

    /** A 360 dp phone: the ingredient row stacks there at every font size. */
    @Test
    @Config(qualifiers = "sv-w360dp-h800dp-xhdpi")
    fun editingNarrow() = capture("phone_narrow_editor_editing_light_sv", RecipeEditorShot.EDITING)

    @Test
    @Config(qualifiers = "sv-$PHONE_LANDSCAPE")
    fun editingKeyboard() = capture("phone_landscape_editor_keyboard_light_sv", RecipeEditorShot.EDITING_KEYBOARD)

    @Test
    @Config(qualifiers = "sv-$PHONE_TALL")
    fun editingOriginal() = capture("phone_tall_editor_original_light_sv", RecipeEditorShot.EDITING_ORIGINAL)

    @Test
    @Config(qualifiers = "sv-$TABLET")
    fun editingOriginalTablet() = capture("tablet_editor_original_light_sv", RecipeEditorShot.EDITING_ORIGINAL)

    private fun capture(
        name: String,
        shot: RecipeEditorShot,
        darkTheme: Boolean = false,
        fontScale: Float? = null,
        scrollTo: String? = null,
    ) {
        composeRule.setContent { TestFrame(darkTheme = darkTheme, chrome = AppChrome(), fontScale = fontScale) { shot.content() } }
        composeRule.waitForIdle()
        if (scrollTo != null) {
            composeRule.onNodeWithTag(scrollTo).performScrollTo()
            composeRule.waitForIdle()
        }
        composeRule.onRoot().captureRoboImage("$DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/editor/$name.png")
    }
}
