package app.daybook.designsystem

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TypographyTest {
    private val serif = FontFamily.Serif
    private val scales = mapOf(
        "desktop" to mizanTypography(serif, FontFamily.SansSerif, FontFamily.Monospace, FontFamily.Default),
        "phone" to mizanTouchTypography(serif, FontFamily.SansSerif, FontFamily.Monospace, FontFamily.Default),
    )

    private fun MizanTypography.roles(): Map<String, TextStyle> = mapOf(
        "title" to title, "heading" to heading, "greeting" to greeting, "annotation" to annotation,
        "body" to body, "bodyStrong" to bodyStrong, "entry" to entry, "control" to control,
        "label" to label, "caption" to caption, "captionStrong" to captionStrong,
        "numeric" to numeric, "index" to index, "arabic" to arabic,
    )

    @Test
    fun noStyleIsItalicOrSynthesised() {
        for ((scale, type) in scales) for ((role, style) in type.roles()) {
            assertEquals(FontStyle.Normal, style.fontStyle, "$scale $role is italic")
            assertEquals(FontSynthesis.None, style.fontSynthesis, "$scale $role may be faked")
        }
    }

    @Test
    fun theSerifSetsOnlyTitlesHeadingsAndAsides() {
        for ((scale, type) in scales) {
            val serifRoles = type.roles().filterValues { it.fontFamily == serif }.keys
            assertEquals(setOf("title", "heading", "greeting", "annotation"), serifRoles, scale)
        }
    }

    @Test
    fun hierarchyHoldsOnBothScales() {
        for ((scale, type) in scales) {
            assertTrue(type.title.fontSize.value > type.greeting.fontSize.value, "$scale: title over greeting")
            assertTrue(type.greeting.fontSize.value > type.heading.fontSize.value, "$scale: greeting over heading")
            assertTrue(type.entry.fontSize.value > type.body.fontSize.value, "$scale: what you write reads larger than a list")
            assertTrue(type.caption.fontSize.value < type.body.fontSize.value, "$scale: metadata under body")
        }
        val desktop = scales.getValue("desktop").roles()
        val phone = scales.getValue("phone").roles()
        for (role in desktop.keys) assertTrue(phone.getValue(role).fontSize.value >= desktop.getValue(role).fontSize.value, "phone $role smaller than desktop")
    }

    @Test
    fun aWrappingFieldSubmitsOnReturnAndFlattensPastes() {
        val old = TextFieldValue("Read chapter", TextRange(12))
        assertEquals(WrapEdit.Submit, wrapEdit(old, TextFieldValue("Read chapter\n")))
        assertEquals(WrapEdit.Submit, wrapEdit(old, TextFieldValue("Read\n chapter")))
        assertEquals(WrapEdit.Accept(TextFieldValue("Read chapter 4")), wrapEdit(old, TextFieldValue("Read chapter 4")))
        assertEquals("Read chapter 4 and 5", (wrapEdit(old, TextFieldValue("Read chapter 4\nand 5")) as WrapEdit.Accept).value.text)
    }
}
