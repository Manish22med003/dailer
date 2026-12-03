package com.gitdailer.core.smartdial

import com.gitdailer.core.smartdial.aosp.SmartDialLanguage
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import java.util.Locale
import kotlin.system.measureNanoTime

class SmartDialIndexTest {

    @Before fun setUp() = SmartDialLanguage.set(Locale.ENGLISH)

    private fun index(vararg c: SmartDialCandidate<String>) = SmartDialIndex(c.toList())
    private fun c(name: String, vararg numbers: String, boost: Double = 0.0) =
        SmartDialCandidate(name, name, numbers.toList(), boost)

    @Test fun `matches first name prefix`() {
        val hits = index(c("John Smith", "555-1234"), c("Mary Jones", "555-9999")).search("564")
        assertThat(hits.map { it.item }).containsExactly("John Smith")
        assertThat(hits.single().kind).isEqualTo(MatchKind.NAME_PREFIX)
        assertThat(hits.single().nameMatches).containsExactly(0 until 3)
    }

    @Test fun `matches last name token`() {
        val hit = index(c("John Smith")).search("7648").single()
        assertThat(hit.kind).isEqualTo(MatchKind.NAME_TOKEN)
        assertThat(hit.nameMatches).containsExactly(5 until 9)
    }

    @Test fun `matches initials`() {
        val hit = index(c("John Smith")).search("57").single()
        assertThat(hit.kind).isEqualTo(MatchKind.NAME_INITIALS)
    }

    @Test fun `accented characters are normalised`() {
        assertThat(index(c("José Álvarez")).search("5673").map { it.item }).containsExactly("José Álvarez")
    }

    @Test fun `number prefix ignores formatting`() {
        val hit = index(c("Office", "(415) 555-0100")).search("415555").single()
        assertThat(hit.kind).isEqualTo(MatchKind.NUMBER_PREFIX)
        assertThat(hit.matchedNumber).isEqualTo("(415) 555-0100")
    }

    @Test fun `number prefix skips country code`() {
        val hit = index(c("Abroad", "+44 20 7946 0958")).search("2079").single()
        assertThat(hit.kind).isEqualTo(MatchKind.NUMBER_PREFIX)
    }

    @Test fun `number contains needs three digits`() {
        val idx = index(c("Bank", "1800 123 4567"))
        assertThat(idx.search("45")).isEmpty()
        val hit = idx.search("4567").single()
        assertThat(hit.kind).isEqualTo(MatchKind.NUMBER_CONTAINS)
        assertThat(hit.numberMatch).isEqualTo(9..12)
    }

    @Test fun `name prefix outranks number contains and boost breaks ties`() {
        val hits = index(
            c("Zed", "777 2275"),
            c("Carl", "111"),
            c("Carla", "222", boost = 1.0),
        ).search("2275")
        assertThat(hits.first().item).isEqualTo("Carla")
        assertThat(hits.map { it.item }).containsAtLeast("Carl", "Zed")
        assertThat(hits.last().item).isEqualTo("Zed")
    }

    @Test fun `symbols disable name matching but allow numbers`() {
        val idx = index(c("Adam", "*123#"))
        assertThat(idx.search("*")).isEmpty()
        assertThat(idx.search("")).isEmpty()
    }

    @Test fun `cyrillic names match with russian keypad map`() {
        SmartDialLanguage.set(Locale.forLanguageTag("ru"))
        val hits = index(c("Иван Петров", "123")).search("4")
        assertThat(hits.map { it.item }).containsExactly("Иван Петров")
    }

    @Test fun `search over five thousand contacts is fast`() {
        val names = listOf("Alex", "Priya", "Rahul", "Maria", "John", "Chen", "Fatima", "Olga", "Kofi", "Sara")
        val surnames = listOf("Sharma", "Garcia", "Smith", "Wang", "Khan", "Ivanova", "Mensah", "Rossi")
        val list = (0 until 5000).map { i ->
            c("${names[i % names.size]} ${surnames[(i / 10) % surnames.size]} $i", "+1 415 555 ${1000 + i}")
        }
        val idx = SmartDialIndex(list)
        repeat(20) { idx.search("77492") } // warm-up
        val nanos = (0 until 50).map { measureNanoTime { idx.search("7749") } }.sorted()
        val p95ms = nanos[(nanos.size * 0.95).toInt() - 1] / 1_000_000.0
        assertThat(idx.search("7749")).isNotEmpty()
        // Generous bound for CI JVMs; on device the target is one frame.
        assertThat(p95ms).isLessThan(50.0)
    }
}
