package com.gitdailer.feature.calls.stats

import com.gitdailer.core.ai.heads.HeadsGuardrails
import com.gitdailer.core.model.CallType
import com.gitdailer.data.calllog.stats.HistoryQuery
import com.gitdailer.data.calllog.stats.QueryIntent
import com.gitdailer.data.calllog.stats.StatsPeriod

/** The heads model's query as the app's [HistoryQuery] (the same fields HistoryQueryParser.aiPrompt asks for); null if any value is unknown. */
internal fun HeadsGuardrails.Query.toHistoryQuery(): HistoryQuery? {
    val intent = QueryIntent.entries.firstOrNull { it.name == intent } ?: return null
    val period = period?.let { p -> StatsPeriod.entries.firstOrNull { it.name == p } ?: return null }
    val type = type?.let { t -> CallType.entries.firstOrNull { it.name == t }?.takeIf { it in TYPES } ?: return null }
    return HistoryQuery(intent, period, if (period == null) 0 else offset.coerceAtMost(0), person, type, minSeconds, maxSeconds, confident = true)
}

private val TYPES = setOf(CallType.INCOMING, CallType.OUTGOING, CallType.MISSED, CallType.REJECTED)
