package io.github.magisk317.smscode.ui.home

import io.github.magisk317.smscode.runtime.common.prefs.AppearancePreferences
import io.github.magisk317.smscode.runtime.common.prefs.AppPreferencesDataStore
import io.github.magisk317.smscode.runtime.common.prefs.SharedPreferenceKeys
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.magisk317.smscode.presentation.BuildConfig
import io.github.magisk317.smscode.common.constant.Const
import io.github.magisk317.smscode.common.constant.PrefConst
import io.github.magisk317.smscode.common.constant.PrefRestoreTypeRegistry
import io.github.magisk317.smscode.common.constant.PrefValueType
import io.github.magisk317.smscode.common.utils.*
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import android.content.Intent
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.smscode.runtime.RuntimeBackupExportResult
import io.github.magisk317.smscode.runtime.RuntimeBackupImportResult
import io.github.magisk317.smscode.runtime.RuntimeBackupImportStatus
import io.github.magisk317.smscode.runtime.RuntimeBackupSmsRecord
import io.github.magisk317.smscode.runtime.bridge.UiBackupAccess
import io.github.magisk317.smscode.runtime.bridge.UiNotificationAccess
import io.github.magisk317.smscode.runtime.bridge.UiStorageAccess
import io.github.magisk317.xposed.logging.XLog
import io.github.magisk317.smscode.runtime.common.utils.StringUtils
import io.github.magisk317.smscode.runtime.common.utils.BrowserUtils
import io.github.magisk317.smscode.rule.model.SmsCodeMatchedRule
import io.github.magisk317.smscode.rule.model.SmsCodeMatchedRuleSource
import io.github.magisk317.smscode.runtime.contract.prefs.PreferenceCommitResult
import io.github.magisk317.smscode.runtime.contract.prefs.PreferenceSpec
import io.github.magisk317.uikit.theme.UiKitStyle
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * Loaded settings snapshot owned by the activity-scoped [SettingsViewModel].
 *
 * The pager disposes page compositions outside the retained window, and composition-scoped
 * `remember` state would reset to defaults on every re-entry, flashing default values and
 * forcing a full DataStore reload. These holders keep the loaded values alive for the whole
 * activity lifetime so re-activating the settings tab renders the cache immediately.
 * Transient dialog/picker state intentionally stays composition-scoped.
 */
class SettingsSnapshotState {
    val settingsDataLoaded: MutableState<Boolean> = mutableStateOf(false)
    val autoInputDelay: MutableState<String> = mutableStateOf(PrefConst.KEY_AUTO_INPUT_CODE_DELAY_DEFAULT)
    val autoInputInterval: MutableState<String> = mutableStateOf(PrefConst.KEY_AUTO_INPUT_CODE_INTERVAL_DEFAULT)
    val retentionTime: MutableState<String> = mutableStateOf(PrefConst.NOTIFICATION_RETENTION_TIME_DEFAULT)
    val showCodeNotificationEnabled: MutableState<Boolean> = mutableStateOf(true)
    val autoCancelNotificationEnabled: MutableState<Boolean> =
        mutableStateOf(PrefConst.AUTO_CANCEL_CODE_NOTIFICATION_DEFAULT)
    val smsCodeKeywords: MutableState<String> = mutableStateOf(PrefConst.SMSCODE_KEYWORDS_DEFAULT)
    val simSlot1Remark: MutableState<String> = mutableStateOf("")
    val simSlot2Remark: MutableState<String> = mutableStateOf("")
    val autoInputAccessibilityEnabled: MutableState<Boolean> = mutableStateOf(false)
    val launcherIconVisible: MutableState<Boolean> = mutableStateOf(true)
    val runtimeLogRetentionDays: MutableIntState =
        mutableIntStateOf(PrefConst.RUNTIME_LOG_RETENTION_DAYS_DEFAULT)
}

sealed class SettingsEvent {
    data object ShowPrivacyPolicy : SettingsEvent()
    data class SmsCodeTestResult(
        val code: String,
        val matchedRuleLabel: String? = null,
    ) : SettingsEvent()
    data object NavigateToRules : SettingsEvent()
    data object NavigateToBlacklistHits : SettingsEvent()
    data object NavigateToRecords : SettingsEvent()
    data object NavigateToSettings : SettingsEvent()
    data object StartPlayUpdate : SettingsEvent()
    data class ShowSnackbar(val message: String) : SettingsEvent()
    data class BackupResultEvent(val success: Boolean) : SettingsEvent()
    data class RestoreResultEvent(val result: RuntimeBackupImportResult) : SettingsEvent()
    data class ImportDialogConfirm(val uri: android.net.Uri) : SettingsEvent()
}

fun resolvePreferredUpdateEvent(isPlayFlavor: Boolean): SettingsEvent? =
    SettingsEvent.StartPlayUpdate.takeIf { isPlayFlavor }

class SettingsViewModel(
    application: Application,
    private val storage: UiStorageAccess,
    private val backup: UiBackupAccess,
    private val notificationAccess: UiNotificationAccess,
) : AndroidViewModel(application) {
    data class CoercedRestoreValue(
        val type: PrefValueType,
        val booleanValue: Boolean? = null,
        val intValue: Int? = null,
        val floatValue: Float? = null,
        val stringValue: String? = null,
    ) {
        val shouldWrite: Boolean
            get() = when (type) {
                PrefValueType.BOOLEAN -> booleanValue != null
                PrefValueType.INT -> intValue != null
                PrefValueType.FLOAT -> floatValue != null
                PrefValueType.STRING -> true
            }
    }

    private val _eventsFlow = MutableSharedFlow<SettingsEvent>(
        extraBufferCapacity = 10,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val eventsFlow = _eventsFlow.asSharedFlow()

    /** Snapshot state shared by every settings body composition (see [SettingsSnapshotState]). */
    val settingsSnapshot = SettingsSnapshotState()

    /** Serializes snapshot loads so a prewarm and a page visit never run two full loads. */
    private val settingsLoadMutex = Mutex()

    init {
        // Prewarm at ViewModel creation: the home screen creates this activity-scoped
        // ViewModel on its first composition, so the settings tab renders real values
        // (and no spinner) whenever it is opened, mirroring the xinyi relay behavior.
        // Runs on the IO dispatcher so the Binder and mirror-write calls never land on
        // the cold-start first frame, and tolerant of load failures on purpose: an
        // Exception here must not crash the app at startup, while JVM-level Errors
        // still propagate. The snapshot then stays unloaded and the first page visit
        // loads it (INITIAL_LOAD path), matching the pre-prewarm behavior.
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ensureSettingsLoaded(force = false) }
            } catch (e: CancellationException) {
                // Keep structured concurrency intact: a scope cancellation is not a load failure.
                throw e
            } catch (e: Exception) {
                XLog.w("SettingsViewModel: settings prewarm failed, page visit will retry: ${e.message}")
            }
        }
    }

    /**
     * Loads persisted settings into [settingsSnapshot]. Idempotent: a finished load is
     * reused unless [force] re-runs it (manual refresh), and concurrent callers serialize
     * on [settingsLoadMutex].
     */
    suspend fun ensureSettingsLoaded(force: Boolean) = settingsLoadMutex.withLock {
        if (!force && settingsSnapshot.settingsDataLoaded.value) {
            return@withLock
        }
        val context = getApplication<Application>()
        val snapshot = settingsSnapshot
        snapshot.autoInputDelay.value = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_AUTO_INPUT_CODE_DELAY,
            "",
        ).ifEmpty {
            val legacySeconds = AppPreferencesDataStore.getString(
                context,
                PrefConst.KEY_AUTO_INPUT_CODE_DELAY_LEGACY,
                PrefConst.KEY_AUTO_INPUT_CODE_DELAY_DEFAULT,
            ).toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            (legacySeconds * 1000L).toString()
        }
        snapshot.autoInputInterval.value = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_AUTO_INPUT_CODE_INTERVAL,
            PrefConst.KEY_AUTO_INPUT_CODE_INTERVAL_DEFAULT,
        )
        snapshot.retentionTime.value = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_NOTIFICATION_RETENTION_TIME,
            PrefConst.NOTIFICATION_RETENTION_TIME_DEFAULT,
        )
        snapshot.runtimeLogRetentionDays.value = AppPreferencesDataStore.getInt(
            context,
            PrefConst.KEY_RUNTIME_LOG_RETENTION_DAYS,
            PrefConst.RUNTIME_LOG_RETENTION_DAYS_DEFAULT,
        ).coerceAtLeast(PrefConst.RUNTIME_LOG_RETENTION_DAYS_MIN)
        val storedShowCodeNotification = AppPreferencesDataStore.getBoolean(
            context,
            PrefConst.KEY_SHOW_CODE_NOTIFICATION,
            true,
        )
        // The switch only shows on when the system can actually deliver notifications.
        // If the user revoked permission (or the master switch is off) after enabling it,
        // reflect off and persist false so the runtime does not attempt to post.
        val canDeliverNotification = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            notificationAccess.hasPostNotificationsPermission(context)
        if (storedShowCodeNotification && !canDeliverNotification) {
            AppPreferencesDataStore.setBoolean(
                context,
                PrefConst.KEY_SHOW_CODE_NOTIFICATION,
                false,
            )
            HookPreferenceMirror.publish(context)
            snapshot.showCodeNotificationEnabled.value = false
        } else {
            snapshot.showCodeNotificationEnabled.value = storedShowCodeNotification
        }
        snapshot.autoCancelNotificationEnabled.value = AppPreferencesDataStore.getBoolean(
            context,
            PrefConst.KEY_AUTO_CANCEL_CODE_NOTIFICATION,
            PrefConst.AUTO_CANCEL_CODE_NOTIFICATION_DEFAULT,
        )
        snapshot.smsCodeKeywords.value = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_SMSCODE_KEYWORDS,
            PrefConst.SMSCODE_KEYWORDS_DEFAULT,
        )
        snapshot.simSlot1Remark.value = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_SIM_SLOT1_REMARK,
            "",
        ).trim()
        snapshot.simSlot2Remark.value = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_SIM_SLOT2_REMARK,
            "",
        ).trim()
        snapshot.autoInputAccessibilityEnabled.value =
            BuildConfig.ENABLE_ACCESSIBILITY_AUTO_INPUT && isAutoInputAccessibilityServiceEnabled(context)
        val launcherVisible = isLauncherIconVisible()
        snapshot.launcherIconVisible.value = launcherVisible
        val storedLauncherVisible = AppPreferencesDataStore.getBoolean(
            context,
            PrefConst.KEY_SHOW_LAUNCHER_ICON,
            true,
        )
        if (storedLauncherVisible != launcherVisible) {
            AppPreferencesDataStore.setBoolean(
                context,
                PrefConst.KEY_SHOW_LAUNCHER_ICON,
                launcherVisible,
            )
            HookPreferenceMirror.publish(context)
        }
        publishHookPreferences()
        snapshot.settingsDataLoaded.value = true
    }

    data class ThemeState(
        val mode: Int,
        val uiKitStyle: Int = UiKitStyle.Expressive.value,
        val layoutScale: Int = SharedPreferenceKeys.Appearance.DEFAULT_LAYOUT_SCALE,
        val paletteStyle: Int = SharedPreferenceKeys.Appearance.DEFAULT_PALETTE_STYLE,
        val colorSpec: Int = SharedPreferenceKeys.Appearance.DEFAULT_COLOR_SPEC,
        val accentColor: Int = SharedPreferenceKeys.Appearance.DEFAULT_ACCENT_COLOR,
        val monetEnabled: Boolean = SharedPreferenceKeys.Appearance.DEFAULT_MONET_ENABLED,
        val surfaceBlur: Boolean = SharedPreferenceKeys.Appearance.DEFAULT_SURFACE_BLUR,
        val dynamicColor: Boolean = SharedPreferenceKeys.Appearance.DEFAULT_DYNAMIC_COLOR,
        val floatingBottomBar: Boolean = SharedPreferenceKeys.Appearance.DEFAULT_FLOATING_BOTTOM_BAR,
        val bottomBarBlur: Boolean = SharedPreferenceKeys.Appearance.DEFAULT_BOTTOM_BAR_BLUR,
        val bottomBarBackdrop: Boolean = SharedPreferenceKeys.Appearance.DEFAULT_BOTTOM_BAR_BACKDROP,
        val centerX: Float = -1f,
        val centerY: Float = -1f,
    )

    private val _themeState = MutableStateFlow(ThemeState(0, UiKitStyle.Expressive.value))
    val themeState: StateFlow<ThemeState> = _themeState.asStateFlow()

    val smsRecordCount: StateFlow<Long> = storage.smsRecordCountFlow(application)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(Const.FLOW_STOP_TIMEOUT_MS),
            initialValue = 0L,
        )

    init {
        viewModelScope.launch {
            val mode = AppPreferences.getThemeMode(getApplication())
            val uiKitStyle = AppPreferences.getUiKitStyle(getApplication())
            _themeState.value = ThemeState(
                mode = mode,
                uiKitStyle = uiKitStyle,
                layoutScale = AppearancePreferences.layoutScale(getApplication()),
                paletteStyle = AppearancePreferences.paletteStyle(getApplication()),
                colorSpec = AppearancePreferences.colorSpec(getApplication()),
                accentColor = AppearancePreferences.accentColor(getApplication()),
                monetEnabled = AppearancePreferences.monetEnabled(getApplication()),
                surfaceBlur = AppearancePreferences.surfaceBlurEnabled(getApplication()),
                dynamicColor = AppearancePreferences.dynamicColorEnabled(getApplication()),
                floatingBottomBar = AppearancePreferences.floatingBottomBarEnabled(getApplication()),
                bottomBarBlur = AppearancePreferences.bottomBarBlurEnabled(getApplication()),
                bottomBarBackdrop = AppearancePreferences.bottomBarBackdropEnabled(getApplication()),
            )
        }
        viewModelScope.launch {
            HookPreferenceMirror.publish(getApplication())
        }
    }

    fun setThemeMode(mode: Int, x: Float = -1f, y: Float = -1f) {
        viewModelScope.launch {
            AppPreferences.setThemeMode(getApplication(), mode)
            _themeState.value = _themeState.value.copy(mode = mode, centerX = x, centerY = y)
        }
    }

    fun setUiKitStyle(style: Int) {
        viewModelScope.launch {
            AppPreferences.setUiKitStyle(getApplication(), style)
            _themeState.value = _themeState.value.copy(uiKitStyle = style)
        }
    }

    fun setLayoutScale(value: Int) {
        viewModelScope.launch {
            AppearancePreferences.setLayoutScale(getApplication(), value)
            _themeState.value = _themeState.value.copy(layoutScale = value)
        }
    }

    fun setPaletteStyle(value: Int) {
        viewModelScope.launch {
            AppearancePreferences.setPaletteStyle(getApplication(), value)
            _themeState.value = _themeState.value.copy(paletteStyle = value)
        }
    }

    fun setColorSpec(value: Int) {
        viewModelScope.launch {
            AppearancePreferences.setColorSpec(getApplication(), value)
            _themeState.value = _themeState.value.copy(colorSpec = value)
        }
    }

    fun setAccentColor(argb: Int) {
        viewModelScope.launch {
            AppearancePreferences.setAccentColor(getApplication(), argb)
            _themeState.value = _themeState.value.copy(accentColor = argb)
        }
    }

    fun setMonetEnabled(enabled: Boolean) {
        viewModelScope.launch {
            AppearancePreferences.setMonetEnabled(getApplication(), enabled)
            _themeState.value = _themeState.value.copy(monetEnabled = enabled)
        }
    }

    fun setSurfaceBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            AppearancePreferences.setSurfaceBlurEnabled(getApplication(), enabled)
            _themeState.value = _themeState.value.copy(surfaceBlur = enabled)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            AppearancePreferences.setDynamicColorEnabled(getApplication(), enabled)
            _themeState.value = _themeState.value.copy(dynamicColor = enabled)
        }
    }

    fun setFloatingBottomBarEnabled(enabled: Boolean) {
        viewModelScope.launch {
            AppearancePreferences.setFloatingBottomBarEnabled(getApplication(), enabled)
            _themeState.value = _themeState.value.copy(floatingBottomBar = enabled)
        }
    }

    fun setBottomBarBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            AppearancePreferences.setBottomBarBlurEnabled(getApplication(), enabled)
            _themeState.value = _themeState.value.copy(bottomBarBlur = enabled)
        }
    }

    fun setBottomBarBackdropEnabled(enabled: Boolean) {
        viewModelScope.launch {
            AppearancePreferences.setBottomBarBackdropEnabled(getApplication(), enabled)
            _themeState.value = _themeState.value.copy(bottomBarBackdrop = enabled)
        }
    }

    fun handleArguments(args: Bundle?) {
        if (args == null) return

        viewModelScope.launch {
            if (!AppPreferences.isPrivacyPolicyAccepted(getApplication())) {
                _eventsFlow.tryEmit(SettingsEvent.ShowPrivacyPolicy)
            } else {
                val extraAction = args.getString(Const.EXTRA_ACTION)
                if (Const.ACTION_OPEN_RECORDS == extraAction) {
                    args.remove(Const.EXTRA_ACTION)
                    _eventsFlow.tryEmit(SettingsEvent.NavigateToRecords)
                } else if (Const.ACTION_OPEN_SETTINGS == extraAction) {
                    args.remove(Const.EXTRA_ACTION)
                    _eventsFlow.tryEmit(SettingsEvent.NavigateToSettings)
                } else if (Const.ACTION_OPEN_RULES == extraAction) {
                    args.remove(Const.EXTRA_ACTION)
                    _eventsFlow.tryEmit(SettingsEvent.NavigateToRules)
                }
            }
        }
    }

    fun pinShortcutToDesktop() {
        val context = getApplication<Application>()
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
            }
            // 使用挂载了 CATEGORY_INFO 的主入口强行注册
            val mainActivity = android.content.ComponentName(context, MainActivity::class.java)
            val shortcut = ShortcutInfoCompat.Builder(context, "shortcut_main")
                .setShortLabel(context.getString(R.string.app_name))
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(intent)
                .setActivity(mainActivity)
                .build()
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        } else {
            _eventsFlow.tryEmit(SettingsEvent.ShowSnackbar("当前系统不支持创建快捷方式"))
        }
    }

    fun openSmsCodeRules() {
        viewModelScope.launch {
            _eventsFlow.tryEmit(SettingsEvent.NavigateToRules)
        }
    }

    fun openBlacklistHits() {
        viewModelScope.launch {
            _eventsFlow.tryEmit(SettingsEvent.NavigateToBlacklistHits)
        }
    }

    fun isLauncherIconVisible(): Boolean {
        val context = getApplication<Application>()
        val component = ComponentName(context, LauncherActivity::class.java)
        val pm = context.packageManager
        return when (pm.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED,
            -> false

            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> runCatching {
                pm.getActivityInfo(component, 0).enabled
            }.getOrDefault(false)

            else -> false
        }
    }

    fun setLauncherIconVisible(visible: Boolean): Boolean {
        val context = getApplication<Application>()
        val component = ComponentName(context, LauncherActivity::class.java)
        val pm = context.packageManager
        val newState = if (visible) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        return runCatching {
            pm.setComponentEnabledSetting(
                component,
                newState,
                PackageManager.DONT_KILL_APP,
            )
            true
        }.onFailure {
            XLog.e(message = "Failed to set launcher icon visible=$visible", it)
        }.getOrElse { false }
    }

    fun performSmsCodeTest(msgBody: String) {
        viewModelScope.launch {
            val result = try {
                XLog.i(message = "Sms code test start: length=%d", msgBody.length)
                withContext(Dispatchers.IO) {
                    if (TextUtils.isEmpty(msgBody)) {
                        null
                    } else {
                        val keywords = AppPreferencesDataStore.getString(
                            getApplication(),
                            PrefConst.KEY_SMSCODE_KEYWORDS,
                            PrefConst.SMSCODE_KEYWORDS_DEFAULT,
                        )
                        SmsCodeUtils.parseSmsCodeResultIfExists(
                            context = getApplication(),
                            content = msgBody,
                            keywordsRegex = keywords,
                        )
                    }
                }
            } catch (e: Exception) {
                XLog.e(message = "Sms code test failed", e)
                null
            }
            val code = result?.code.orEmpty()
            val matchedRuleLabel = result?.matchedRule?.let(::formatMatchedRuleLabel)
            val safeCode = if (BuildConfig.DEBUG || BuildConfig.IS_CI_BUILD) {
                StringUtils.escape(code)
            } else {
                StringUtils.summarizeCode(code)
            }
            XLog.i(message = "Sms code test finished: code=%s", safeCode)
            _eventsFlow.tryEmit(SettingsEvent.SmsCodeTestResult(code, matchedRuleLabel))
        }
    }

    private fun formatMatchedRuleLabel(matchedRule: SmsCodeMatchedRule): String {
        val app = getApplication<Application>()
        return when (matchedRule.source) {
            SmsCodeMatchedRuleSource.BUILTIN ->
                app.getString(R.string.builtin_rule_badge_format, matchedRule.ordinal)

            SmsCodeMatchedRuleSource.OFFICIAL ->
                app.getString(R.string.official_rule_badge_format, matchedRule.ordinal)

            SmsCodeMatchedRuleSource.CUSTOM ->
                app.getString(R.string.user_rule_badge_format, matchedRule.ordinal)
        }
    }

    fun showSourceProject() {
        BrowserUtils.openWebPage(
            getApplication(),
            Const.PROJECT_SOURCE_CODE_URL,
            R.string.browser_install_or_enable_prompt,
        )
    }

    fun publishHookPreferences() {
        // Publish hook preferences through the app-owned provider.
        viewModelScope.launch {
            HookPreferenceMirror.publish(getApplication())
        }
    }

    fun requestPreferredUpdate() {
        viewModelScope.launch {
            val event = resolvePreferredUpdateEvent(BuildConfig.HAS_BILLING)
            event?.let(_eventsFlow::tryEmit)
        }
    }

    fun handleBackupArguments(uri: android.net.Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _eventsFlow.tryEmit(SettingsEvent.ImportDialogConfirm(uri))
        }
    }

    fun performBackup(
        uri: android.net.Uri,
        includeConfig: Boolean,
        includeRules: Boolean,
        includeRecords: Boolean,
        includeDatabase: Boolean,
    ) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                XLog.i(
                    message = "Backup start: uri=%s includeConfig=%s includeRules=%s includeRecords=%s includeDatabase=%s",
                    uri.toString(),
                    includeConfig,
                    includeRules,
                    includeRecords,
                    includeDatabase,
                )
                val rules = if (includeRules) {
                    withContext(Dispatchers.IO) {
                        backup.queryBackupRules(context)
                    }
                } else {
                    emptyList()
                }

                val records = if (includeRecords) {
                    withContext(Dispatchers.IO) {
                        backup.queryBackupSmsRecords(context)
                    }
                } else {
                    null
                }

                val prefs = if (includeConfig) {
                    withContext(Dispatchers.IO) {
                        AppPreferencesDataStore.snapshotForBackup(context)
                    }
                } else {
                    null
                }

                XLog.i(
                    message = "Backup payload prepared: rules=%d records=%d prefs=%d",
                    rules.size,
                    records?.size ?: 0,
                    prefs?.size ?: 0,
                )
                val result = withContext(Dispatchers.IO) {
                    backup.exportBackup(
                        context = context,
                        uri = uri,
                        ruleList = rules,
                        preferences = prefs,
                        records = records,
                        appVersion = BuildConfig.VERSION_NAME,
                        includeDatabase = includeDatabase,
                    )
                }
                XLog.i(message = "Backup finished: result=%s", result.name)
                _eventsFlow.tryEmit(SettingsEvent.BackupResultEvent(result == RuntimeBackupExportResult.SUCCESS))
            } catch (e: Exception) {
                XLog.e(message = "Backup failed", e)
                _eventsFlow.tryEmit(SettingsEvent.BackupResultEvent(false))
            }
        }
    }

    fun performRestore(
        uri: android.net.Uri,
        restoreConfig: Boolean,
        restoreRules: Boolean,
        restoreRecords: Boolean,
        restoreDatabase: Boolean,
    ) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            try {
                XLog.i(
                    message = "Restore start: uri=%s restoreConfig=%s restoreRules=%s restoreRecords=%s restoreDatabase=%s",
                    uri.toString(),
                    restoreConfig,
                    restoreRules,
                    restoreRecords,
                    restoreDatabase,
                )
                val importResult = withContext(Dispatchers.IO) {
                    backup.importRuleList(context, uri, BuildConfig.VERSION_NAME)
                }
                XLog.i(
                    message = "Restore import result=%s rules=%d records=%d prefs=%d warning=%s",
                    importResult.result.name,
                    importResult.rules.size,
                    importResult.records?.size ?: 0,
                    importResult.preferences?.size ?: 0,
                    importResult.warning?.name ?: "none",
                )

                if (importResult.result == RuntimeBackupImportStatus.SUCCESS) {
                    withContext(Dispatchers.IO) {
                        if (restoreDatabase) {
                            val restored = backup.restoreDatabaseFromBackup(context, uri)
                            if (!restored) {
                                throw IllegalStateException("Restore database failed: backup zip has no database files")
                            }
                            if (restoreRules || restoreRecords) {
                                XLog.i(
                                    message = "Restore database enabled: skip logical restore rules=%s records=%s",
                                    restoreRules,
                                    restoreRecords,
                                )
                            }
                        } else {
                            if (restoreRules) backup.restoreRulesFromBackup(context, importResult.rules)
                            if (restoreRecords) restoreRecords(context, importResult.records.orEmpty())
                        }
                        if (restoreConfig) restorePreferences(context, importResult.preferences.orEmpty())
                    }
                    XLog.i(message = "Restore apply finished")
                }
                _eventsFlow.tryEmit(SettingsEvent.RestoreResultEvent(importResult))
            } catch (e: Exception) {
                    XLog.e(message = "Restore failed", e)
                    // Return failed event
                    _eventsFlow.tryEmit(
                        SettingsEvent.RestoreResultEvent(
                            RuntimeBackupImportResult(RuntimeBackupImportStatus.READ_FAILED),
                        ),
                    )
            }
        }
    }

    private suspend fun restoreRecords(context: Context, records: List<RuntimeBackupSmsRecord>) {
        if (records.isEmpty()) {
            XLog.w(message = "Restore records skipped: empty list")
            return
        }
        val stats = backup.restoreRecordsFromBackup(context, records)
        XLog.i(
            message = "Restore records finished: requested=%d before=%d after=%d delta=%d",
            records.size,
            stats.beforeCount,
            stats.afterCount,
            stats.afterCount - stats.beforeCount,
        )
    }

    private suspend fun restorePreferences(context: Context, prefsMap: Map<String, String?>) {
        if (prefsMap.isEmpty()) return
        var launcherVisible: Boolean? = null
        val result = AppPreferenceTransactions.commit(context) {
            for ((key, rawValue) in prefsMap) {
                if (rawValue == null) continue
                val coerced = coerceRestoreValue(key, rawValue)
                if (!coerced.shouldWrite) {
                    XLog.w(
                        message = "Restore preference skipped: key=%s raw=%s expectedType=%s",
                        key,
                        rawValue,
                        coerced.type.name,
                    )
                    continue
                }
                when (coerced.type) {
                    PrefValueType.BOOLEAN -> {
                        val value = coerced.booleanValue ?: continue
                        set(resolveBooleanRestoreSpec(key, value), value)
                        if (key == PrefConst.KEY_SHOW_LAUNCHER_ICON) launcherVisible = value
                    }

                    PrefValueType.INT -> {
                        val value = coerced.intValue ?: continue
                        set(PreferenceSpec.int(key, value), value)
                    }

                    PrefValueType.FLOAT -> {
                        val value = coerced.floatValue ?: continue
                        set(PreferenceSpec.float(key, value), value)
                    }

                    PrefValueType.STRING -> {
                        val value = coerced.stringValue ?: rawValue
                        set(resolveStringRestoreSpec(key, value), value)
                    }
                }
            }
        }
        when (result) {
            is PreferenceCommitResult.Persisted -> {
                result.postCommitFailures.forEach { failure ->
                    XLog.e(
                        message = "Restore preference post-commit hook failed: hook=%s error=%s",
                        failure.hookName,
                        failure.error.message ?: failure.error.javaClass.simpleName,
                    )
                }
                launcherVisible?.let(::setLauncherIconVisible)
            }
            is PreferenceCommitResult.NoChanges -> Unit
            is PreferenceCommitResult.NotPersisted -> {
                throw IllegalStateException("Restored preferences were not persisted", result.error)
            }
        }
    }

    private fun resolveBooleanRestoreSpec(key: String, restoredValue: Boolean): PreferenceSpec<Boolean> =
        when (key) {
            PrefConst.KEY_ENABLE_AUTO_INPUT_CODE -> HookPreferenceSpecs.autoInputEnabled
            PrefConst.KEY_ENABLE_AUTO_ENTER_CODE -> HookPreferenceSpecs.autoEnterEnabled
            else -> PreferenceSpec.boolean(key, restoredValue)
        }

    private fun resolveStringRestoreSpec(key: String, restoredValue: String): PreferenceSpec<String> =
        when (key) {
            PrefConst.KEY_AUTO_INPUT_CODE_DELAY -> HookPreferenceSpecs.autoInputDelay
            PrefConst.KEY_AUTO_INPUT_CODE_INTERVAL -> HookPreferenceSpecs.autoInputInterval
            else -> PreferenceSpec.string(key, restoredValue)
        }

    companion object {
        @JvmStatic
        fun coerceRestoreValue(key: String, rawValue: String): CoercedRestoreValue {
            return when (PrefRestoreTypeRegistry.typeOf(key)) {
                PrefValueType.BOOLEAN -> CoercedRestoreValue(
                    type = PrefValueType.BOOLEAN,
                    booleanValue = parseBooleanValue(rawValue),
                )

                PrefValueType.INT -> CoercedRestoreValue(
                    type = PrefValueType.INT,
                    intValue = rawValue.trim().toIntOrNull(),
                )

                PrefValueType.FLOAT -> CoercedRestoreValue(
                    type = PrefValueType.FLOAT,
                    floatValue = rawValue.trim().toFloatOrNull(),
                )

                PrefValueType.STRING -> CoercedRestoreValue(
                    type = PrefValueType.STRING,
                    stringValue = rawValue,
                )
            }
        }

        @JvmStatic
        fun parseBooleanValue(rawValue: String): Boolean? {
            return when (rawValue.trim().lowercase(Locale.ROOT)) {
                "1", "true", "yes", "y", "on" -> true
                "0", "false", "no", "n", "off" -> false
                else -> null
            }
        }
    }
}
