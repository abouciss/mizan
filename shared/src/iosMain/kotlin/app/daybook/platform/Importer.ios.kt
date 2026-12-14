@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.daybook.platform

import app.daybook.domain.importing.TextBlock
import kotlin.concurrent.AtomicInt
import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeCalendarEvent
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * The iPhone's part of importing. Screenshots come from the photo library through the
 * system photo picker, PDFs and calendar files from Files through the document picker;
 * neither needs a permission prompt, since the user chooses the one item shared. Text is
 * read by Vision, Apple's on-device recognition: nothing leaves the phone.
 */
actual object Importer {
    actual val canReadDocuments: Boolean = true

    /** The picker's delegate, held while the picker is on screen: UIKit keeps it weakly. */
    private var delegate: NSObject? = null

    /** Pages of a PDF read at most, so a whole handbook can't stall the phone. */
    private const val MaxPages = 10

    /** The longest side, in pixels, a PDF page is drawn at for recognition. */
    private const val MaxPagePixels = 2500.0

    actual suspend fun pick(source: PickSource, kinds: Set<FileKind>): PickedFile? = withContext(Dispatchers.Main) {
        val presenter = topViewController() ?: return@withContext null
        when (source) {
            PickSource.Photos -> pickPhoto(presenter)
            PickSource.Files -> pickDocument(presenter, kinds)
        }
    }

    actual suspend fun recognize(file: PickedFile): List<List<TextBlock>> {
        val pages: List<CGImageRef?> = when (file.kind) {
            FileKind.Calendar -> throw ImportException("That's a calendar file; import it as a school calendar.")
            FileKind.Image -> {
                val image = UIImage.imageWithData(file.bytes.toNSData())
                    ?: throw ImportException("That image couldn't be opened.")
                listOf(image.CGImage)
            }
            FileKind.Pdf -> withContext(Dispatchers.Main) { renderPdf(file.bytes) }
        }
        val blocks = withContext(Dispatchers.Default) { pages.map { image -> image?.let(::readText).orEmpty() } }
        if (blocks.all { it.isEmpty() }) throw ImportException("No text found. Try a sharper screenshot, or the PDF itself.")
        return blocks
    }

    // region Picking

    private suspend fun pickPhoto(presenter: UIViewController): PickedFile? = suspendCancellableCoroutine { cont ->
        val once = Once(cont)
        val configuration = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter
            selectionLimit = 1
        }
        val picker = PHPickerViewController(configuration)
        val pickerDelegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, null)
                delegate = null
                val result = didFinishPicking.firstOrNull() as? PHPickerResult
                if (result == null) {
                    // Cancelled: the picker finishes with nothing chosen.
                    once.resume(null)
                    return
                }
                result.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data: NSData?, _: NSError? ->
                    once.resume(data?.let { PickedFile(result.itemProvider.suggestedName ?: "Screenshot", FileKind.Image, it.toByteArray()) })
                }
            }
        }
        delegate = pickerDelegate
        picker.delegate = pickerDelegate
        presenter.presentViewController(picker, animated = true, completion = null)
        cont.invokeOnCancellation { delegate = null }
    }

    private suspend fun pickDocument(presenter: UIViewController, kinds: Set<FileKind>): PickedFile? = suspendCancellableCoroutine { cont ->
        val once = Once(cont)
        val types = buildList<UTType> {
            if (FileKind.Pdf in kinds) add(UTTypePDF)
            if (FileKind.Image in kinds) add(UTTypeImage)
            if (FileKind.Calendar in kinds) {
                UTType.typeWithFilenameExtension("ics")?.let(::add)
                UTType.typeWithIdentifier("com.apple.ical.ics")?.let(::add)
                add(UTTypeCalendarEvent)
            }
        }.distinct()
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val pickerDelegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                delegate = null
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
                once.resume(url?.let(::readPickedFile))
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                delegate = null
                once.resume(null)
            }
        }
        delegate = pickerDelegate
        picker.delegate = pickerDelegate
        picker.allowsMultipleSelection = false
        presenter.presentViewController(picker, animated = true, completion = null)
        cont.invokeOnCancellation { delegate = null }
    }

    /** Reads a picked file. A copy is in the app's own sandbox, but the scope is asked for anyway, as Files may hand over the original. */
    private fun readPickedFile(url: NSURL): PickedFile? {
        val scoped = url.startAccessingSecurityScopedResource()
        try {
            val data = NSData.dataWithContentsOfURL(url) ?: return null
            val name = url.lastPathComponent ?: "File"
            val kind = when (url.pathExtension?.lowercase()) {
                "pdf" -> FileKind.Pdf
                "ics", "ical", "ifb", "icalendar" -> FileKind.Calendar
                else -> FileKind.Image
            }
            return PickedFile(name, kind, data.toByteArray())
        } finally {
            if (scoped) url.stopAccessingSecurityScopedResource()
        }
    }

    /** The controller on top of everything, so a picker opens over any sheet already showing. */
    private fun topViewController(): UIViewController? {
        @Suppress("DEPRECATION")
        var top = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (top?.presentedViewController != null) top = top.presentedViewController
        return top
    }

    // endregion

    // region Reading

    /**
     * Draws each page of a PDF (the first [MaxPages]) as an image: Vision reads pixels,
     * and this way text PDFs and scanned ones are read alike.
     */
    private fun renderPdf(bytes: ByteArray): List<CGImageRef?> {
        val document = PDFDocument(data = bytes.toNSData())
        val count = document.pageCount.toInt()
        if (count == 0) throw ImportException("That PDF couldn't be opened.")
        return (0 until minOf(count, MaxPages)).map { index ->
            val page = document.pageAtIndex(index.toULong()) ?: return@map null
            val (width, height) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { size.width to size.height }
            // Twice the page's own size reads small print well; very large pages are capped.
            val scale = minOf(2.0, MaxPagePixels / maxOf(width, height, 1.0))
            page.thumbnailOfSize(CGSizeMake(width * scale, height * scale), kPDFDisplayBoxMediaBox).CGImage
        }
    }

    /** One page's text, by Vision, with positions turned to top-left fractions of the page. */
    private fun readText(image: CGImageRef): List<TextBlock> {
        val request = VNRecognizeTextRequest().apply {
            recognitionLevel = VNRequestTextRecognitionLevelAccurate
            // Course codes, rooms and times are not words: correction would "fix" them.
            usesLanguageCorrection = false
            recognitionLanguages = listOf("en-US", "fr-FR")
        }
        val handler = VNImageRequestHandler(cGImage = image, options = emptyMap<Any?, Any?>())
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            if (!handler.performRequests(listOf(request), error.ptr)) {
                throw ImportException("The text couldn't be read: ${error.value?.localizedDescription ?: "unknown error"}.")
            }
        }
        return request.results.orEmpty().mapNotNull { result ->
            val observation = result as? VNRecognizedTextObservation ?: return@mapNotNull null
            val text = (observation.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string?.trim()
            if (text.isNullOrEmpty()) return@mapNotNull null
            // Vision measures from the bottom-left corner; the app reads from the top-left.
            observation.boundingBox.useContents {
                TextBlock(
                    text = text,
                    x = origin.x.toFloat(),
                    y = (1.0 - (origin.y + size.height)).toFloat(),
                    width = size.width.toFloat(),
                    height = size.height.toFloat(),
                )
            }
        }
    }

    // endregion
}

/** Resumes a continuation once, whichever thread the system calls back on. */
private class Once<T>(private val cont: CancellableContinuation<T>) {
    private val done = AtomicInt(0)
    fun resume(value: T) {
        if (done.compareAndSet(0, 1) && cont.isActive) cont.resume(value)
    }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.toULong()) }
