package com.gitdailer.feature.settings.backup

import com.gitdailer.core.common.CloudBackupProvider
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Drive backup is bound only when the app is built with the data:drive module. */
@Module
@InstallIn(SingletonComponent::class)
abstract class CloudBackupModule {
    @BindsOptionalOf abstract fun cloudBackup(): CloudBackupProvider
}
