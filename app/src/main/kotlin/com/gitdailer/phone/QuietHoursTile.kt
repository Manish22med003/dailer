package com.gitdailer.phone

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.gitdailer.core.common.di.ApplicationScope
import com.gitdailer.data.preferences.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Quick Settings tile: quiet hours on/off without opening the app. */
@AndroidEntryPoint
class QuietHoursTile : TileService() {
    @Inject lateinit var settings: SettingsRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { render(settings.protectionNow().quietHoursEnabled) }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            settings.updateProtection { it.copy(quietHoursEnabled = !it.quietHoursEnabled) }
            render(settings.protectionNow().quietHoursEnabled)
        }
    }

    private fun render(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = getString(if (on) R.string.tile_on else R.string.tile_off)
        tile.updateTile()
    }
}
