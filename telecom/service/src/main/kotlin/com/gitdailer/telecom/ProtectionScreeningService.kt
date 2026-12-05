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
import com.gitdailer.domain.protection.LineType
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
    @Inject lateinit var assistant: com.gitdailer.core.common.AssistantRoutingSource
    @Inject lateinit var callStore: CallStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun lineType(name: String?): LineType = when (name) {
        "MOBILE", "FIXED_LINE_OR_MOBILE" -> LineType.MOBILE
        "FIXED_LINE" -> LineType.FIXED
        "TOLL_FREE" -> LineType.TOLL_FREE
        "PREMIUM_RATE" -> LineType.PREMIUM_RATE
        "SHARED_COST" -> LineType.SHARED_COST
        "VOIP" -> LineType.VOIP
        else -> LineType.UNKNOWN
    }

    /** Same national number except the last two digits as one of this phone's SIMs: classic neighbour spoofing. */
    private fun looksLikeOwn(number: String, region: String): Boolean {
        val theirs = numbers.nationalDigits(number, region) ?: return false
        if (theirs.length < 8) return false
        return sims.accounts.value.mapNotNull { it.number?.let { n -> numbers.nationalDigits(n, region) } }.any { own ->
            own != theirs && own.length == theirs.length && own.dropLast(2) == theirs.dropLast(2)
        }
    }

    private suspend fun samePrefixReports(number: String, region: String): Int {
        val theirs = numbers.nationalDigits(number, region)?.takeIf { it.length >= 8 } ?: return 0
        return runCatching {
            rules.reportsNow().count { r ->
                val d = numbers.nationalDigits(r.number, region)
                d != null && d != theirs && d.length >= 8 && d.take(7) == theirs.take(7)
            }
        }.getOrDefault(0)
    }

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) { respond(details, null); return }
        scope.launch {
            var toAssistant = false
            val verdict = try { withTimeoutOrNull(BUDGET_MS) { evaluate(details) { toAssistant = it } } } catch (e: Exception) { AppLog.e("screening failed", e); null }
            respond(details, verdict, toAssistant && verdict != null)
        }
    }

    private suspend fun evaluate(d: Call.Details, onAssistant: (Boolean) -> Unit): Verdict {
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
            calledInLast3Min = history.any { now - it.date in 0..180_000L },
            minuteOfDay = LocalTime.now().let { it.hour * 60 + it.minute },
            lineType = if (hidden) LineType.UNKNOWN else lineType(numbers.lineTypeName(number, region)),
            isInternational = !hidden && numbers.isInternational(number, region),
            looksLikeOwnNumber = !hidden && contact == null && looksLikeOwn(number, region),
            reportsSamePrefix = if (hidden) 0 else samePrefixReports(number, region),
            unansweredBefore = history.count { it.type == CallType.MISSED || it.type == CallType.REJECTED },
            realConversations = history.count { (it.type == CallType.INCOMING || it.type == CallType.OUTGOING) && it.durationSeconds >= 30 },
        )
        val verdict = ProtectionEngine.evaluate(facts, rules.rulesNow(), settings.protectionNow())
        verdicts.put(number, verdict)
        // Call assistant routing: one isolated check, only for calls that would ring anyway. Switches off = vc4 behaviour.
        if (verdict.action == RuleAction.ALLOW || verdict.action == RuleAction.WARN) runCatching {
            val f = com.gitdailer.core.common.RoutingFacts(
                simKey = d.accountHandle?.let { sims.accountFor(it)?.key }, hidden = hidden, emergency = facts.isEmergency,
                favourite = facts.isFavourite, alwaysRing = verdict.primaryReason?.code == com.gitdailer.core.model.ReasonCode.USER_ALLOW_RULE,
                inContacts = facts.inContacts, seenBefore = facts.hasCalledBefore, inCall = callStore.state.value.hasCalls,
            )
            onAssistant(com.gitdailer.core.common.AssistantRouting.shouldRedirect(assistant.switchesNow(), f))
        }.onFailure { AppLog.w("assistant routing skipped", it) }
        return verdict
    }

    private fun respond(d: Call.Details, v: Verdict?, toAssistant: Boolean = false) {
        val r = CallResponse.Builder()
        // Declined calls go to the operator's busy forwarding, i.e. the AI assistant. Still logged in Recents.
        if (toAssistant) r.setDisallowCall(true).setRejectCall(true).setSkipNotification(true).setSkipCallLog(false)
        else when (v?.action) {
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
