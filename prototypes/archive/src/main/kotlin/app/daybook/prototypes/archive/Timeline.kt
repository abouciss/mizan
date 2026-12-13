package app.daybook.prototypes.archive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* A single day as a ruled ledger: hour rules, entries, a deadline margin, the present in vermilion. */

enum class SlotKind { Class, Study, Event, Exam }

data class Slot(
    val key: String,
    val start: Int,
    val end: Int,
    val title: String,
    val meta: String,
    val color: Color,
    val kind: SlotKind,
    /** e.g. "STUDY 1/4" or "CLASS" */
    val tag: String,
)

data class DueMark(val minute: Int, val time: String, val title: String, val meta: String, val kind: MarkKind)

/** Lays overlapping entries side by side: returns (lane, lanes) per item. */
fun <T> lanes(items: List<T>, start: (T) -> Int, end: (T) -> Int): Map<T, Pair<Int, Int>> {
    val sorted = items.sortedWith(compareBy(start, { -end(it) }))
    val out = HashMap<T, Pair<Int, Int>>()
    var cluster = mutableListOf<Pair<T, Int>>()
    var clusterEnd = Int.MIN_VALUE
    fun flush() {
        val n = (cluster.maxOfOrNull { it.second } ?: -1) + 1
        cluster.forEach { (t, lane) -> out[t] = lane to n }
        cluster = mutableListOf()
    }
    for (t in sorted) {
        if (start(t) >= clusterEnd) { flush(); clusterEnd = Int.MIN_VALUE }
        val used = cluster.filter { end(it.first) > start(t) }.map { it.second }.toSet()
        var lane = 0
        while (lane in used) lane++
        cluster.add(t to lane)
        clusterEnd = maxOf(clusterEnd, end(t))
    }
    flush()
    return out
}

@Composable
fun DayLedger(
    slots: List<Slot>,
    dues: List<DueMark>,
    fromHour: Int,
    toHour: Int,
    nowMinute: Int?,
    modifier: Modifier = Modifier,
    marginWidth: Dp = 190.dp,
    selected: String? = null,
    onSelect: (String) -> Unit = {},
    marginLabel: String? = "Timed deadlines",
) {
    BoxWithConstraints(modifier) {
        val labelW = 46.dp
        val hourH = maxHeight / (toHour - fromHour)
        fun y(min: Int): Dp = hourH * ((min - fromHour * 60) / 60f)
        val blocksW = maxWidth - labelW - marginWidth

        // the ruling
        Canvas(Modifier.fillMaxSize()) {
            val lx = labelW.toPx()
            val bx = (labelW + blocksW).toPx()
            for (h in fromHour..toHour) {
                val yy = y(h * 60).toPx().coerceAtMost(size.height - 1f)
                drawLine(Ink.Rule, Offset(0f, yy), Offset(size.width, yy), 1.dp.toPx())
                if (h < toHour) {
                    val hy = y(h * 60 + 30).toPx()
                    drawLine(
                        Ink.Rule, Offset(lx, hy), Offset(bx, hy), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 4.dp.toPx())),
                    )
                }
            }
            // the margin's own vertical rule, as in a ledger
            drawLine(Ink.Rule, Offset(bx + 8.dp.toPx(), 0f), Offset(bx + 8.dp.toPx(), size.height), 1.dp.toPx())
        }
        for (h in fromHour until toHour) {
            Txt(
                "${h.toString().padStart(2, '0')}:00", Type.meta(Ink.Ink3, 10.sp),
                Modifier.offset(0.dp, y(h * 60) + 3.dp),
            )
        }

        // entries
        val laneMap = lanes(slots, { it.start }, { it.end })
        for (s in slots) {
            val (lane, n) = laneMap[s] ?: (0 to 1)
            val w = (blocksW - 6.dp) / n
            val past = nowMinute != null && s.end <= nowMinute
            Box(
                Modifier.offset(labelW + 4.dp + w * lane, y(s.start) + 1.dp)
                    .size(w - 3.dp, y(s.end) - y(s.start) - 2.dp),
            ) { SlotBlock(s, past, selected == s.key) { onSelect(s.key) } }
        }

        // the deadline margin
        val mx = labelW + blocksW + 18.dp
        var floor = 0.dp
        for (d in dues.sortedBy { it.minute }) {
            val target = y(d.minute)
            val top = maxOf(target - 7.dp, floor)
            val markY = top + 7.dp
            // connector: from the entries' edge, along the hour, then into the mark
            Canvas(Modifier.offset(labelW + blocksW - 2.dp, minOf(target, markY)).size(mx - labelW - blocksW + 2.dp, maxOf(target, markY) - minOf(target, markY) + 1.dp)) {
                val ty = if (target <= markY) 0f else size.height - 1
                val my = if (target <= markY) size.height - 1 else 0f
                val knee = 8.dp.toPx()
                drawLine(Ink.Sumi, Offset(0f, ty), Offset(knee, ty), 1.dp.toPx())
                drawLine(Ink.Sumi, Offset(knee, ty), Offset(knee, my), 1.dp.toPx())
                drawLine(Ink.Sumi, Offset(knee, my), Offset(size.width, my), 1.dp.toPx())
            }
            Row(Modifier.offset(mx, top).width(marginWidth - 18.dp)) {
                Mark(d.kind, Modifier.padding(top = 3.dp), size = 8.dp)
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Txt(d.title, Type.body(size = 12.sp).copy(lineHeight = 15.sp))
                    Txt(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(Type.metaMedium(Ink.Sumi, 10.sp).toSpanStyle()); append(d.time); pop()
                            append("  ·  " + d.meta)
                        },
                        Type.meta(Ink.Ink3, 10.sp),
                    )
                }
            }
            floor = top + 36.dp
        }

        if (marginLabel != null) Txt(marginLabel.uppercase(), Type.label(Ink.Ink4, 8.5.sp), Modifier.offset(mx, 6.dp))

        // the present
        if (nowMinute != null && nowMinute in fromHour * 60..toHour * 60) {
            val ny = y(nowMinute)
            Canvas(Modifier.offset(0.dp, ny).fillMaxWidth().height(1.dp)) {
                drawLine(Ink.Vermilion, Offset(labelW.toPx() - 6.dp.toPx(), 0f), Offset(size.width, 0f), 1.dp.toPx())
            }
            Canvas(Modifier.offset(labelW - 3.5.dp, ny - 3.dp).size(7.dp)) { drawCircle(Ink.Vermilion) }
            Box(Modifier.offset(0.dp, ny - 8.dp).background(Ink.Paper).padding(end = 3.dp)) {
                Txt(
                    "${(nowMinute / 60).toString().padStart(2, '0')}:${(nowMinute % 60).toString().padStart(2, '0')}",
                    Type.metaMedium(Ink.Vermilion, 10.5.sp),
                )
            }
        }
    }
}

@Composable
private fun SlotBlock(s: Slot, past: Boolean, selected: Boolean, onClick: () -> Unit) {
    val i = interaction(onClick)
    val fade = if (past) 0.5f else 1f
    val ink = s.color.copy(alpha = fade)
    val fill = when (s.kind) {
        SlotKind.Class -> Ink.wash(s.color, if (past) 0.06f else 0.12f)
        SlotKind.Event -> Ink.Sheet.copy(alpha = if (past) 0.5f else 1f)
        else -> Color.Transparent
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().then(i.modifier).background(fill).drawBehind {
            val bw = 3.dp.toPx()
            when (s.kind) {
                SlotKind.Study -> {
                    drawLine(
                        ink, Offset(bw / 2, 0f), Offset(bw / 2, size.height), bw,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                    )
                    drawRect(Ink.Rule, Offset(bw, 0f), Size(size.width - bw, size.height), style = Stroke(1.dp.toPx()))
                }
                SlotKind.Exam -> {
                    drawRect(Ink.Sumi, Offset.Zero, size, style = Stroke(1.dp.toPx()))
                    drawRect(ink, Offset.Zero, Size(bw, size.height))
                }
                else -> drawRect(ink, Offset.Zero, Size(bw, size.height))
            }
            if (selected || i.hovered) drawRect(
                if (selected) Ink.Sumi else Ink.Ink3, Offset.Zero, size, style = Stroke(1.dp.toPx()),
            )
        }.padding(start = 11.dp, end = 8.dp, top = 4.dp),
    ) {
        val two = maxHeight >= 30.dp
        val titleColor = if (past) Ink.Ink3 else Ink.Sumi
        if (two) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(s.title, Type.bodyStrong(titleColor, 12.5.sp), Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(8.dp))
                    Txt(s.tag, Type.label(if (past) Ink.Ink4 else Ink.Ink3, 8.5.sp))
                }
                Txt(s.meta, Type.meta(if (past) Ink.Ink4 else Ink.Ink3, 10.5.sp))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(s.title, Type.bodyStrong(titleColor, 12.sp), Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Txt(s.meta, Type.meta(Ink.Ink3, 10.sp))
            }
        }
    }
}
