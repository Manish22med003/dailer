package com.gitdailer.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Typefaces for the name on a calling card. The UI maps each to a font. */
enum class PosterFont { CLASSIC, HEAVY, SERIF, CONDENSED, MONO, SCRIPT }

data class CallerPoster(
    val lookupKey: String,
    val font: PosterFont = PosterFont.CLASSIC,
    val color: Long = DEFAULT_COLOR,
    val showNumber: Boolean? = null,
) {
    companion object {
        const val DEFAULT_COLOR = 0xFFFFFFFFL
        /** Name colours offered in the editor; all stay legible over the darkened photo. */
        val COLORS = listOf(0xFFFFFFFFL, 0xFFFFF1DCL, 0xFFFFB37AL, 0xFFF2C14EL, 0xFF8EF0CBL, 0xFF9CD3FFL, 0xFFFFA8D2L, 0xFFC9B8FFL)
    }
}

@Singleton
class CallerPosterRepository @Inject constructor(private val dao: CallerPosterDao) {
    fun observe(lookupKey: String): Flow<CallerPoster?> = dao.observe(lookupKey).map { it?.toModel() }

    suspend fun save(p: CallerPoster) =
        dao.upsert(CallerPosterEntity(p.lookupKey, p.font.name, p.color, p.showNumber, System.currentTimeMillis()))

    suspend fun remove(lookupKey: String) = dao.delete(lookupKey)

    private fun CallerPosterEntity.toModel() = CallerPoster(
        lookupKey, runCatching { PosterFont.valueOf(font) }.getOrDefault(PosterFont.CLASSIC), color, showNumber,
    )
}
