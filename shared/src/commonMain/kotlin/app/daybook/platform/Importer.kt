package app.daybook.platform

import app.daybook.domain.importing.TextBlock

/** What a picked file is, by its contents. */
enum class FileKind { Image, Pdf, Calendar }

/** Where the user picks from: the photo library (screenshots live there) or files. */
enum class PickSource { Photos, Files }

/** A file the user picked, read into memory. */
class PickedFile(val name: String, val kind: FileKind, val bytes: ByteArray)

/**
 * The device's part of importing: picking a file and reading the text in it. Everything
 * happens on the device; nothing is sent anywhere.
 */
expect object Importer {
    /** True where screenshots and PDFs can be read (the iPhone's own text recognition). */
    val canReadDocuments: Boolean

    /**
     * Asks the user for a file of one of [kinds] from [source]; null if they cancel.
     * Calendar files come from [PickSource.Files] only.
     */
    suspend fun pick(source: PickSource, kinds: Set<FileKind>): PickedFile?

    /**
     * The text of an image, or of each page of a PDF: one list of blocks per page.
     * Throws [ImportException] with a message for the user when it can't be read.
     */
    suspend fun recognize(file: PickedFile): List<List<TextBlock>>
}

/** Something the user should be told about a file that couldn't be read. */
class ImportException(message: String) : Exception(message)
