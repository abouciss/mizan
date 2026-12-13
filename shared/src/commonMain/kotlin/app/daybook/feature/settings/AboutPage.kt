package app.daybook.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.ArabicName
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanMark
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.Wordmark

/** The app's version, as the desktop package and the iPhone bundle give it. */
const val AppVersion = "0.2.0"

/** The name and what it stands for, the version, and the typefaces it is set in. */
@Composable
internal fun AboutPage() {
    val colors = Mizan.colors
    Column(Modifier.padding(top = Spacing.xl, start = Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MizanMark(64.dp)
            Column(Modifier.padding(start = Spacing.l)) {
                Wordmark(size = 22f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArabicName(style = Mizan.type.arabic.copy(fontSize = Mizan.type.arabic.fontSize * 1.2f), color = colors.textPrimary)
                    Text("  Mīzān · balance, measure", style = Mizan.type.annotation, color = colors.textSecondary)
                }
            }
        }
        Text(
            "A personal system for keeping a term, and the rest of life, in balance: courses and grades, " +
                "tasks and deadlines, classes and the hours set aside to study. Structure without rigidity; " +
                "progress without pressure.",
            Modifier.padding(top = Spacing.xl),
            style = Mizan.type.annotation,
            color = colors.textPrimary,
            maxLines = 6,
        )
        SectionHeader("This copy", inset = false)
        Text("Version $AppVersion", Modifier.padding(start = Spacing.s, top = Spacing.s), style = Mizan.type.numeric, color = colors.textSecondary)
        Text(
            "Everything you write stays on this device. Sync, if you set it up, goes only to a server you run.",
            Modifier.padding(start = Spacing.s, top = Spacing.xs),
            style = Mizan.type.caption,
            color = colors.textSecondary,
            maxLines = 3,
        )
        SectionHeader("Typefaces", inset = false)
        Text(
            "Set in Cormorant Garamond, IBM Plex Sans and IBM Plex Mono. The Meem is drawn from Amiri. " +
                "All four are free under the SIL Open Font License.",
            Modifier.padding(start = Spacing.s, top = Spacing.s),
            style = Mizan.type.caption,
            color = colors.textSecondary,
            maxLines = 4,
        )
    }
}
