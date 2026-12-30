@file:OptIn(org.koin.core.annotation.KoinExperimentalAPI::class)

package io.github.magisk317.smscode.di

import android.app.Application
import io.github.magisk317.smscode.runtime.bridge.UiBackupAccess
import io.github.magisk317.smscode.runtime.bridge.UiCloudBackupAccess
import io.github.magisk317.smscode.runtime.bridge.UiCodeRecordAccess
import io.github.magisk317.smscode.runtime.bridge.UiNotificationAccess
import io.github.magisk317.smscode.runtime.bridge.UiStorageAccess
import io.github.magisk317.smscode.runtime.bridge.UiStoreAccess
import org.junit.jupiter.api.Test
import org.koin.test.verify.verify

class UiViewModelKoinModuleCheckTest {
    @Test
    fun uiViewModelsDeclareEveryConstructorDependency() {
        uiViewModelKoinModule.verify(
            extraTypes = listOf(
                Application::class,
                UiBackupAccess::class,
                UiCloudBackupAccess::class,
                UiCodeRecordAccess::class,
                UiNotificationAccess::class,
                UiStorageAccess::class,
                UiStoreAccess::class,
            ),
        )
    }
}
