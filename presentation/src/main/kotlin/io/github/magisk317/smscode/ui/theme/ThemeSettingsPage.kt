package io.github.magisk317.smscode.ui.theme

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.smscode.ui.home.SettingsViewModel
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.preference.ThemeDetailAppearance
import io.github.magisk317.uikit.preference.ThemeDetailColor
import io.github.magisk317.uikit.preference.ThemeDetailLanguage
import io.github.magisk317.uikit.preference.ThemeDetailNavigation
import io.github.magisk317.uikit.preference.ThemeDetailPage
import io.github.magisk317.uikit.theme.MagiskThemeMode
import io.github.magisk317.uikit.theme.UiKitColorSpec
import io.github.magisk317.uikit.theme.UiKitLayoutScale
import io.github.magisk317.uikit.theme.UiKitPaletteStyle
import io.github.magisk317.uikit.theme.UiKitStyle

/**
 * Theme-details screen: the shared [ThemeDetailPage] composition (group order,
 * copy and chrome live in magisk-ui-kit, identical to MiPush and
 * xinyi-relay) with this module's persisted settings adapted into the specs.
 * No badges row here: the bottom nav ships no badge provider.
 */
@Composable
fun ThemeSettingsPage(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val themeState by viewModel.themeState.collectAsStateWithLifecycle()

    // Tag set mirrors presentation/src/main/res/xml/locales_config.xml (the
    // platform per-app-locale allow-list already declared on <application>).
    val languageTags = remember { listOf("", "en", "zh-CN", "zh-TW", "ru") }
    val selectedLanguage = remember {
        val current = AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag().orEmpty()
        languageTags.indexOfFirst { it == current }.coerceAtLeast(0)
    }

    ThemeDetailPage(
        onBack = onBack,
        appearance = ThemeDetailAppearance(
            themeMode = MagiskThemeMode.fromValue(themeState.mode),
            onThemeModeChange = viewModel::setThemeMode,
            uiKitStyle = UiKitStyle.fromValue(themeState.uiKitStyle),
            onUiKitStyleChange = viewModel::setUiKitStyle,
            layoutScale = UiKitLayoutScale.fromValue(themeState.layoutScale),
            onLayoutScaleChange = viewModel::setLayoutScale,
        ),
        language = ThemeDetailLanguage(
            options = listOf(
                stringResource(UiKitR.string.uikit_language_follow_system),
                stringResource(UiKitR.string.uikit_language_en),
                stringResource(UiKitR.string.uikit_language_zh_cn),
                stringResource(UiKitR.string.uikit_language_zh_tw),
                stringResource(UiKitR.string.uikit_language_ru),
            ),
            selectedIndex = selectedLanguage,
            onSelect = { index ->
                // Picking the system language explicitly may leave the effective locale unchanged.
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTags[index]))
            },
        ),
        color = ThemeDetailColor(
            monetEnabled = themeState.monetEnabled,
            onMonetEnabledChange = viewModel::setMonetEnabled,
            paletteStyle = UiKitPaletteStyle.fromValue(themeState.paletteStyle),
            onPaletteStyleChange = viewModel::setPaletteStyle,
            colorSpec = UiKitColorSpec.fromValue(themeState.colorSpec),
            onColorSpecChange = viewModel::setColorSpec,
            surfaceBlur = themeState.surfaceBlur,
            onSurfaceBlurChange = viewModel::setSurfaceBlurEnabled,
            dynamicColor = themeState.dynamicColor,
            onDynamicColorChange = viewModel::setDynamicColorEnabled,
            accentColorArgb = themeState.accentColor,
            onAccentColorChange = viewModel::setAccentColor,
        ),
        navigation = ThemeDetailNavigation(
            floatingBottomBar = themeState.floatingBottomBar,
            onFloatingBottomBarChange = viewModel::setFloatingBottomBarEnabled,
            bottomBarBlur = themeState.bottomBarBlur,
            onBottomBarBlurChange = viewModel::setBottomBarBlurEnabled,
            bottomBarBackdrop = themeState.bottomBarBackdrop,
            onBottomBarBackdropChange = viewModel::setBottomBarBackdropEnabled,
        ),
    )
}
