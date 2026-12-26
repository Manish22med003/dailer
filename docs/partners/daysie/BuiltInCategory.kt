package com.pocketcal.app.data.model

/**
 * The categories every install starts with. Each is stored as a normal row in the
 * categories table (id = ordinal + 1) so the user can recolour or rename it; [key]
 * identifies it afterwards. Never reorder or rename these constants.
 */
enum class BuiltInCategory(
    val displayName: String,
    val emoji: String,
    /** Light-mode ARGB colour; see CategoryColors for the dark variant. */
    val color: Int,
    val repeatsByDefault: Boolean,
    val supportsRange: Boolean,
    val blocksWorkingDay: Boolean,
    val countsYears: Boolean,
    val remind: Boolean,
) {
    BIRTHDAY("Birthday", "🎂", 0xFFFF2D55.toInt(), true, false, false, true, true),
    ANNIVERSARY("Anniversary", "💍", 0xFFAF52DE.toInt(), true, false, false, true, true),
    HOLIDAY("Holiday", "🏖️", 0xFF34C759.toInt(), false, false, true, false, false),
    TRAVEL("Business Travel", "✈️", 0xFF007AFF.toInt(), false, true, false, false, false),
    OFF("Off / Leave", "🌙", 0xFFFF9500.toInt(), false, true, true, false, false),

    /** Holds India's public holidays, which are generated, not stored. */
    PUBLIC_HOLIDAY("Indian Holidays", "🇮🇳", 0xFF5856D6.toInt(), false, false, true, false, false),

    /** Passport, licence, insurance…: the date is the expiry date; reminders start 90 days ahead. */
    DOCUMENT("Documents", "🪪", 0xFF30B0C7.toInt(), false, false, false, false, true),
    ;

    val id: Long get() = ordinal + 1L
    val key: String get() = name

    companion object {
        fun fromKey(key: String?): BuiltInCategory? = entries.firstOrNull { it.key == key }
    }
}
