package app.daybook.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.daybook.App
import app.daybook.core.appModule
import app.daybook.core.platformModule
import org.koin.core.context.startKoin
import java.awt.Dimension

fun main() {
    startKoin { modules(platformModule(), appModule) }
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Daybook",
            state = rememberWindowState(size = DpSize(1100.dp, 720.dp)),
        ) {
            window.minimumSize = Dimension(720, 480)
            App()
        }
    }
}
