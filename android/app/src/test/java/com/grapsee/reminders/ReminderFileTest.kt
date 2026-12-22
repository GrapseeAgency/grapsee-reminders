package com.grapsee.reminders

import java.io.File
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*

class ReminderFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val sample = ReminderBook.create(emptyList(), "চা বানাও 🍵", null, "00000000-0000-0000-0000-000000000001")
    @Test fun survivesCloseEditCompleteAndReopen() {
        val f = File(folder.root, "reminders.json")
        ReminderFile(f).update(emptyList(), sample)
        val done = ReminderBook.setComplete(ReminderFile(f).read(), sample.single().id, true)
        ReminderFile(f).update(sample, done)
        assertTrue(ReminderFile(f).read().single().completed)
        assertThrows(IllegalStateException::class.java) { ReminderFile(f).update(sample, emptyList()) }
        assertEquals(done, ReminderFile(f).read())
    }
    @Test fun refusesWritesOverCorruptContents() {
        val f = folder.newFile("book.json")
        f.writeText("{unreadable")
        assertThrows(Exception::class.java) { ReminderFile(f).update(emptyList(), sample) }
        assertEquals("{unreadable", f.readText())
    }
}
