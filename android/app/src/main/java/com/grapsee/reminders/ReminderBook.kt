package com.grapsee.reminders

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class Reminder(val id: String, val title: String, val dueEpochMs: Long?, val completed: Boolean = false)

object ReminderBook {
    const val limit = 500
    const val maxTitleCodePoints = 120
    const val firstDue = -2208988800000L // 1900-01-01T00:00:00Z, inclusive
    const val lastDue = 7258118400000L   // 2200-01-01T00:00:00Z, exclusive
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun title(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty() || value.codePointCount(0, value.length) > maxTitleCodePoints) return null
        if (value.codePoints().anyMatch { Character.isISOControl(it) || it in 0xD800..0xDFFF }) return null
        return value
    }
    fun validDue(due: Long?): Boolean = due == null || due in firstDue until lastDue
    fun isValid(row: Reminder): Boolean = uuid.matches(row.id) && title(row.title) == row.title && validDue(row.dueEpochMs)
    fun validate(rows: List<Reminder>) {
        require(rows.size <= limit && rows.all(::isValid) && rows.map { it.id }.distinct().size == rows.size)
    }
    fun create(rows: List<Reminder>, raw: String, due: Long?, id: String = UUID.randomUUID().toString()): List<Reminder> {
        require(rows.size < limit && rows.none { it.id == id })
        val row = Reminder(id, requireNotNull(title(raw)), due)
        require(isValid(row))
        return rows + row
    }
    fun edit(rows: List<Reminder>, id: String, raw: String, due: Long?): List<Reminder> {
        require(rows.count { it.id == id } == 1 && validDue(due))
        val newTitle = requireNotNull(title(raw))
        return rows.map { if (it.id == id) it.copy(title = newTitle, dueEpochMs = due) else it }
    }
    fun setComplete(rows: List<Reminder>, id: String, complete: Boolean): List<Reminder> {
        require(rows.count { it.id == id } == 1)
        return rows.map { if (it.id == id) it.copy(completed = complete) else it }
    }
    fun open(rows: List<Reminder>): List<Reminder> = rows.filterNot { it.completed }
        .sortedWith(compareBy { it.dueEpochMs ?: Long.MAX_VALUE })

    // A nonexistent or repeated local minute isn't silently shifted or guessed.
    fun resolveDue(day: LocalDate, time: LocalTime, zone: ZoneId): Long? {
        val local = day.atTime(time)
        val offset = zone.rules.getValidOffsets(local).singleOrNull() ?: return null
        return local.toInstant(offset).toEpochMilli().takeIf(::validDue)
    }
}
