package app.daybook.platform

import app.daybook.domain.importing.TextBlock
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The desktop picks calendar files with the system's file dialog. It has no text
 * recognition of its own, so screenshots and PDFs are read on the iPhone.
 */
actual object Importer {
    actual val canReadDocuments: Boolean = false

    actual suspend fun pick(source: PickSource, kinds: Set<FileKind>): PickedFile? = withContext(Dispatchers.IO) {
        if (FileKind.Calendar !in kinds) return@withContext null
        val dialog = FileDialog(null as Frame?, "Import a calendar", FileDialog.LOAD).apply {
            setFilenameFilter { _, name -> name.endsWith(".ics", ignoreCase = true) }
            file = "*.ics"
            isVisible = true
        }
        val name = dialog.file ?: return@withContext null
        val file = File(dialog.directory, name)
        PickedFile(file.name, FileKind.Calendar, file.readBytes())
    }

    actual suspend fun recognize(file: PickedFile): List<List<TextBlock>> =
        throw ImportException("Reading screenshots and PDFs works on the iPhone. On the desktop, import a calendar file (.ics).")
}
