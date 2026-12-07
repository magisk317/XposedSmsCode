package io.github.magisk317.smscode.di

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import io.github.magisk317.smscode.ui.home.AppConfigViewModel
import io.github.magisk317.smscode.ui.home.CloudBackupShellViewModel
import io.github.magisk317.smscode.ui.home.SettingsViewModel
import io.github.magisk317.smscode.ui.record.CodeRecordViewModel

val uiViewModelKoinModule = module {
    viewModelOf(::AppConfigViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::CloudBackupShellViewModel)
    viewModelOf(::CodeRecordViewModel)
}
