package com.gitdailer.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PosterFilterTest {
    @Test fun aCardSavedBeforeFiltersHasNone() {
        assertThat(CallerPoster.decode("HEAVY")).isEqualTo(PosterFont.HEAVY to PosterFilter.NONE)
    }

    @Test fun filterSurvivesSaving() {
        val stored = CallerPoster.encode(PosterFont.SERIF, PosterFilter.MONO)
        assertThat(CallerPoster.decode(stored)).isEqualTo(PosterFont.SERIF to PosterFilter.MONO)
        assertThat(CallerPoster.encode(PosterFont.SERIF, PosterFilter.NONE)).isEqualTo("SERIF")
    }

    @Test fun rubbishFallsBackSafely() {
        assertThat(CallerPoster.decode("???/!!!")).isEqualTo(PosterFont.CLASSIC to PosterFilter.NONE)
    }
}
