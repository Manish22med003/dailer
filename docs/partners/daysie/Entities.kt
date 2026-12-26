package com.pocketcal.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.pocketcal.app.data.model.BuiltInCategory
import java.time.LocalDate

/**
 * An event category: built-in (Birthday, Holiday, …) or created by the user.
 * Its switches decide how events in it behave.
 *
 * @property color light-mode ARGB colour; the dark variant comes from CategoryColors.
 * @property builtInKey name of the [BuiltInCategory] this row stands for, or null for user categories.
 */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val color: Int,
    val repeatsByDefault: Boolean = false,
    val supportsRange: Boolean = false,
    val blocksWorkingDay: Boolean = false,
    val countsYears: Boolean = false,
    val remind: Boolean = false,
    val builtInKey: String? = null,
    val sortOrder: Int = 0,
) {
    val builtIn: BuiltInCategory? get() = BuiltInCategory.fromKey(builtInKey)
}

/**
 * One stored event. A yearly event is stored once; the expander turns it into one
 * occurrence per year when the calendar is drawn.
 *
 * @property endDate last day of a multi-day event (inclusive), or null for a single day.
 * @property birthYear the year a birthday or anniversary began, used to show "turns 30".
 */
@Entity(tableName = "events", indices = [Index("startDate"), Index("categoryId")])
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val categoryId: Long,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val repeatYearly: Boolean = false,
    val birthYear: Int? = null,
    val note: String? = null,
)

/** Last day the event covers: the end date of a range, otherwise the start date. */
val EventEntity.lastDate: LocalDate get() = endDate ?: startDate

/** Generated entries (India's public holidays, family birthdays and anniversaries) use negative ids and can't be edited here. */
val EventEntity.isGenerated: Boolean get() = id < 0

/** A free-text note pinned to one day. A day may hold several notes. */
@Entity(tableName = "day_notes", indices = [Index("date")])
data class DayNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val text: String,
)
