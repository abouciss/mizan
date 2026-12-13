package app.daybook.prototypes.academic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm

/**
 * First launch: the page is already ruled and numbered like a new ledger, so the student
 * sees where the day will be written. One line of guidance, and the actions to begin.
 */
@Composable
fun EmptyTodayPage(data: SampleData, onGo: (Dest) -> Unit) {
    val compact = LocalCompact.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(0.56f)) {
                Txt(data.today.longName(), T.display(compact))
                VSpace(if (compact) 6.dp else 8.dp)
                Txt("Week ${data.termWeek} of ${data.termWeeks} in the ${data.termName.substringBefore(" ").lowercase()} term. Nothing has been entered yet.", T.lede(compact), maxLines = 2)
            }
            HSpace(if (compact) 36.dp else 56.dp)
            Colophon(data, Modifier.weight(0.44f).padding(top = 6.dp))
        }
        VSpace(if (compact) 20.dp else 30.dp)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(0.56f).fillMaxHeight()) {
                SectionHead(1, "The order of the day")
                BlankLedger(data.now.time, Modifier.fillMaxWidth().weight(1f))
            }
            HSpace(if (compact) 36.dp else 56.dp)
            Column(Modifier.weight(0.44f).fillMaxHeight()) {
                SectionHead(2, "Due today")
                BlankLines(if (compact) 3 else 4)
                VSpace(if (compact) 18.dp else 28.dp)
                SectionHead(3, "Deadlines ahead")
                BlankLines(if (compact) 3 else 4)
            }
        }
    }
}

/** Hour lines from 08:00, the margin figures in place, waiting for entries. */
@Composable
private fun BlankLedger(now: kotlinx.datetime.LocalTime, modifier: Modifier) = androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    BlankLedgerRows(now, ((maxHeight - 8.dp) / 12 - 1.dp).coerceIn(30.dp, if (LocalCompact.current) 36.dp else 46.dp))
}

@Composable
private fun BlankLedgerRows(now: kotlinx.datetime.LocalTime, rowH: androidx.compose.ui.unit.Dp) {
    val frac = (now.hour - 8) + now.minute / 60f
    val compact = LocalCompact.current
    val timeW = if (compact) 92.dp else 104.dp
    Box(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Column(Modifier.fillMaxWidth()) {
            for (h in 8..19) {
                Row(Modifier.fillMaxWidth().height(rowH), verticalAlignment = Alignment.CenterVertically) {
                    if (h != now.hour) Txt("${h.toString().padStart(2, '0')}:00", T.figure(compact).c(Ac.RuleStrong), Modifier.width(timeW))
                }
                HRule(Ac.Rule)
            }
        }
        // Now, 10:40, two thirds through the 10:00 line.
        Row(Modifier.fillMaxWidth().padding(top = (rowH + 1.dp) * frac).height(1.5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(timeW))
            Box(Modifier.weight(1f).fillMaxHeight().background(Ac.Burgundy))
        }
        Txt(now.hhmm(), T.figure(compact).c(Ac.Burgundy), Modifier.padding(top = (rowH + 1.dp) * frac - 10.dp).width(timeW))
        // The one line of guidance sits on the ledger, between the 09:00 and 11:00 lines.
        Column(Modifier.padding(start = timeW, top = (rowH + 1.dp) * 3 + 1.dp).background(Ac.Paper).padding(start = 18.dp, end = 12.dp, bottom = 14.dp)) {
            Box(Modifier.height(rowH * 2), contentAlignment = Alignment.CenterStart) {
                Txt("A new term’s page. Enter your courses and their weekly meetings, and each day will be set out here.",
                    T.lede(compact).c(Ac.Ink), maxLines = 2)
            }
            VSpace(if (compact) 6.dp else 10.dp)
            Row(verticalAlignment = Alignment.Bottom) {
                TextAction("Add a course", style = T.body(compact).c(Ac.Ink).copy(fontSize = T.section(compact).fontSize), active = true) { }
                HSpace(28.dp)
                TextAction("Add a task", style = T.body(compact).c(Ac.Ink2)) { }
                HSpace(24.dp)
                TextAction("Set the term dates", style = T.body(compact).c(Ac.Ink2)) { }
            }
        }
    }
}

@Composable
private fun BlankLines(n: Int) {
    val compact = LocalCompact.current
    Column {
        repeat(n) {
            Box(Modifier.fillMaxWidth().height(if (compact) 33.dp else 38.dp))
            HRule(Ac.Rule)
        }
    }
}
