package app.daybook.domain.importing

/**
 * A run of text recognised on a page (a line, or a word group), with where it sits.
 * Coordinates are fractions of the page, from its top-left corner: [x] and [y] are the
 * block's top-left, so a page reads the same whatever its resolution.
 */
data class TextBlock(val text: String, val x: Float, val y: Float, val width: Float, val height: Float) {
    val centerX: Float get() = x + width / 2
    val centerY: Float get() = y + height / 2
    val bottom: Float get() = y + height
    val right: Float get() = x + width
}
