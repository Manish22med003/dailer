package com.gitdailer.feature.calls.stats

import com.gitdailer.core.ai.heads.HeadsGuardrails
import com.gitdailer.core.model.CallType
import com.gitdailer.data.calllog.stats.HistoryQuery
import com.gitdailer.data.calllog.stats.QueryIntent
import com.gitdailer.data.calllog.stats.StatsPeriod
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HeadsQueryTest {
    @Test fun mapsEveryField() {
        val q = HeadsGuardrails.Query("COUNT", "DAY", -1, "Mummy", "INCOMING", 300, 600).toHistoryQuery()
        assertThat(q).isEqualTo(HistoryQuery(QueryIntent.COUNT, StatsPeriod.DAY, -1, "Mummy", CallType.INCOMING, 300, 600, confident = true))
    }

    @Test fun noPeriodMeansWholeLog() {
        assertThat(HeadsGuardrails.Query("LONGEST", null, 0, null, null, null, null).toHistoryQuery())
            .isEqualTo(HistoryQuery(QueryIntent.LONGEST, null, 0, null, null, null, null, confident = true))
    }

    @Test fun unknownValuesAreDropped() {
        assertThat(HeadsGuardrails.Query("NONE", null, 0, null, null, null, null).toHistoryQuery()).isNull()
        assertThat(HeadsGuardrails.Query("COUNT", "DECADE", 0, null, null, null, null).toHistoryQuery()).isNull()
        assertThat(HeadsGuardrails.Query("COUNT", null, 0, null, "BLOCKED", null, null).toHistoryQuery()).isNull()
    }
}
