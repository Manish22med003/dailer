package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NewNotesTest {
    @Test fun firstFetchEverythingIsNew() {
        assertThat(NewNotes.freshIds(listOf("c", "b", "a"), lastSeen = null, hidden = emptySet())).containsExactly("c", "b", "a")
    }

    @Test fun onlyNotesBeforeTheLastSeenAreNew() {
        assertThat(NewNotes.freshIds(listOf("d", "c", "b", "a"), lastSeen = "b", hidden = emptySet())).containsExactly("d", "c")
        assertThat(NewNotes.freshIds(listOf("b", "a"), lastSeen = "b", hidden = emptySet())).isEmpty()
    }

    @Test fun deletingTheNewestNoteDoesNotMakeOlderOnesNewAgain() {
        // "c" was the newest and the last one seen; the user then deleted it.
        assertThat(NewNotes.freshIds(listOf("c", "b", "a"), lastSeen = "c", hidden = setOf("c"))).isEmpty()
        // A newer one arrives: only that one is new.
        assertThat(NewNotes.freshIds(listOf("d", "c", "b", "a"), lastSeen = "c", hidden = setOf("c"))).containsExactly("d")
    }

    @Test fun deletedNotesAreNeverNew() {
        assertThat(NewNotes.freshIds(listOf("d", "c", "b"), lastSeen = "b", hidden = setOf("d"))).containsExactly("c")
        assertThat(NewNotes.freshIds(listOf("b", "a"), lastSeen = null, hidden = setOf("a"))).containsExactly("b")
    }
}
