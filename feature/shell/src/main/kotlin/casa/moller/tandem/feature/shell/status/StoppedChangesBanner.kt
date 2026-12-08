package casa.moller.tandem.feature.shell.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import casa.moller.tandem.core.designsystem.component.TandemButtonSize
import casa.moller.tandem.core.designsystem.component.TandemPrimaryButton
import casa.moller.tandem.core.designsystem.component.TandemTone
import casa.moller.tandem.core.designsystem.component.containerColor
import casa.moller.tandem.core.designsystem.component.contentColor
import casa.moller.tandem.core.designsystem.component.iconColor
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.ui.layout.LabelRow
import casa.moller.tandem.feature.shell.R

/** Test tag of the banner for changes the server refused. */
internal const val STOPPED_CHANGES_BANNER_TAG = "shell_stopped_changes_banner"

/**
 * "2 ändringar har stoppats": changes Tandoor refused wait for the user and are never sent again
 * by themselves, in the style of the other status banners. "Visa" opens Mer → Väntande ändringar;
 * the close button hides the banner until more changes stop. Announced politely by TalkBack.
 */
@Composable
internal fun StoppedChangesBanner(
    count: Int,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets(0),
) {
    val spacing = TandemTheme.spacing
    val tone = TandemTone.Warning
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(STOPPED_CHANGES_BANNER_TAG)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = tone.containerColor(),
        contentColor = tone.contentColor(),
    ) {
        Row(
            modifier = Modifier
                .windowInsetsPadding(windowInsets)
                .heightIn(min = TandemTheme.sizes.minTouchTarget)
                .padding(start = spacing.lg, end = spacing.xs, top = spacing.sm, bottom = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = TandemIcons.Warning,
                contentDescription = null,
                tint = tone.iconColor(),
                modifier = Modifier.size(TandemTheme.sizes.icon),
            )
            // "Visa" moves under the text when both do not fit on one line (as "Try again" does).
            LabelRow(
                modifier = Modifier.weight(1f),
                gap = spacing.md,
                stackedAlignment = Alignment.End,
                label = {
                    Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                        Text(
                            text = pluralStringResource(R.plurals.pending_banner_title, count, count),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(text = stringResource(R.string.pending_banner_body), style = MaterialTheme.typography.bodySmall)
                    }
                },
                trailing = {
                    // Filled: a text button's colour is too faint on the warning container (ATF contrast).
                    TandemPrimaryButton(
                        text = stringResource(R.string.pending_banner_open),
                        onClick = onOpen,
                        size = TandemButtonSize.Small,
                    )
                },
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = TandemIcons.Close,
                    contentDescription = stringResource(R.string.pending_banner_dismiss),
                    modifier = Modifier.size(TandemTheme.sizes.icon),
                )
            }
        }
    }
}
