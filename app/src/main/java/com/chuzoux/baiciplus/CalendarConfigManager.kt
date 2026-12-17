package com.chuzoux.baiciplus

import android.content.Context
import java.util.Calendar
import java.util.Locale

internal fun Calendar.dayKey() = String.format(Locale.US, "%04d-%02d-%02d",
    get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))

internal fun inclusiveDays(first: Calendar, second: Calendar): List<String> {
    val cursor = minOf(first, second).clone() as Calendar
    val last = maxOf(first, second).dayKey()
    return buildList {
        while (true) {
            val key = cursor.dayKey()
            add(key)
            if (key >= last) break
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
    }
}

internal data class DayEdit(
    val done: Boolean? = null, val learned: Int? = null,
    val reviewed: Int? = null, val minutes: Int? = null
) {
    fun merge(change: DayEdit) = DayEdit(change.done ?: done, change.learned ?: learned,
        change.reviewed ?: reviewed, change.minutes ?: minutes)

    fun summary() = listOfNotNull(
        learned?.let { "新学 ${it} 词" }, reviewed?.let { "复习 ${it} 词" },
        minutes?.let { "${it / 60}小时${it % 60}分" }
    ).joinToString("  ")

    fun encode() = listOf(done, learned, reviewed, minutes).joinToString(",") { it?.toString().orEmpty() }

    companion object {
        fun decode(value: String): DayEdit {
            val fields = value.split(',')
            require(fields.size == 4)
            return DayEdit(fields[0].toBooleanStrictOrNull(), fields[1].toIntOrNull(),
                fields[2].toIntOrNull(), fields[3].toIntOrNull())
        }
    }
}

// Stored inside the host app. SharedPreferences updates its process cache on apply().
internal class CalendarConfigManager(context: Context) {
    private val prefs = context.getSharedPreferences("baiciplus_calendar_v1", Context.MODE_PRIVATE)

    operator fun get(key: String) = prefs.getString(key, null)?.let { DayEdit.decode(it) }

    fun update(keys: Collection<String>, change: DayEdit?) {
        val today = Calendar.getInstance().dayKey()
        val editor = prefs.edit()
        for (key in keys) {
            require(key <= today)
            if (change == null) editor.remove(key)
            else editor.putString(key, (get(key) ?: DayEdit()).merge(change).encode())
        }
        editor.apply()
    }

    fun clear() = prefs.edit().clear().apply()
}
