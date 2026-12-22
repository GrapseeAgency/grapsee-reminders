package com.grapsee.reminders

import android.app.Application
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class ReminderModel(application: Application) : AndroidViewModel(application) {
    private val store = ReminderFile(File(application.filesDir, "reminders.json"))
    var rows by mutableStateOf<List<Reminder>?>(null); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var savedEditKey by mutableStateOf<String?>(null); private set
    init { reload() }
    fun reload() {
        if (busy) return
        busy = true; error = null
        viewModelScope.launch {
            try { rows = withContext(Dispatchers.IO) { store.read() } }
            catch (_: Exception) { rows = null; error = "Couldn’t read your reminders. Your saved file was left untouched." }
            finally { busy = false }
        }
    }
    fun change(draftKey: String? = null, transform: (List<Reminder>) -> List<Reminder>) {
        val old = rows ?: return
        if (busy) return
        busy = true; error = null
        viewModelScope.launch {
            try {
                rows = withContext(Dispatchers.IO) { store.update(old, transform(old)) }
                savedEditKey = draftKey
            } catch (_: Exception) { error = "Couldn’t save this change. Reload and try again." }
            finally { busy = false }
        }
    }
    fun consumeSaved() { savedEditKey = null }
}
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val book = ViewModelProvider(this)[ReminderModel::class.java]
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Color(0xff9dd4bc)) else lightColorScheme(primary = Color(0xff245b49))) {
                Surface(Modifier.fillMaxSize()) { ReminderHome(book) }
            }
        }
    }
}
private fun formatted(ms: Long): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable private fun ReminderHome(book: ReminderModel) {
    var completed by rememberSaveable { mutableStateOf(false) }
    var editKey by rememberSaveable { mutableStateOf<String?>(null) }
    val saved = book.savedEditKey
    LaunchedEffect(saved) { if (saved != null) { if (saved == editKey) editKey = null; book.consumeSaved() } }
    val rows = book.rows
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(6.dp))
        Text("Grapsee", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text("Reminders", style = MaterialTheme.typography.headlineLarge)
        if (rows != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!completed, { completed = false }, { Text("Open (" + rows.count { !it.completed } + ")") })
                FilterChip(completed, { completed = true }, { Text("Completed (" + rows.count { it.completed } + ")") })
            }
            Button(onClick = { editKey = "new" }, enabled = !book.busy && rows.size < ReminderBook.limit) { Text("Add reminder") }
            if (rows.size >= ReminderBook.limit) Text("Limit of 500 reminders. Delete an old reminder to add another.")
        }
        book.error?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton(onClick = book::reload, enabled = !book.busy) { Text("Reload list") } }
        if (rows == null && book.busy) CircularProgressIndicator()
        if (rows != null) {
            val visible = if (completed) rows.filter { it.completed } else ReminderBook.open(rows)
            if (visible.isEmpty()) Text(if (completed) "Completed reminders will appear here." else "Nothing on your list. Add a reminder when you need one.")
            LazyColumn(Modifier.weight(1f)) {
                items(visible, key = { it.id }) { row ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(row.completed, { done -> book.change { ReminderBook.setComplete(it, row.id, done) } },
                            modifier = Modifier.semantics { contentDescription = (if (row.completed) "Reopen " else "Complete ") + row.title }, enabled = !book.busy)
                        TextButton(onClick = { editKey = row.id }, enabled = !book.busy, modifier = Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(row.title, style = MaterialTheme.typography.titleMedium)
                                Text(row.dueEpochMs?.let(::formatted) ?: "No due time", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    editKey?.let { key ->
        val prior = rows?.firstOrNull { it.id == key }
        if (rows != null && (key == "new" || prior != null)) androidx.compose.runtime.key(key) {
            ReminderEditor(prior, book.busy, book.error, onReload = book::reload, onDismiss = { editKey = null }, onSave = { title, due ->
                book.change(key) { if (prior == null) ReminderBook.create(it, title, due) else ReminderBook.edit(it, key, title, due) }
            }, onDelete = { book.change(key) { list -> list.filterNot { it.id == key } } })
        }
    }
}

@Composable private fun ReminderEditor(prior: Reminder?, busy: Boolean, error: String?, onReload: () -> Unit, onDismiss: () -> Unit,
    onSave: (String, Long?) -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf(prior?.title ?: "") }
    var hasDue by rememberSaveable { mutableStateOf(prior?.dueEpochMs != null) }
    val start = remember { (prior?.dueEpochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
        ?: LocalDateTime.now().plusHours(1)).withSecond(0).withNano(0) }
    var day by rememberSaveable { mutableStateOf(start.toLocalDate().toEpochDay()) }
    var minute by rememberSaveable { mutableStateOf(start.hour * 60 + start.minute) }
    var dateChanged by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val time = LocalTime.of(minute / 60, minute % 60)
    val due = if (!hasDue) null else if (!dateChanged && prior?.dueEpochMs != null) prior.dueEpochMs else ReminderBook.resolveDue(date, time, ZoneId.systemDefault())
    val valid = ReminderBook.title(title) != null && (!hasDue || due != null)
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { if (!busy) confirmDelete = false }, title = { Text("Delete reminder?") },
            text = { Column { Text(prior?.title ?: ""); error?.let { Text(it) } } },
            confirmButton = { TextButton(onClick = onDelete, enabled = !busy) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }, enabled = !busy) { Text("Keep reminder") } })
        return
    }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(if (prior == null) "New reminder" else "Edit reminder") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true,
                    label = { Text("What needs doing?") }, supportingText = { Text("Up to 120 characters") }, enabled = !busy)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Set due time", Modifier.weight(1f)); Switch(hasDue, { hasDue = it }, enabled = !busy, modifier = Modifier.semantics { contentDescription = "Set due time" })
                }
                if (hasDue) {
                    TextButton(onClick = {
                        DatePickerDialog(context, { _, y, m, d -> day = LocalDate.of(y, m + 1, d).toEpochDay(); dateChanged = true },
                            date.year, date.monthValue - 1, date.dayOfMonth).show()
                    }, enabled = !busy) { Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))) }
                    TextButton(onClick = {
                        TimePickerDialog(context, { _, h, m -> minute = 60 * h + m; dateChanged = true }, time.hour, time.minute,
                            DateFormat.is24HourFormat(context)).show()
                    }, enabled = !busy) { Text(time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) }
                    if (due == null) Text("Choose a different time. This minute is outside the supported range, skipped or repeated.", color = MaterialTheme.colorScheme.error)
                    Text("Due times organize your list. This app doesn’t send alerts.", style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton(onClick = onReload, enabled = !busy) { Text("Reload list") } }
                if (prior != null) TextButton(onClick = { confirmDelete = true }, enabled = !busy) { Text("Delete reminder") }
            }
        }, confirmButton = { Button(onClick = { onSave(title, due) }, enabled = valid && !busy) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } })
}
