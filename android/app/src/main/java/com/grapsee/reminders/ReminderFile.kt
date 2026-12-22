package com.grapsee.reminders

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption

/** One process, one writer. Never replace unreadable data with an empty book. */
class ReminderFile(private val file: File) {
    fun read(): List<Reminder> {
        val bytes = try {
            Files.newInputStream(file.toPath()).use { src ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    require(out.size() + n <= 1_000_000)
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (_: NoSuchFileException) { return emptyList() }
        return ReminderCodec.decode(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString())
    }
    fun write(rows: List<Reminder>) {
        val bytes = ReminderCodec.encode(rows).toByteArray(Charsets.UTF_8)
        val temp = File.createTempFile(".reminders-", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { it.write(bytes); it.fd.sync() }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }
    private companion object { val writerLock = Any() }
    fun update(expected: List<Reminder>, next: List<Reminder>): List<Reminder> = synchronized(writerLock) {
        check(read() == expected) { "Reminder list changed" }
        write(next)
        next
    }
}
