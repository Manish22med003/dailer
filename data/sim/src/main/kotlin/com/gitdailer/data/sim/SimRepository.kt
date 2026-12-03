package com.gitdailer.data.sim

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.hasPermission
import com.gitdailer.core.model.SimAccount
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Call-capable accounts (SIMs) keyed by their serialized [PhoneAccountHandle] identity — never by
 * list index (research pitfall #7).
 */
interface SimRepository {
    val accounts: StateFlow<List<SimAccount>>
    fun refresh()
    fun handleFor(simKey: String): PhoneAccountHandle?
    fun accountFor(handle: PhoneAccountHandle): SimAccount?
    fun accountForKey(simKey: String?): SimAccount?
    /** The user's system default for outgoing calls, or null when set to "ask every time". */
    fun defaultOutgoing(): SimAccount?
    /** Best region guess for number formatting: SIM country → network country → locale. */
    fun regionIso(simKey: String? = null): String
    fun isMultiSim(): Boolean = accounts.value.size > 1
}

@Singleton
class TelecomSimRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SimRepository {

    private val telecom = context.getSystemService(TelecomManager::class.java)
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val subscriptions = context.getSystemService(SubscriptionManager::class.java)
    private val handles = ConcurrentHashMap<String, PhoneAccountHandle>()
    private val _accounts = MutableStateFlow<List<SimAccount>>(emptyList())
    override val accounts: StateFlow<List<SimAccount>> = _accounts.asStateFlow()
    private var listening = false

    private val subscriptionListener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
        override fun onSubscriptionsChanged() = refresh()
    }

    init { refresh() }

    @SuppressLint("MissingPermission")
    override fun refresh() {
        if (!context.hasPermission(Manifest.permission.READ_PHONE_STATE) || telecom == null) {
            _accounts.value = emptyList()
            return
        }
        ensureListening()
        val subs: List<SubscriptionInfo> = runCatching { subscriptions?.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        val list = runCatching { telecom.callCapablePhoneAccounts }.getOrElse {
            AppLog.w("callCapablePhoneAccounts failed", it); emptyList()
        }.mapNotNull { handle ->
            val account: PhoneAccount? = runCatching { telecom.getPhoneAccount(handle) }.getOrNull()
            val subId = subscriptionIdFor(handle, subs)
            val sub = subs.firstOrNull { it.subscriptionId == subId }
            val tm = subId?.let { id -> runCatching { telephony?.createForSubscriptionId(id) }.getOrNull() }
            val key = SimAccount.keyOf(handle.componentName.flattenToString(), handle.id)
            handles[key] = handle
            SimAccount(
                componentName = handle.componentName.flattenToString(),
                handleId = handle.id,
                label = account?.label?.toString()?.takeIf { it.isNotBlank() }
                    ?: sub?.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: sub?.carrierName?.toString().orEmpty(),
                number = account?.address?.schemeSpecificPart?.takeIf { it.isNotBlank() },
                color = account?.highlightColor?.takeIf { it != 0 } ?: sub?.iconTint,
                slotIndex = sub?.simSlotIndex?.takeIf { it >= 0 },
                subscriptionId = subId,
                countryIso = (tm?.simCountryIso ?: sub?.countryIso)?.takeIf { it.isNotBlank() }?.uppercase(),
                carrierName = sub?.carrierName?.toString(),
                isRoaming = runCatching { tm?.isNetworkRoaming == true }.getOrDefault(false),
                supportsVideo = account?.hasCapabilities(PhoneAccount.CAPABILITY_VIDEO_CALLING) == true,
                isEmbedded = sub?.isEmbedded == true,
            )
        }.sortedWith(compareBy({ it.slotIndex ?: Int.MAX_VALUE }, { it.label }))
        _accounts.value = disambiguateLabels(list)
    }

    /** Two SIMs from the same carrier get "Carrier (SIM 1)" / "Carrier (SIM 2)". */
    private fun disambiguateLabels(list: List<SimAccount>): List<SimAccount> {
        val dupes = list.groupBy { it.label }.filterValues { it.size > 1 }.keys
        return list.map { a ->
            when {
                a.label.isBlank() -> a.copy(label = a.shortLabel())
                a.label in dupes && a.slotIndex != null -> a.copy(label = "${a.label} (SIM ${(a.slotIndex ?: 0) + 1})")
                else -> a
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun subscriptionIdFor(handle: PhoneAccountHandle, subs: List<SubscriptionInfo>): Int? {
        if (Build.VERSION.SDK_INT >= 30) {
            val id = runCatching { telephony?.getSubscriptionId(handle) }.getOrNull()
            if (id != null && id != SubscriptionManager.INVALID_SUBSCRIPTION_ID) return id
        }
        // Older platforms / OEMs: the handle id is either the subscription id or the ICCID.
        handle.id.toIntOrNull()?.let { asInt -> subs.firstOrNull { it.subscriptionId == asInt }?.let { return it.subscriptionId } }
        @Suppress("DEPRECATION")
        return subs.firstOrNull { runCatching { it.iccId }.getOrNull()?.let { iccid -> iccid.isNotEmpty() && handle.id.startsWith(iccid) } == true }?.subscriptionId
    }

    private fun ensureListening() {
        if (listening) return
        listening = runCatching {
            val sm = subscriptions ?: return
            if (Build.VERSION.SDK_INT >= 30) {
                sm.addOnSubscriptionsChangedListener(context.mainExecutor, subscriptionListener)
            } else {
                // API 29: the listener is bound to the calling thread's Looper, so register on the main thread.
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    @Suppress("DEPRECATION") runCatching { sm.addOnSubscriptionsChangedListener(subscriptionListener) }
                }
            }
            true
        }.getOrDefault(false)
    }

    override fun handleFor(simKey: String): PhoneAccountHandle? {
        if (handles.isEmpty()) refresh()
        return handles[simKey]
    }

    override fun accountFor(handle: PhoneAccountHandle): SimAccount? =
        accountForKey(SimAccount.keyOf(handle.componentName.flattenToString(), handle.id))

    override fun accountForKey(simKey: String?): SimAccount? {
        if (simKey == null) return null
        return _accounts.value.firstOrNull { it.key == simKey }
            // Call log rows may store only the handle id: match on id suffix.
            ?: _accounts.value.firstOrNull { simKey.endsWith("/" + it.handleId) }
    }

    @SuppressLint("MissingPermission")
    override fun defaultOutgoing(): SimAccount? {
        if (!context.hasPermission(Manifest.permission.READ_PHONE_STATE)) return null
        val handle = runCatching { telecom?.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL) }.getOrNull() ?: return null
        return accountFor(handle)
    }

    override fun regionIso(simKey: String?): String {
        val account = accountForKey(simKey) ?: _accounts.value.firstOrNull()
        account?.countryIso?.let { return it }
        telephony?.simCountryIso?.takeIf { it.isNotBlank() }?.let { return it.uppercase() }
        telephony?.networkCountryIso?.takeIf { it.isNotBlank() }?.let { return it.uppercase() }
        return Locale.getDefault().country.ifBlank { "US" }.uppercase()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SimModule {
    @Binds abstract fun sims(impl: TelecomSimRepository): SimRepository
}

@Module
@InstallIn(SingletonComponent::class)
object PhoneNumbersModule {
    @dagger.Provides @Singleton fun phoneNumbers(): com.gitdailer.core.phonenumber.PhoneNumbers = com.gitdailer.core.phonenumber.PhoneNumbers()
}
