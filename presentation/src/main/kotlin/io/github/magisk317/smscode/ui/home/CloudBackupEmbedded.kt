package io.github.magisk317.smscode.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.backup.CloudBackupResultMessageEffect
import io.github.magisk317.uikit.backup.CloudBackupRestorePickerDialog
import io.github.magisk317.uikit.backup.WebDavConfigDialog
import io.github.magisk317.uikit.surface.AppAlertDialog
import io.github.magisk317.uikit.surface.DialogAction
import io.github.magisk317.uikit.surface.DialogActionRow
import io.github.magisk317.uikit.surface.DialogActionStyle
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole

/**
 * Cloud-backup dialog host for the backup & restore page. Six-directives
 * shape: the embedded provider panel is gone; the page's source-chooser rows
 * drive these dialogs instead - WebDAV configuration (also opened when a cloud
 * option is picked without a persisted configuration), the cloud restore
 * picker, the shared model's one-shot results through the ambient snackbar
 * host, and the host-owned restore confirmation. All provider logic lives in
 * [CloudBackupShellViewModel]; dialog open state is owned by the page.
 */
@Composable
internal fun CloudBackupDialogHost(
    viewModel: CloudBackupShellViewModel,
    webDavDialogOpen: Boolean,
    onWebDavDialogOpenChange: (Boolean) -> Unit,
    restorePickerOpen: Boolean,
    onRestorePickerOpenChange: (Boolean) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingRestoreId by remember { mutableStateOf<String?>(null) }

    CloudBackupResultMessageEffect(state = state, actions = viewModel.actions)

    if (webDavDialogOpen) {
        WebDavConfigDialog(
            initial = state.webDavConfig,
            busy = state.busy,
            onSave = { config ->
                if (viewModel.actions.onSaveWebDavConfig(config)) {
                    onWebDavDialogOpenChange(false)
                }
            },
            onTestConnection = viewModel.actions.onTestWebDavConnection,
            onDismiss = { onWebDavDialogOpenChange(false) },
        )
    }

    if (restorePickerOpen) {
        CloudBackupRestorePickerDialog(
            backups = state.backups,
            busy = state.busy,
            message = state.listMessage,
            onRestore = { backupId ->
                onRestorePickerOpenChange(false)
                pendingRestoreId = backupId
            },
            onDismiss = { onRestorePickerOpenChange(false) },
        )
    }

    pendingRestoreId?.let { backupId ->
        AppAlertDialog(
            onDismissRequest = { pendingRestoreId = null },
            title = {
                AppText(
                    text = stringResource(R.string.cloud_backup_restore_confirm_title),
                    role = AppTextRole.Title,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                AppText(
                    text = stringResource(R.string.cloud_backup_restore_confirm_message),
                    role = AppTextRole.Body,
                )
            },
            confirmButton = {},
            dismissButton = {
                DialogActionRow(
                    actions = listOf(
                        DialogAction(
                            label = stringResource(UiKitR.string.uikit_action_cancel),
                            onClick = { pendingRestoreId = null },
                            style = DialogActionStyle.Secondary,
                        ),
                        DialogAction(
                            label = stringResource(R.string.cloud_backup_restore_confirm_action),
                            onClick = {
                                pendingRestoreId = null
                                viewModel.restoreBackup(backupId)
                            },
                            style = DialogActionStyle.Danger,
                        ),
                    ),
                )
            },
        )
    }
}
