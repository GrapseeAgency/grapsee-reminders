package com.grapsee.reminders

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReminderBookTest {
    private val egg = "00000000-0000-0000-0000-000000000001"
    private val plant = "00000000-0000-0000-0000-000000000002"
    private val tea = "00000000-0000-0000-0000-000000000003"
    private val due = 1800000000000L

    @Test fun createEditCompleteReopenAndPreserveIdentity() {
        val a = ReminderBook.create(emptyList(), "  Water plants 🪴  ", due, plant)
        val b = ReminderBook.setComplete(a, plant, true)
        val c = ReminderBook.edit(b, plant, "Water balcony plants", null)
        assertEquals(listOf(Reminder(plant, "Water balcony plants", null, true)), c)
        assertEquals("Water plants 🪴", a.single().title)
        assertTrue(ReminderBook.open(c).isEmpty())
        assertEquals(plant, ReminderBook.open(ReminderBook.setComplete(c, plant, false)).single().id)
        assertThrows(IllegalArgumentException::class.java) { ReminderBook.edit(a, egg, "Missing", null) }
    }

    @Test fun separatesOpenDueOrderingFromCompletion() {
        val a = ReminderBook.create(emptyList(), "Tea", null, tea)
        val b = ReminderBook.create(a, "Egg", due + 60_000, egg)
        val c = ReminderBook.create(b, "Plants", due, plant)
        assertEquals(listOf(plant, egg, tea), ReminderBook.open(c).map { it.id })
        assertEquals(listOf(egg, tea), ReminderBook.open(ReminderBook.setComplete(c, plant, true)).map { it.id })
    }

    @Test fun validatesBlankLongDuplicateAndOutsideDue() {
        assertNull(ReminderBook.title("  "))
        assertNull(ReminderBook.title("line\nbreak"))
        assertEquals("🪴".repeat(120), ReminderBook.title("🪴".repeat(120)))
        assertNull(ReminderBook.title("🪴".repeat(121)))
        assertNull(ReminderBook.title("x\uD800"))
        assertThrows(IllegalArgumentException::class.java) { ReminderBook.create(emptyList(), "Early", ReminderBook.firstDue - 1, plant) }
        val one = ReminderBook.create(emptyList(), "Tea", due, tea)
        assertThrows(IllegalArgumentException::class.java) { ReminderBook.create(one, "Duplicate", null, tea) }
    }

    @Test fun readsSharedSchemaAndFailsClosedOnCorruption() {
        val canonical = """{"version":1,"reminders":[{"id":"00000000-0000-0000-0000-000000000001","title":"চা বানাও 🍵","dueEpochMs":null,"completed":false},{"id":"00000000-0000-0000-0000-000000000002","title":"Water plants","dueEpochMs":1800000000000,"completed":true}]}"""
        val rows = ReminderCodec.decode(canonical)
        assertEquals("চা বানাও 🍵", rows.first().title)
        assertEquals(due, rows.last().dueEpochMs)
        assertEquals(rows, ReminderCodec.decode(ReminderCodec.encode(rows)))
        assertTrue(ReminderCodec.decode(ReminderCodec.empty).isEmpty())
        for (malformed in listOf(
            "{", canonical.replace("\"version\":1", "\"version\":2"),
            canonical.replace("1800000000000", "1.5"),
            canonical.replace("000000000002", "000000000001"),
            canonical.replace("\"completed\":true", "\"completed\":\"true\""),
            canonical.replace("\"dueEpochMs\":null,", "")
        )) assertThrows(Exception::class.java) { ReminderCodec.decode(malformed) }
    }

    @Test fun doesNotGuessAcrossSkippedOrRepeatedLocalMinutes() {
        val pacific = ZoneId.of("America/Los_Angeles")
        assertNull(ReminderBook.resolveDue(LocalDate.of(2026, 3, 8), LocalTime.of(2, 30), pacific))
        assertNull(ReminderBook.resolveDue(LocalDate.of(2026, 11, 1), LocalTime.of(1, 30), pacific))
        assertEquals(1772965800000L, ReminderBook.resolveDue(LocalDate.of(2026, 3, 8), LocalTime.of(3, 30), pacific))
        assertEquals(1767225600000L, ReminderBook.resolveDue(LocalDate.of(2026, 1, 1), LocalTime.of(6, 0), ZoneId.of("Asia/Dhaka")))
    }
}
