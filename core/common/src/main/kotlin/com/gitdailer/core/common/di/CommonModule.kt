package com.gitdailer.core.common.di

import com.gitdailer.core.common.DialerRole
import com.gitdailer.core.common.RoleManagerDialerRole
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class CommonModule {
    @Binds abstract fun dialerRole(impl: RoleManagerDialerRole): DialerRole
}
