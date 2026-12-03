package com.gitdailer.core.common

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Default-dialer role state via [RoleManager] (API 29+, our minSdk). */
interface DialerRole {
    fun isAvailable(): Boolean
    fun isHeld(): Boolean
    /** Intent to request the role, or null if unavailable or already held. */
    fun requestIntent(): Intent?
}

@Singleton
class RoleManagerDialerRole @Inject constructor(
    @ApplicationContext private val context: Context,
) : DialerRole {
    private val roleManager: RoleManager? get() = context.getSystemService(RoleManager::class.java)

    override fun isAvailable(): Boolean = roleManager?.isRoleAvailable(RoleManager.ROLE_DIALER) == true
    override fun isHeld(): Boolean = isAvailable() && roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
    override fun requestIntent(): Intent? {
        val rm = roleManager ?: return null
        if (!rm.isRoleAvailable(RoleManager.ROLE_DIALER) || rm.isRoleHeld(RoleManager.ROLE_DIALER)) return null
        return rm.createRequestRoleIntent(RoleManager.ROLE_DIALER)
    }
}
