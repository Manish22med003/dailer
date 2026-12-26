package com.gitdailer.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Typefaces for the name on a calling card. The UI maps each to a font. */
enum class PosterFont { CLASSIC, HEAVY, SERIF, CONDENSED, MONO, SCRIPT }

/** Looks for the picture on a calling card, as on a photo app: black and white, warm, cool and so on. */
enum class PosterFilter { NONE, MONO, WARM, COOL, VIVID, FADE }

data class CallerPoster(
    val lookupKey: String,
    val font: PosterFont = PosterFont.CLASSIC,
    val color: Long = DEFAULT_COLOR,
    val showNumber: Boolean? = null,
    val filter: PosterFilter = PosterFilter.NONE,
) {
    companion object {
        const val DEFAULT_COLOR = 0xFFFFFFFFL
        /** Name colours offered in the editor; all stay legible over the darkened photo. */
        /**
         * The filter rides in the font column ("HEAVY/MONO") so the database keeps its shape: no migration,
         * and a card saved before filters existed reads as no filter.
         */
        fun encode(font: PosterFont, filter: PosterFilter) = if (filter == PosterFilter.NONE) font.name else font.name + "/" + filter.name
        fun decode(stored: String): Pair<PosterFont, PosterFilter> {
            val parts = stored.split('/')
            return runCatching { PosterFont.valueOf(parts[0]) }.getOrDefault(PosterFont.CLASSIC) to
                (parts.getOrNull(1)?.let { runCatching { PosterFilter.valueOf(it) }.getOrNull() } ?: PosterFilter.NONE)
        }
        val COLORS = listOf(0xFFFFFFFFL, 0xFFFFF1DCL, 0xFFFFB37AL, 0xFFF2C14EL, 0xFF8EF0CBL, 0xFF9CD3FFL, 0xFFFFA8D2L, 0xFFC9B8FFL)
    }
}

@Singleton
class CallerPosterRepository @Inject constructor(private val dao: CallerPosterDao) {
    fun observe(lookupKey: String): Flow<CallerPoster?> = dao.observe(lookupKey).map { it?.toModel() }

    suspend fun save(p: CallerPoster) =
        dao.upsert(CallerPosterEntity(p.lookupKey, CallerPoster.encode(p.font, p.filter), p.color, p.showNumber, System.currentTimeMillis()))

    suspend fun remove(lookupKey: String) = dao.delete(lookupKey)

    private fun CallerPosterEntity.toModel(): CallerPoster {
        val (f, filter) = CallerPoster.decode(font)
        return CallerPoster(lookupKey, f, color, showNumber, filter)
    }
}
