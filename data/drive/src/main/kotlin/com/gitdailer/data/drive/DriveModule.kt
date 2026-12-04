package com.gitdailer.data.drive

import com.gitdailer.core.common.CloudBackupProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DriveModule {
    @Binds abstract fun provider(impl: DriveBackupProvider): CloudBackupProvider
}
