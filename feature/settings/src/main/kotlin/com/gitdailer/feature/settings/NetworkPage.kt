package com.gitdailer.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gitdailer.core.designsystem.component.DialerRow
import com.gitdailer.core.designsystem.component.GroupedSection
import com.gitdailer.core.designsystem.component.RowSeparator
import com.gitdailer.core.designsystem.component.SectionHeader
import com.gitdailer.core.designsystem.component.SettingsIcon
import com.gitdailer.core.designsystem.component.SettingsNavRow
import com.gitdailer.core.designsystem.icon.DialerIcons
import com.gitdailer.core.designsystem.theme.DialerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** What one SIM's network looks like right now, read from public TelephonyManager APIs (no root, nothing uploaded). */
internal data class SimNetwork(
    val name: String,
    val carrier: String?,
    val calls: NetworkLabels.Calls,
    val data: String?,
    val bars: Int?,
    val dbm: Int?,
    val roaming: Boolean,
)

/** Pure label rules, unit-tested. */
internal object NetworkLabels {
    enum class Calls { VONR, VOLTE, WIFI, CIRCUIT_3G, CIRCUIT_2G, NONE }

    fun calls(voiceType: Int): Calls = when (voiceType) {
        TelephonyManager.NETWORK_TYPE_NR -> Calls.VONR
        TelephonyManager.NETWORK_TYPE_LTE -> Calls.VOLTE
        TelephonyManager.NETWORK_TYPE_IWLAN -> Calls.WIFI
        TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_TD_SCDMA -> Calls.CIRCUIT_3G
        TelephonyManager.NETWORK_TYPE_GSM, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT -> Calls.CIRCUIT_2G
        else -> Calls.NONE
    }

    /** 5G shown by the status bar on a 4G anchor ("NSA") counts as 5G, as people see it. */
    fun data(dataType: Int, override5g: Boolean): String? = when {
        override5g || dataType == TelephonyManager.NETWORK_TYPE_NR -> "5G"
        dataType == TelephonyManager.NETWORK_TYPE_LTE -> "4G"
        dataType == TelephonyManager.NETWORK_TYPE_IWLAN -> "Wi-Fi"
        calls(dataType) == Calls.CIRCUIT_3G -> "3G"
        calls(dataType) == Calls.CIRCUIT_2G -> "2G"
        else -> null
    }
}

@SuppressLint("MissingPermission")
internal suspend fun readNetworks(context: Context): List<SimNetwork>? = withContext(Dispatchers.Default) {
    val sm = context.getSystemService(SubscriptionManager::class.java)
    val base = context.getSystemService(TelephonyManager::class.java)
    val subs = try { sm.activeSubscriptionInfoList.orEmpty() } catch (e: SecurityException) { return@withContext null }
    subs.map { info ->
        val tm = base.createForSubscriptionId(info.subscriptionId)
        val voice = runCatching { tm.voiceNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
        val dataType = runCatching { tm.dataNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
        val signal = runCatching { tm.signalStrength }.getOrNull()
        SimNetwork(
            name = info.displayName?.toString() ?: "SIM ${info.simSlotIndex + 1}",
            carrier = tm.networkOperatorName?.takeIf { it.isNotBlank() } ?: info.carrierName?.toString(),
            calls = NetworkLabels.calls(voice),
            data = NetworkLabels.data(dataType, is5gIcon(tm)),
            bars = signal?.level,
            dbm = signal?.cellSignalStrengths?.firstOrNull()?.dbm?.takeIf { it in -150..-20 },
            roaming = runCatching { tm.isNetworkRoaming }.getOrDefault(false),
        )
    }
}

/** On Android 12+, asks once whether the status bar shows 5G (NSA / 5G+). */
@SuppressLint("MissingPermission")
private suspend fun is5gIcon(tm: TelephonyManager): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    return withTimeoutOrNull(1_500) {
        suspendCancellableCoroutine { cont ->
            val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
            val cb = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
                    runCatching { tm.unregisterTelephonyCallback(this) }
                    val o = info.overrideNetworkType
                    if (cont.isActive) cont.resume(o == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA || o == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED)
                }
            }
            try { tm.registerTelephonyCallback(exec, cb) } catch (e: Exception) { if (cont.isActive) cont.resume(false) }
            cont.invokeOnCancellation { runCatching { tm.unregisterTelephonyCallback(cb) }; exec.shutdown() }
        }
    } ?: false
}

@Composable
internal fun NetworkPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val sims by produceState<List<SimNetwork>?>(emptyList(), refresh) { value = readNetworks(context) }
    SettingsPageFrame(stringResource(R.string.network_title), onBack) {
        val list = sims
        if (list == null) {
            item { Footnote(stringResource(R.string.network_no_permission)) }
            return@SettingsPageFrame
        }
        if (list.isEmpty()) item { Footnote(stringResource(R.string.network_no_sim)) }
        list.forEach { s ->
            item { SectionHeader(s.name) }
            item {
                GroupedSection {
                    ValueRow(stringResource(R.string.network_carrier), DialerIcons.Sim, s.carrier ?: "—")
                    RowSeparator(inset = 60.dp)
                    ValueRow(stringResource(R.string.network_calls), DialerIcons.Call, stringResource(when (s.calls) {
                        NetworkLabels.Calls.VONR -> R.string.network_calls_vonr
                        NetworkLabels.Calls.VOLTE -> R.string.network_calls_volte
                        NetworkLabels.Calls.WIFI -> R.string.network_calls_wifi
                        NetworkLabels.Calls.CIRCUIT_3G -> R.string.network_calls_3g
                        NetworkLabels.Calls.CIRCUIT_2G -> R.string.network_calls_2g
                        NetworkLabels.Calls.NONE -> R.string.network_calls_none
                    }))
                    RowSeparator(inset = 60.dp)
                    ValueRow(stringResource(R.string.network_data), DialerIcons.Wifi, s.data ?: "—")
                    RowSeparator(inset = 60.dp)
                    ValueRow(stringResource(R.string.network_signal), DialerIcons.Dashboard,
                        listOfNotNull(s.bars?.let { stringResource(R.string.network_bars, it) }, s.dbm?.let { "$it dBm" }).joinToString(" · ").ifEmpty { "—" })
                    RowSeparator(inset = 60.dp)
                    ValueRow(stringResource(R.string.network_roaming), DialerIcons.Location, stringResource(if (s.roaming) R.string.network_yes else R.string.network_no))
                }
            }
        }
        item { SectionHeader("") }
        item { GroupedSection { SettingsNavRow(stringResource(R.string.network_refresh), { refresh++ }, DialerIcons.Restore, SettingsBlue) } }
    }
}

@Composable
private fun ValueRow(title: String, icon: ImageVector, value: String) {
    DialerRow(androidx.compose.ui.text.AnnotatedString(title),
        leading = { SettingsIcon(icon, DialerTheme.colors.accent) },
        trailing = { Text(value, style = DialerTheme.typography.callout, color = DialerTheme.colors.textSecondary, maxLines = 1) })
}
