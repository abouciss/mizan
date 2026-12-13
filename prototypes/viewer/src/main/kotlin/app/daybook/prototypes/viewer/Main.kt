package app.daybook.prototypes.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.daybook.prototypes.Screen
import app.daybook.prototypes.Show
import app.daybook.prototypes.academic.AcademicDirection
import app.daybook.prototypes.archive.ArchiveDirection
import app.daybook.prototypes.observatory.ObservatoryDirection
import app.daybook.prototypes.swiss.SwissDirection

private val Directions = listOf(ArchiveDirection, SwissDirection, AcademicDirection, ObservatoryDirection)

/**
 * Side-by-side viewer for the art-direction prototypes. A neutral strip on top picks the
 * direction (keys 1-4) and the screen (left and right arrows); the rest is the prototype.
 */
fun main() = application {
    var direction by remember { mutableStateOf(0) }
    var screen by remember { mutableStateOf(0) }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Daybook · art direction prototypes",
        state = rememberWindowState(size = DpSize(1440.dp, 940.dp)),
        onKeyEvent = { e ->
            if (e.type != KeyEventType.KeyDown) return@Window false
            when (e.key) {
                Key.One -> direction = 0
                Key.Two -> direction = 1
                Key.Three -> direction = 2
                Key.Four -> direction = 3
                Key.DirectionRight -> screen = (screen + 1) % Screen.entries.size
                Key.DirectionLeft -> screen = (screen + Screen.entries.size - 1) % Screen.entries.size
                else -> return@Window false
            }
            true
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(32.dp).background(Color(0xFF101010)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Directions.forEachIndexed { i, d -> Choice("${i + 1}  ${d.name}", i == direction) { direction = i } }
                Spacer(Modifier.weight(1f))
                Screen.entries.forEachIndexed { i, s -> Choice(s.label, i == screen) { screen = i } }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { Directions[direction].Show(Screen.entries[screen]) }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    BasicText(
        label,
        Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        style = TextStyle(color = if (selected) Color.White else Color(0xFF8A8A8A), fontSize = 12.sp),
    )
    Spacer(Modifier.width(2.dp))
}
