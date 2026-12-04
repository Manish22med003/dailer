package com.gitdailer.telecom

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.common.di.IoDispatcher
import com.gitdailer.core.common.hasPermission
import com.gitdailer.core.model.PlaceCallResult
import com.gitdailer.core.model.SimAccount
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.local.SimPreferenceRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.telecom.core.SimResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only place outgoing calls are started. Emergency numbers short-circuit every check,
 * preference and prompt and go straight to Telecom.
 */
@Singleton
class CallPlacer @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val sims: SimRepository,
    private val simPrefs: SimPreferenceRepository,
    private val settings: SettingsRepository,
    private val numbers: PhoneNumbers,
    private val groups: com.gitdailer.data.contacts.ContactGroups,
    private val contacts: com.gitdailer.data.contacts.ContactsRepository,
) {
    private val telecom get() = context.getSystemService(TelecomManager::class.java)
    private val lastUsed by lazy { context.getSharedPreferences("last_sim", Context.MODE_PRIVATE) }

    fun isEmergency(number: String): Boolean = number.isNotBlank() && runCatching {
        context.getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true
    }.getOrDefault(false)

    /**
     * @param simKey explicit SIM choice (from the SIM sheet or a per-call chooser).
     * @param contactLookupKey enables the per-contact SIM preference.
     * @param rememberChoice store [simKey] as this number's preference.
     */
    suspend fun place(
        number: String,
        simKey: String? = null,
        contactLookupKey: String? = null,
        rememberChoice: Boolean = false,
    ): PlaceCallResult = withContext(io) {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return@withContext PlaceCallResult.Failed("empty")
        if (!context.hasPermission(Manifest.permission.CALL_PHONE)) return@withContext PlaceCallResult.PermissionRequired
        if (isEmergency(trimmed)) return@withContext send(Uri.fromParts(PhoneAccount.SCHEME_TEL, trimmed, null), null)

        val decision = resolveSim(trimmed, simKey, contactLookupKey)
        when (decision) {
            null -> {
                // No call-capable account we can see (no SIM / permission). Let Telecom decide.
                val hasAny = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    runCatching { telecom?.callCapablePhoneAccounts?.isNotEmpty() == true }.getOrDefault(false)
                if (hasAny) send(Uri.fromParts(PhoneAccount.SCHEME_TEL, trimmed, null), null) else PlaceCallResult.NoCallCapableAccount
            }
            SimResolver.Decision.NoAccount -> PlaceCallResult.NoCallCapableAccount
            is SimResolver.Decision.Ask -> PlaceCallResult.SimSelectionRequired(decision.accounts, decision.suggested)
            is SimResolver.Decision.Use -> {
                val key = numberKey(trimmed)
                if (rememberChoice && simKey != null) runCatching { simPrefs.setForNumber(key, simKey) }
                val r = send(Uri.fromParts(PhoneAccount.SCHEME_TEL, trimmed, null), decision.account)
                if (r == PlaceCallResult.Placed) lastUsed.edit().putString(key, decision.account.key).apply()
                r
            }
        }
    }

    /** Runs the SIM preference chain without placing a call; null when no accounts are visible. */
    suspend fun resolveSim(number: String, simKey: String? = null, contactLookupKey: String? = null): SimResolver.Decision? = withContext(io) {
        sims.refresh()
        val accounts = sims.accounts.value
        if (accounts.isEmpty()) return@withContext null
        val key = numberKey(number)
        SimResolver.resolve(
            SimResolver.Inputs(
                accounts = accounts,
                explicitKey = simKey,
                numberPreferenceKey = runCatching { simPrefs.forNumber(key) }.getOrNull(),
                contactPreferenceKey = contactLookupKey?.let { runCatching { simPrefs.forContact(it) }.getOrNull() },
                groupPreferenceKey = runCatching {
                    val lk = contactLookupKey ?: contacts.lookupNumber(number)?.takeUnless { it.isWork }?.lookupKey
                    lk?.let { simPrefs.forGroups(groups.groupIdsOf(it)) }
                }.getOrNull(),
                lastUsedKey = lastUsed.getString(key, null),
                rememberLastSim = settings.behaviourNow().rememberLastSim,
                systemDefaultKey = sims.defaultOutgoing()?.key,
                numberRegion = numbers.regionOf(number, sims.regionIso(null)),
            ),
        )
    }

    /** Calls voicemail for the SIM (Telecom resolves the carrier's voicemail number). */
    suspend fun placeVoicemail(simKey: String? = null): PlaceCallResult = withContext(io) {
        if (!context.hasPermission(Manifest.permission.CALL_PHONE)) return@withContext PlaceCallResult.PermissionRequired
        val accounts = sims.accounts.value
        val account = sims.accountForKey(simKey) ?: sims.defaultOutgoing() ?: accounts.singleOrNull()
        if (account == null && accounts.size > 1) return@withContext PlaceCallResult.SimSelectionRequired(accounts, null)
        send(Uri.fromParts(PhoneAccount.SCHEME_VOICEMAIL, "", null), account)
    }

    fun hasVoicemail(simKey: String? = null): Boolean = runCatching {
        val handle = simKey?.let { sims.handleFor(it) } ?: sims.defaultOutgoing()?.let { sims.handleFor(it.key) }
        @Suppress("MissingPermission")
        val num = if (handle != null) telecom?.getVoiceMailNumber(handle) else null
        !num.isNullOrBlank()
    }.getOrDefault(false)

    private fun send(uri: Uri, account: SimAccount?): PlaceCallResult = try {
        val extras = Bundle()
        account?.let { a -> sims.handleFor(a.key)?.let { extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) } }
        @Suppress("MissingPermission")
        telecom?.placeCall(uri, extras) ?: return PlaceCallResult.Failed("telecom unavailable")
        PlaceCallResult.Placed
    } catch (e: SecurityException) {
        AppLog.w("placeCall denied", e); PlaceCallResult.PermissionRequired
    } catch (e: Exception) {
        AppLog.e("placeCall failed", e); PlaceCallResult.Failed(e.javaClass.simpleName)
    }

    /** MMI/USSD codes typed on the keypad (e.g. *#06#) are handed to Telecom as-is. */
    fun handleMmi(code: String): Boolean = runCatching {
        @Suppress("MissingPermission")
        telecom?.handleMmi(code) == true
    }.getOrDefault(false)

    private fun numberKey(n: String): String = n.filter { it.isDigit() }.let { if (it.length > 9) it.takeLast(9) else it }
}
