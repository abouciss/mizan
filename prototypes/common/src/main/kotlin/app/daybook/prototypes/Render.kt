@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package app.daybook.prototypes

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/** Window sizes every screen is rendered at: a large desktop window and a smaller laptop one. */
val RenderSizes = listOf("wide" to (1440 to 900), "compact" to (1180 to 760))

/** Writes `<out>/<direction>/<size>-<screen>.png` for every screen and size. */
fun renderDirection(direction: Direction, out: String, screens: List<Screen> = Screen.entries) {
    val dir = File(out, direction.id).apply { mkdirs() }
    for ((sizeName, size) in RenderSizes) {
        for (screen in screens) {
            val (w, h) = size
            ImageComposeScene(w, h, Density(1f)) { direction.Show(screen) }.use { scene ->
                scene.render(0)
                scene.render(16_000_000) // a second frame, so layout and text have settled
                val image = scene.render(32_000_000)
                val png = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
                File(dir, "$sizeName-${screen.id}.png").writeBytes(png)
            }
        }
    }
    println("Rendered ${direction.name} to ${dir.absolutePath}")
}
