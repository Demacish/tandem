package casa.moller.tandem.core.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import casa.moller.tandem.core.designsystem.component.CalloutCard
import casa.moller.tandem.core.designsystem.component.TandemButtonSize
import casa.moller.tandem.core.designsystem.component.TandemPrimaryButton
import casa.moller.tandem.core.designsystem.component.TandemSecondaryButton
import casa.moller.tandem.core.designsystem.component.TandemTone
import casa.moller.tandem.core.designsystem.component.TandemTopAppBar
import casa.moller.tandem.core.designsystem.component.iconColor
import casa.moller.tandem.core.designsystem.icon.TandemIcons
import casa.moller.tandem.core.designsystem.theme.TandemTheme
import casa.moller.tandem.core.model.server.ServerCompatibility
import casa.moller.tandem.core.ui.R

/** Tandem's releases on GitHub: where a newer, tested app version is published (plan 4.4, B10). */
const val TANDEM_RELEASES_URL: String = "https://github.com/Demacish/tandem/releases"

/**
 * Utkorg (underhåll 2026-12): what [SafeModeInfoScreen] offers for "Send anyway" in safe mode.
 */
enum class SendAnywayState {
    /** Not for this version (older than the supported range, beyond it, or unknown): changes wait. */
    UNAVAILABLE,

    /** Untested but inside the supported range: changes wait, and the user may send them anyway. */
    OFF,

    /** The user chose "Send anyway" for this account and version: changes are sent. */
    ON,
}

/**
 * What safe mode means (feature #2, plan 3.6 point 4), opened from [SafeModeBanner]: the server's
 * version, that reading works as usual, that changes are kept and queued instead of sent, and where
 * newer app versions are published. Utkorg (underhåll 2026-12): for an untested version inside the
 * supported range the user may send the queue anyway ([SendAnywayState.OFF]): a card with the risk
 * and a "Send anyway…" button that asks for a confirmation first. Once chosen
 * ([SendAnywayState.ON]) the screen says that changes are sent and offers "Back to safe mode".
 *
 * @param onOpenReleases opens [TANDEM_RELEASES_URL] in the browser (the caller owns the intent).
 * @param sendAnyway what the screen offers for "Send anyway".
 * @param onSendAnywayChange true after the confirmation, false for "Back to safe mode".
 */
@Composable
fun SafeModeInfoScreen(
    version: String?,
    compatibility: ServerCompatibility,
    onBack: () -> Unit,
    onOpenReleases: () -> Unit,
    modifier: Modifier = Modifier,
    sendAnyway: SendAnywayState = SendAnywayState.UNAVAILABLE,
    onSendAnywayChange: (Boolean) -> Unit = {},
) {
    val spacing = TandemTheme.spacing
    var confirming by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TandemTopAppBar(title = stringResource(R.string.ui_safe_mode_title), onNavigateBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = TandemTheme.sizes.maxReadingWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                CalloutCard(
                    title = safeModeHeadline(version, compatibility),
                    body = stringResource(R.string.ui_safe_mode_intro),
                    icon = TandemIcons.Shield,
                    tone = TandemTone.Warning,
                )
                Text(
                    text = stringResource(R.string.ui_safe_mode_meaning_heading),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                SafeModeFact(
                    icon = TandemIcons.CheckCircle,
                    tone = TandemTone.Success,
                    title = stringResource(R.string.ui_safe_mode_reading_title),
                    body = stringResource(R.string.ui_safe_mode_reading_body),
                )
                SendAnywayFacts(
                    sendAnyway = sendAnyway,
                    onSendAnyway = { confirming = true },
                    onBackToSafeMode = { onSendAnywayChange(false) },
                )
                Text(
                    text = stringResource(R.string.ui_safe_mode_update_heading),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.ui_safe_mode_update_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TandemSecondaryButton(
                    text = stringResource(R.string.ui_safe_mode_releases),
                    onClick = onOpenReleases,
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = TandemIcons.OpenInNew,
                )
            }
        }
    }
    if (confirming && sendAnyway == SendAnywayState.OFF) {
        SendAnywayDialog(
            onConfirm = {
                confirming = false
                onSendAnywayChange(true)
            },
            onDismiss = { confirming = false },
        )
    }
}

/** Utkorg: whether changes wait or are sent, and what the user can do about it. */
@Composable
private fun SendAnywayFacts(sendAnyway: SendAnywayState, onSendAnyway: () -> Unit, onBackToSafeMode: () -> Unit) {
    when (sendAnyway) {
        SendAnywayState.ON -> SafeModeFact(
            icon = TandemIcons.Warning,
            tone = TandemTone.Warning,
            title = stringResource(R.string.ui_safe_mode_sending_title),
            body = stringResource(R.string.ui_safe_mode_sending_body),
        ) {
            TandemSecondaryButton(text = stringResource(R.string.ui_safe_mode_sending_stop), onClick = onBackToSafeMode)
        }

        SendAnywayState.OFF -> {
            QueuedFact()
            SafeModeFact(
                icon = TandemIcons.Warning,
                tone = TandemTone.Warning,
                title = stringResource(R.string.ui_safe_mode_send_anyway_title),
                body = stringResource(R.string.ui_safe_mode_send_anyway_body),
            ) {
                TandemSecondaryButton(text = stringResource(R.string.ui_safe_mode_send_anyway_button), onClick = onSendAnyway)
            }
        }

        SendAnywayState.UNAVAILABLE -> {
            QueuedFact()
            SafeModeFact(
                icon = TandemIcons.Info,
                tone = TandemTone.Neutral,
                title = stringResource(R.string.ui_safe_mode_send_anyway_unavailable_title),
                body = stringResource(R.string.ui_safe_mode_send_anyway_unavailable_body),
            )
        }
    }
}

@Composable
private fun QueuedFact() {
    SafeModeFact(
        icon = TandemIcons.Schedule,
        tone = TandemTone.Warning,
        title = stringResource(R.string.ui_safe_mode_queued_title),
        body = stringResource(R.string.ui_safe_mode_queued_body),
    )
}

/**
 * Utkorg: the confirmation before "Send anyway", with the risk once more. Keeping safe mode is the
 * recommended choice (primary button); "Send anyway" is the secondary one.
 */
@Composable
private fun SendAnywayDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(imageVector = TandemIcons.Warning, contentDescription = null) },
        title = { Text(stringResource(R.string.ui_safe_mode_send_anyway_confirm_title)) },
        text = { Text(stringResource(R.string.ui_safe_mode_send_anyway_confirm_body)) },
        // The design system's buttons (a text button's colour is too light on the dialog, ATF).
        confirmButton = {
            TandemSecondaryButton(
                text = stringResource(R.string.ui_safe_mode_send_anyway_confirm),
                onClick = onConfirm,
                size = TandemButtonSize.Small,
            )
        },
        dismissButton = {
            TandemPrimaryButton(
                text = stringResource(R.string.ui_safe_mode_send_anyway_keep),
                onClick = onDismiss,
                size = TandemButtonSize.Small,
            )
        },
    )
}

@Composable
private fun SafeModeFact(
    icon: ImageVector,
    tone: TandemTone,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val spacing = TandemTheme.spacing
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tone.iconColor(), modifier = Modifier.size(TandemTheme.sizes.icon))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (action != null) {
                    Spacer(modifier = Modifier.height(spacing.xs))
                    action()
                }
            }
        }
    }
}
