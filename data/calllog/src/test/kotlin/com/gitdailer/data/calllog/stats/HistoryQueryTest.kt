package com.gitdailer.data.calllog.stats

import com.gitdailer.core.model.CallType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryQueryTest {
    private val names = listOf("Mom", "Rahul Sharma", "Office")
    private fun p(q: String) = HistoryQueryParser.parse(q, names)

    @Test fun topByCalls_lastMonth() {
        val q = p("Who did I call the most last month?")
        assertThat(q.intent).isEqualTo(QueryIntent.TOP_BY_CALLS)
        assertThat(q.period).isEqualTo(StatsPeriod.MONTH)
        assertThat(q.offset).isEqualTo(-1)
    }

    @Test fun topByTalkTime() {
        assertThat(p("who do I talk to most this year").intent).isEqualTo(QueryIntent.TOP_BY_TIME)
        assertThat(p("top callers by minutes").intent).isEqualTo(QueryIntent.TOP_BY_TIME)
    }

    @Test fun missedYesterday() {
        val q = p("missed calls yesterday")
        assertThat(q.type).isEqualTo(CallType.MISSED)
        assertThat(q.period).isEqualTo(StatsPeriod.DAY)
        assertThat(q.offset).isEqualTo(-1)
        assertThat(q.intent).isEqualTo(QueryIntent.LIST)
    }

    @Test fun talkTimeWithPerson_byFirstName() {
        val q = p("How long did I talk to Rahul this week")
        assertThat(q.intent).isEqualTo(QueryIntent.TALK_TIME)
        assertThat(q.person).isEqualTo("Rahul Sharma")
        assertThat(q.period).isEqualTo(StatsPeriod.WEEK)
    }

    @Test fun durationFilters() {
        assertThat(p("calls longer than 10 minutes").minSeconds).isEqualTo(600)
        assertThat(p("calls under 30 sec with office").maxSeconds).isEqualTo(30)
        assertThat(p("calls over 1.5 hours").minSeconds).isEqualTo(5400)
    }

    @Test fun durationFilter_isAListNotATalkTimeTotal() {
        assertThat(p("Calls longer than 30 minutes").intent).isEqualTo(QueryIntent.LIST)
        assertThat(p("calls under 5 minutes with Mom").intent).isEqualTo(QueryIntent.LIST)
        assertThat(p("how many calls longer than 30 minutes").intent).isEqualTo(QueryIntent.COUNT)
        // Without a comparison, "minutes" still asks for talk time, and an explicit question still wins.
        assertThat(p("minutes with Mom this month").intent).isEqualTo(QueryIntent.TALK_TIME)
        assertThat(p("how long did I talk on calls over 30 minutes").intent).isEqualTo(QueryIntent.TALK_TIME)
    }

    @Test fun commonWords_doNotPickAContactByFirstName() {
        val odd = listOf("The Plumber", "Call Centre", "Most Wanted", "Week Planner", "Mom")
        assertThat(HistoryQueryParser.parse("who did I talk to the most", odd).person).isNull()
        assertThat(HistoryQueryParser.parse("missed calls this week", odd).person).isNull()
        // The full label still matches, and so do ordinary first names.
        assertThat(HistoryQueryParser.parse("how long did I talk to the plumber", odd).person).isEqualTo("The Plumber")
        assertThat(p("calls with rahul").person).isEqualTo("Rahul Sharma")
    }

    @Test fun runner_countsTalkCallsBeyondTheListPage() {
        val zone = ZoneId.of("UTC")
        val calls = (1..80).map { StatCall(it * 1000L, "m", "Mom", "+1", if (it % 4 == 0) CallType.MISSED else CallType.OUTGOING, if (it % 4 == 0) 0 else 60) }
        val a = HistoryQueryRunner.run(HistoryQuery(QueryIntent.TALK_TIME), calls, 100_000L, zone)
        assertThat(a.calls).hasSize(50)
        assertThat(a.count).isEqualTo(80)
        assertThat(a.talkCalls).isEqualTo(60)
        assertThat(a.talkSeconds).isEqualTo(3600)
    }

    @Test fun countAndLast() {
        assertThat(p("how many calls did mom make today").intent).isEqualTo(QueryIntent.COUNT)
        assertThat(p("when did I last speak to Mom").intent).isEqualTo(QueryIntent.LAST_CALL)
        assertThat(p("longest call this month").intent).isEqualTo(QueryIntent.LONGEST)
    }

    @Test fun gibberish_isNotConfident() { assertThat(p("banana").confident).isFalse() }

    @Test fun aiJson_parses() {
        val q = HistoryQueryParser.fromAiJson("""{"intent":"TALK_TIME","period":"MONTH","offset":-1,"person":"rahul","type":null,"min_minutes":5}""", names)!!
        assertThat(q.intent).isEqualTo(QueryIntent.TALK_TIME)
        assertThat(q.person).isEqualTo("Rahul Sharma")
        assertThat(q.minSeconds).isEqualTo(300)
        assertThat(HistoryQueryParser.fromAiJson("not json", names)).isNull()
    }

    @Test fun runner_filtersAndRanks() {
        val zone = ZoneId.of("UTC")
        fun at(d: Int, h: Int = 10) = LocalDateTime.of(2026, 12, d, h, 0).atZone(zone).toInstant().toEpochMilli()
        val now = at(4, 15)
        val calls = listOf(
            StatCall(at(4), "m", "Mom", "+1", CallType.OUTGOING, 900),
            StatCall(at(3), "m", "Mom", "+1", CallType.INCOMING, 60),
            StatCall(at(3), "r", "Rahul Sharma", "+2", CallType.MISSED, 0),
            StatCall(at(2), "r", "Rahul Sharma", "+2", CallType.OUTGOING, 1200),
            StatCall(at(1), "o", "Office", "+3", CallType.OUTGOING, 30),
        )
        val week = HistoryQueryRunner.run(p("who did I talk to most this week"), calls, now, zone)
        assertThat(week.people.first().label).isEqualTo("Rahul Sharma")
        val mom = HistoryQueryRunner.run(p("how long did I talk to mom"), calls, now, zone)
        assertThat(mom.talkSeconds).isEqualTo(960)
        assertThat(mom.count).isEqualTo(2)
        val missed = HistoryQueryRunner.run(p("missed calls"), calls, now, zone)
        assertThat(missed.count).isEqualTo(1)
        val long = HistoryQueryRunner.run(p("calls longer than 10 min"), calls, now, zone)
        assertThat(long.calls.map { it.label }).containsExactly("Mom", "Rahul Sharma").inOrder()
    }
}
