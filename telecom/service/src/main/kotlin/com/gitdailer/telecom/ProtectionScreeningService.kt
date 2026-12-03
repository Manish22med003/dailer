package com.gitdailer.telecom

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import com.gitdailer.core.common.AppLog
import com.gitdailer.core.model.RuleAction
import com.gitdailer.core.phonenumber.PhoneNumbers
import com.gitdailer.data.calllog.CallLogRepository
import com.gitdailer.data.contacts.ContactsRepository
import com.gitdailer.data.local.RulesRepository
import com.gitdailer.data.preferences.SettingsRepository
import com.gitdailer.data.sim.SimRepository
import com.gitdailer.core.model.CallType
import com.gitdailer.domain.protection.CallFacts
import com.gitdailer.domain.protection.ProtectionEngine
import com.gitdailer.domain.protection.Verdict
import com.gitdailer.domain.protection.Verification
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import javax.inject.Inject

/**
 * Local protection. Must answer within Telecom's 5 s budget, so the evaluation is capped at
 * [BUDGET_MS] and every failure allows the call (fail open). Never touches the network.
 */
@AndroidEntryPoint
class ProtectionScreeningService : CallScreeningService() {
    @Inject lateinit var contacts: ContactsRepository
    @Inject lateinit var callLog: CallLogRepository
    @Inject lateinit var rules: RulesRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var sims: SimRepository
    @Inject lateinit var numbers: PhoneNumbers
    @Inject lateinit var verdicts: ProtectionVerdictCache

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) { respond(details, null); return }
        scope.launch {
            val verdict = try { withTimeoutOrNull(BUDGET_MS) { evaluate(details) } } catch (e: Exception) { AppLog.e("screening failed", e); null }
            respond(details, verdict)
        }
    }

    private suspend fun evaluate(d: Call.Details): Verdict {
        val number = d.handle?.schemeSpecificPart.orEmpty()
        val hidden = d.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || number.isBlank()
        val region = sims.regionIso(d.accountHandle?.let { sims.accountFor(it)?.key })
        val now = System.currentTimeMillis()
        val history = if (hidden) emptyList() else runCatching { callLog.historyFor(number, scan = 500) }.getOrDefault(emptyList())
        val contact = if (hidden) null else runCatching { contacts.lookupNumber(number) }.getOrNull()
        val reported = !hidden && runCatching { rules.reportsNow().any { numbers.isSameNumber(it.number, number, region) } }.getOrDefault(false)
        val facts = CallFacts(
            number = number,
            e164 = if (hidden) null else numbers.toE164(number, region),
            isHidden = hidden,
            isEmergency = !hidden && runCatching { getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true }.getOrDefault(false),
            inContacts = contact != null,
            isFavourite = contact?.starred == true,
            recentOutgoing = history.any { it.type == CallType.OUTGOING && now - it.date < RECENT_OUTGOING_MS },
            reportedByUser = reported,
            verification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) when (d.callerNumberVerificationStatus) {
                Connection.VERIFICATION_STATUS_PASSED -> Verification.PASSED
                Connection.VERIFICATION_STATUS_FAILED -> Verification.FAILED
                else -> Verification.NOT_VERIFIED
            } else Verification.NOT_VERIFIED,
            recentShortCalls = history.count { now - it.date < 3_600_000L && (it.type == CallType.MISSED || it.durationSeconds < 10) },
            hasCalledBefore = history.isNotEmpty(),
            minuteOfDay = LocalTime.now().let { it.hour * 60 + it.minute },
        )
        val verdict = ProtectionEngine.evaluate(facts, rules.rulesNow(), settings.protectionNow())
        verdicts.put(number, verdict)
        return verdict
    }

    private fun respond(d: Call.Details, v: Verdict?) {
        val r = CallResponse.Builder()
        when (v?.action) {
            RuleAction.BLOCK -> r.setDisallowCall(true).setRejectCall(true).setSkipNotification(true).setSkipCallLog(false)
            RuleAction.SILENCE -> r.setSilenceCall(true)
            else -> Unit
        }
        try { respondToCall(d, r.build()) } catch (e: Exception) { AppLog.e("respondToCall failed", e) }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private companion object {
        const val BUDGET_MS = 3_500L
        const val RECENT_OUTGOING_MS = 7L * 24 * 3_600_000L
    }
}
