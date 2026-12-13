package app.daybook.feature.calendar

import app.daybook.feature.tasks.LocalFieldInset
import app.daybook.feature.tasks.TaskDetailsSheet
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import app.daybook.domain.formatDateTime
import app.daybook.domain.RepeatInput
import app.daybook.domain.parseRepeatInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import app.daybook.designsystem.Button
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.MenuButton
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.domain.EditScope
import app.daybook.domain.describe
import app.daybook.domain.formatDate
import app.daybook.domain.formatEditableDate
import app.daybook.domain.formatEditableDue
import app.daybook.domain.formatTimeRange
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.EventSlot
import app.daybook.domain.parseDate
import app.daybook.domain.parseDue
import app.daybook.domain.parseRecurrence
import app.daybook.domain.parseTimeRange
import app.daybook.feature.tasks.ActionNotice
import app.daybook.feature.tasks.CommitField
import app.daybook.feature.tasks.Field
import app.daybook.feature.tasks.LabelWidth
import app.daybook.feature.tasks.TaskDetails
import app.daybook.feature.tasks.Timestamps
import kotlinx.datetime.TimeZone
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.Sheet

/*
 * The calendar's details pane. It edits whatever is selected: an event (with the
 * occurrences a change applies to, for repeating ones), an assignment, or a task
 * (the same pane as on the Tasks screen). Fields save on Enter or when focus leaves.
 */

@Composable
internal fun CalendarDetails(state: CalendarUiState, viewModel: CalendarViewModel, onDone: () -> Unit, modifier: Modifier) {
    if (LocalTouch.current) {
        CalendarDetailsSheet(state, viewModel)
        return
    }
    Box(modifier) {
        val occurrence = state.selectedOccurrence
        val task = state.selectedTask
        val assignment = state.selectedAssignment
        when {
            occurrence != null -> EventDetails(occurrence, state, viewModel, onDone)
            assignment != null -> AssignmentDetails(assignment, state, viewModel, onDone)
            task != null -> Column(Modifier.fillMaxSize()) {
                TaskDetails(task, state.today, state.courses, state.courseNames, viewModel.interactions, onDone, Modifier.weight(1f))
                Button(
                    "Delete task",
                    onClick = { viewModel.deleteTask(task.id) },
                    color = Mizan.colors.danger,
                    modifier = Modifier.padding(start = Spacing.s, bottom = Spacing.m),
                )
            }
        }
    }
}

@Composable
private fun EventDetails(o: EventOccurrence, state: CalendarUiState, viewModel: CalendarViewModel, onDone: () -> Unit) {
    val colors = Mizan.colors
    val today = state.today
    val scope = state.scopeFor(o)
    // Kind, course, zone and repeat belong to the series: not editable for one occurrence.
    val seriesLevel = !o.isRepeating || scope != EditScope.This
    fun reject(message: String) = viewModel.interactions.showNotice(ActionNotice(message, isError = true))
    fun save(change: (app.daybook.domain.EventEdit) -> app.daybook.domain.EventEdit) = viewModel.updateEvent(o, change)
    val key = o.key to o

    Column(Modifier.detailsColumn()) {
        if (o.isRepeating) {
            SegmentedControl(
                EditScope.entries,
                state.position.scope,
                viewModel::setScope,
                label = { if (it == EditScope.Following) "Following" else if (it == EditScope.All) "All" else "This event" },
            )
            Text(
                o.event.recurrence!!.describe(o.event.date) + if (o.isModified) " · this one changed" else "",
                Modifier.padding(top = Spacing.xs, bottom = Spacing.s),
                style = Mizan.type.caption,
                color = colors.textTertiary,
            )
        }

        CommitField(
            key = key,
            initial = o.title,
            placeholder = "Title",
            style = Mizan.type.heading.copy(fontWeight = FontWeight.SemiBold),
            onDone = onDone,
        ) { text ->
            if (text.isBlank()) reject("An event needs a title.") else save { it.copy(title = text) }
            text.isNotBlank()
        }

        Hairline(Modifier.padding(vertical = Spacing.m))

        Field("Kind") {
            if (seriesLevel) {
                MenuButton(
                    label = null,
                    value = o.kind.label,
                    entries = EventKind.entries.map { kind -> MenuEntry.Item(kind.label, checked = kind == o.kind) { save { it.copy(kind = kind) } } },
                    modifier = Modifier.offset(x = -Spacing.s),
                )
            } else {
                Text(o.kind.label, color = colors.textSecondary)
            }
        }
        Field("Date") {
            CommitField(
                key = key,
                initial = formatEditableDate(o.slot.date),
                display = formatDate(o.slot.date, today),
                placeholder = "e.g. fri, 18 jan",
                preview = { text -> parseDate(text, today)?.let { formatDate(it, today) } },
                onDone = onDone,
            ) { text ->
                val date = parseDate(text, today)
                if (date == null) reject("“${text.trim()}” isn't a date MIZAN understands.") else save { it.copy(slot = it.slot.copy(date = date)) }
                date != null
            }
        }
        Field("Time") {
            val slot = o.slot
            CommitField(
                key = key,
                initial = slot.start?.let { formatTimeRange(it, slot.end) }.orEmpty(),
                placeholder = "All day — e.g. 9:00–10:30",
                preview = { text -> parseTimeRange(text)?.let { r -> formatTimeRange(r.start, r.end) } },
                onDone = onDone,
            ) { text ->
                if (text.isBlank()) {
                    save { it.copy(slot = EventSlot(it.slot.date)) }
                    true
                } else {
                    val range = parseTimeRange(text)
                    if (range == null) {
                        reject("Try a time like “14:00” or a range like “9:00–10:30”, ending the same day.")
                    } else {
                        // A new start without an end keeps the event's length, or an hour.
                        val end = range.end ?: slot.start?.let { s -> slot.end?.let { e -> addMinutes(range.start, minutesBetween(s, e)) } }
                            ?: app.daybook.domain.defaultEnd(range.start)
                        save { it.copy(slot = it.slot.copy(start = range.start, end = end)) }
                    }
                    range != null
                }
            }
        }
        if (isInOtherZone(o, state.timeZone)) {
            Text(
                "Your time: ${formatOccurrenceTime(o)}",
                Modifier.padding(start = LabelWidth, bottom = Spacing.xxs),
                style = Mizan.type.caption,
                color = colors.textTertiary,
            )
        }
        if (!o.slot.isAllDay) {
            Field("Time zone") {
                val zone = o.event.timeZone
                CommitField(
                    key = key,
                    initial = zone?.id.orEmpty(),
                    placeholder = "Floating — follows the device",
                    enabled = seriesLevel,
                    preview = { text -> resolveZone(text, state.timeZone)?.let { it.zone?.id ?: "Floating" } },
                    onDone = onDone,
                ) { text ->
                    when (val resolved = resolveZone(text, state.timeZone)) {
                        null -> { reject("“${text.trim()}” isn't a time zone. Use a name like Europe/London, “here”, or leave it empty."); false }
                        else -> { save { it.copy(timeZone = resolved.zone) }; true }
                    }
                }
            }
        }
        Field("Repeat") {
            val rule = o.event.recurrence
            val current = rule?.describe(o.event.date).orEmpty()
            CommitField(
                key = key,
                initial = current,
                placeholder = "Never — e.g. every week, every mon, thu",
                enabled = seriesLevel,
                preview = { text -> parseRecurrence(text, today)?.describe(o.slot.date)?.takeIf { it != text } },
                onDone = onDone,
            ) { text ->
                if (text == current) return@CommitField true
                when (val input = parseRepeatInput(text, today)) {
                    null -> { reject("Try “every week”, “every 2 weeks”, “every mon, thu” or “weekdays until 30 jan”."); false }
                    else -> { save { it.copy(recurrence = (input as? RepeatInput.Rule)?.rule) }; true }
                }
            }
        }
        if (o.isRepeating && !seriesLevel) {
            Text(
                "Kind, time zone, repeat and course apply to the whole series: choose Following or All to change them.",
                Modifier.padding(start = LabelWidth, top = Spacing.xxs),
                style = Mizan.type.caption,
                color = colors.textTertiary,
                maxLines = 3,
            )
        }
        Field("Course") {
            CourseMenu(o.event.courseId, state, enabled = seriesLevel, onDone = onDone, onPick = { id -> save { it.copy(courseId = id) } }, viewModel = viewModel)
        }
        Field("Location") {
            CommitField(key = key, initial = o.location.orEmpty(), placeholder = "None", onDone = onDone) { text ->
                save { it.copy(location = text.ifBlank { null }) }
                true
            }
        }
        CommitField(
            key = key,
            initial = o.notes.orEmpty(),
            placeholder = "Notes",
            singleLine = false,
            textColor = colors.textSecondary,
            onDone = onDone,
            modifier = Modifier.padding(top = Spacing.s),
        ) { text -> save { it.copy(notes = text.ifBlank { null }) }; true }

        state.contentConflicts(o).takeIf { it.isNotEmpty() }?.let { others ->
            Column(Modifier.padding(top = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                others.forEach { other ->
                    Text(
                        "Overlaps ${other.title} · ${formatOccurrenceTime(other)}" + if (other.date != o.date) " " + formatDate(other.date, today) else "",
                        style = Mizan.type.caption,
                        color = colors.danger,
                        maxLines = 2,
                    )
                }
            }
        }

        Hairline(Modifier.padding(vertical = Spacing.m))
        val deleteLabel = when {
            !o.isRepeating -> "Delete event"
            scope == EditScope.This -> "Delete this event"
            scope == EditScope.Following -> "Delete this and following"
            else -> "Delete all events"
        }
        Button(deleteLabel, onClick = { viewModel.deleteEvent(o) }, color = colors.danger, modifier = Modifier.offset(x = if (LocalTouch.current) 0.dp else -Spacing.m).padding(top = if (LocalTouch.current) Spacing.l else 0.dp))
        Box(Modifier.padding(top = Spacing.m)) {
            Timestamps(today, "Created" to o.event.createdAt, "Modified" to o.event.updatedAt.takeIf { it != o.event.createdAt })
        }
    }
}

private fun CalendarUiState.contentConflicts(o: EventOccurrence): List<EventOccurrence> =
    (content as? app.daybook.designsystem.Async.Ready)?.value?.conflicts?.get(o.key).orEmpty()

/** None, the active courses, and "New course…", which turns into a field for its name. */
@Composable
private fun CourseMenu(
    courseId: String?,
    state: CalendarUiState,
    enabled: Boolean,
    onDone: () -> Unit,
    onPick: (String?) -> Unit,
    viewModel: CalendarViewModel,
    allowNone: Boolean = true,
) {
    var naming by remember { mutableStateOf(false) }
    val current = courseId?.let(state.courseNames::get)
    when {
        naming -> CommitField(key = "new-course", initial = "", placeholder = "Course name, then Enter", onDone = { naming = false; onDone() }) { name ->
            if (name.isNotBlank()) viewModel.addCourse(name) { onPick(it.id) }
            naming = false
            true
        }
        !enabled -> Text(current ?: "None", color = Mizan.colors.textSecondary)
        else -> MenuButton(
            label = null,
            value = current ?: "None",
            highlighted = current != null,
            entries = buildList {
                if (allowNone) add(MenuEntry.Item("None", checked = courseId == null) { onPick(null) })
                state.courses.takeIf { it.isNotEmpty() }?.let { courses ->
                    if (allowNone) add(MenuEntry.Separator)
                    courses.forEach { c: Course -> add(MenuEntry.Item(c.name, checked = c.id == courseId) { onPick(c.id) }) }
                }
                add(MenuEntry.Separator)
                add(MenuEntry.Item("New course…") { naming = true })
            },
            modifier = Modifier.offset(x = -Spacing.s),
        )
    }
}

@Composable
private fun AssignmentDetails(a: Assignment, state: CalendarUiState, viewModel: CalendarViewModel, onDone: () -> Unit) {
    val colors = Mizan.colors
    val today = state.today
    fun reject(message: String) = viewModel.interactions.showNotice(ActionNotice(message, isError = true))
    Column(Modifier.detailsColumn()) {
        if (!LocalTouch.current) Text("Assignment", style = Mizan.type.caption, color = colors.textTertiary)
        CommitField(
            key = a.id to a.title,
            initial = a.title,
            placeholder = "Title",
            style = Mizan.type.heading.copy(fontWeight = FontWeight.SemiBold),
            onDone = onDone,
        ) { text ->
            if (text.isBlank()) reject("An assignment needs a title.") else viewModel.updateAssignment(a.copy(title = text))
            text.isNotBlank()
        }
        CommitField(
            key = a.id to a.notes,
            initial = a.notes.orEmpty(),
            placeholder = "Notes",
            singleLine = false,
            textColor = colors.textSecondary,
            onDone = onDone,
            modifier = Modifier.padding(top = Spacing.s),
        ) { text -> viewModel.updateAssignment(a.copy(notes = text.ifBlank { null })); true }

        Hairline(Modifier.padding(vertical = Spacing.m))
        Field("Due") {
            CommitField(
                key = Triple(a.id, a.dueDate, a.dueTime),
                initial = formatEditableDue(a.dueDate, a.dueTime),
                display = formatDateTime(a.dueDate, a.dueTime, today),
                placeholder = "e.g. fri 17:00",
                preview = { text -> parseDue(text, today)?.let { formatDateTime(it.date, it.time, today) } },
                onDone = onDone,
            ) { text ->
                val due = parseDue(text, today)
                if (due == null) reject("“${text.trim()}” isn't a date MIZAN understands.") else viewModel.updateAssignment(a.copy(dueDate = due.date, dueTime = due.time))
                due != null
            }
        }
        Field("Course") {
            CourseMenu(a.courseId, state, enabled = true, onDone = onDone, allowNone = false, viewModel = viewModel, onPick = { id ->
                if (id != null) viewModel.updateAssignment(a.copy(courseId = id))
            })
        }
        Field("Submitted") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Checkbox(a.isSubmitted, onCheckedChange = { viewModel.toggleAssignment(a.id) })
                Text(if (a.isSubmitted) "Yes" else "No", color = colors.textSecondary)
            }
        }
        Hairline(Modifier.padding(vertical = Spacing.m))
        Button("Delete assignment", onClick = { viewModel.deleteAssignment(a.id) }, color = colors.danger, modifier = Modifier.offset(x = if (LocalTouch.current) 0.dp else -Spacing.m).padding(top = if (LocalTouch.current) Spacing.l else 0.dp))
        Box(Modifier.fillMaxWidth().padding(top = Spacing.m)) {
            Timestamps(today, "Created" to a.createdAt, "Submitted" to a.submittedAt)
        }
    }
}

/** A time zone typed into the details pane; a null [zone] means floating. */
internal data class ZoneChoice(val zone: TimeZone?)

/**
 * Reads a typed time zone: an IANA name in any case ("europe/london", "America/New York"),
 * "here" or "local" for the device's zone, or empty / "floating" for none.
 * Null if it isn't one.
 */
internal fun resolveZone(text: String, deviceZone: TimeZone): ZoneChoice? {
    val input = text.trim()
    return when {
        input.isEmpty() || input.equals("floating", ignoreCase = true) -> ZoneChoice(null)
        input.lowercase() in setOf("here", "local", "device") -> ZoneChoice(deviceZone)
        else -> TimeZone.availableZoneIds
            .firstOrNull { it.equals(input, ignoreCase = true) || it.equals(input.replace(' ', '_'), ignoreCase = true) }
            ?.let { ZoneChoice(TimeZone.of(it)) }
    }
}

private fun minutesBetween(start: kotlinx.datetime.LocalTime, end: kotlinx.datetime.LocalTime) =
    (end.hour * 60 + end.minute) - (start.hour * 60 + start.minute)

/** [start] plus [minutes], or null if that passes midnight. */
private fun addMinutes(start: kotlinx.datetime.LocalTime, minutes: Int): kotlinx.datetime.LocalTime? {
    val total = start.hour * 60 + start.minute + minutes
    return if (total < 24 * 60) kotlinx.datetime.LocalTime(total / 60, total % 60) else null
}

/** A details pane's column: scrolled in its pane on a desktop; on a phone the sheet scrolls it. */
@Composable
private fun Modifier.detailsColumn(): Modifier =
    if (LocalTouch.current) fillMaxWidth().padding(horizontal = Spacing.xs) else fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.m)

/**
 * The selection's details on a phone, in a sheet over the calendar: closing it clears
 * the selection. A task gets the same sheet it has everywhere else.
 */
@Composable
private fun CalendarDetailsSheet(state: CalendarUiState, viewModel: CalendarViewModel) {
    val close = { viewModel.select(null) }
    val occurrence = state.selectedOccurrence
    val task = state.selectedTask
    val assignment = state.selectedAssignment
    when {
        task != null -> TaskDetailsSheet(task, state.today, state.courses, state.courseNames, viewModel.interactions, onDismiss = close)
        occurrence != null -> Sheet(
            onDismiss = close,
            title = occurrence.kind.label,
        ) {
            CompositionLocalProvider(LocalFieldInset provides 0.dp) { EventDetails(occurrence, state, viewModel, onDone = {}) }
        }
        assignment != null -> Sheet(
            onDismiss = close,
            title = "Assignment",
        ) {
            CompositionLocalProvider(LocalFieldInset provides 0.dp) { AssignmentDetails(assignment, state, viewModel, onDone = {}) }
        }
    }
}
