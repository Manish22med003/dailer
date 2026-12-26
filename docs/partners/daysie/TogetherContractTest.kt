package com.pocketcal.app.domain

import com.pocketcal.app.data.cloud.DriveJson
import com.pocketcal.app.data.db.CategoryEntity
import com.pocketcal.app.data.db.EventEntity
import com.pocketcal.app.data.model.BuiltInCategory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class TogetherContractTest {
    private val satSun = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    private fun category(b: BuiltInCategory) = CategoryEntity(
        id = b.id, name = b.displayName, emoji = b.emoji, color = b.color,
        blocksWorkingDay = b.blocksWorkingDay, supportsRange = b.supportsRange,
        repeatsByDefault = b.repeatsByDefault, countsYears = b.countsYears, builtInKey = b.key,
    )
    private val off = category(BuiltInCategory.OFF)
    private val travel = category(BuiltInCategory.TRAVEL)
    private val birthday = category(BuiltInCategory.BIRTHDAY)
    private val holidays = CalendarItems.build(emptyList(), listOf(category(BuiltInCategory.PUBLIC_HOLIDAY)), true)

    @Test
    fun leaveRunsIntoChristmasAndWeekend() {
        // Leave Mon 21 – Thu 24 Dec 2026, Christmas Fri 25, weekend → back Mon 28.
        val items = holidays + CalEvent(EventEntity(1, "Leave", off.id, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 24)), off)
        val s = TogetherContract.status(items, LocalDate.of(2026, 12, 21), satSun)
        assertEquals(TogetherContract.LEAVE, s.state)
        assertEquals(LocalDate.of(2026, 12, 27), s.until)
        assertEquals(LocalDate.of(2026, 12, 28), s.backOn)
        assertNull(s.label)
    }

    @Test
    fun holidayHasItsNameAndTravelItsOwnEnd() {
        val christmas = TogetherContract.status(holidays, LocalDate.of(2026, 12, 25), satSun)
        assertEquals(TogetherContract.HOLIDAY, christmas.state)
        assertEquals("Christmas", christmas.label)

        val trip = listOf(CalEvent(EventEntity(2, "Pune", travel.id, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 22)), travel))
        val t = TogetherContract.status(trip, LocalDate.of(2026, 12, 21), satSun)
        assertEquals(TogetherContract.TRAVEL, t.state)
        assertEquals(LocalDate.of(2026, 12, 22), t.until)
        assertEquals(LocalDate.of(2026, 12, 23), t.backOn)
        assertEquals(TogetherContract.WORKING, TogetherContract.status(emptyList(), LocalDate.of(2026, 12, 21), satSun).state)
    }

    @Test
    fun occasionsCarryAge() {
        val items = listOf(CalEvent(EventEntity(3, "Rahul", birthday.id, LocalDate.of(1996, 12, 23), repeatYearly = true, birthYear = 1996), birthday))
        val list = TogetherContract.occasions(items + holidays, LocalDate.of(2026, 12, 21), 7)
        assertEquals(listOf(TogetherContract.Occasion("Rahul", LocalDate.of(2026, 12, 23), "birthday", 30)), list)
        assertEquals(7, TogetherContract.daysParam("abc"))
        assertEquals(31, TogetherContract.daysParam("400"))
    }

    @Test
    fun onlyPinnedPartnersMayRead() {
        val dailer = TogetherSigners.bytes(TogetherSigners.DAILER_PLAY)
        val ok = { _: String, sha: ByteArray -> sha.contentEquals(dailer) }
        assertTrue(TogetherSigners.allowed(1, 2, listOf("com.gitdailer.phone"), ok))
        assertFalse(TogetherSigners.allowed(1, 2, listOf("com.evil.app"), ok))
        assertFalse(TogetherSigners.allowed(1, 2, listOf("com.gitdailer.phone")) { _, _ -> false })
        assertTrue(TogetherSigners.allowed(5, 5, emptyList()) { _, _ -> false })
        assertArrayEquals(ByteArray(32) { 0x11 }, TogetherSigners.bytes("11".repeat(32)))
    }

    @Test
    fun driveRepliesParse() {
        assertEquals("abc", DriveJson.firstId("""{"files":[{"id":"abc"}]}"""))
        assertEquals(1766275200000L, DriveJson.modifiedTime("""{"modifiedTime":"2025-12-21T00:00:00.000Z"}"""))
    }
}
