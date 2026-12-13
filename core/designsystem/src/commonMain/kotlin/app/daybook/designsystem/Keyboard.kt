package app.daybook.designsystem

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp

/*
 * The keyboard on a phone, managed one way everywhere.
 *
 * Nothing slides the whole window up: the iPhone's view controller is told to leave focus
 * alone (OnFocusBehavior.DoNothing, in MainViewController), and the phone frame instead
 * ends its content at the keyboard's top (imePadding). A list or a sheet that shrinks
 * that way keeps its focused field in view by itself, so a field is never covered and
 * nothing is adjusted twice.
 *
 * The keyboard goes away the ways people expect on iOS:
 * - its own key: single-line fields always show Done (or the field's action) and leave
 *   focus when it's pressed (see TextField);
 * - a tap on nothing in particular: [dismissKeyboardOnTap];
 * - pulling the page down while typing: [dismissKeyboardOnPull];
 * - leaving: changing destination or closing a sheet clears focus, so no keyboard is left
 *   behind for a screen that is gone.
 *
 * Every dismissal clears focus as well as hiding the keyboard, so it doesn't spring back
 * when the next thing recomposes.
 */

/** Puts the keyboard away: the field loses focus, then the keyboard is hidden. */
@Composable
fun rememberDismissKeyboard(): () -> Unit {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(focus, keyboard) { { focus.clearFocus(force = true); keyboard?.hide() } }
}

/** True while the software keyboard takes up part of the screen. */
@Composable
fun keyboardVisible(): Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0

/**
 * A tap that nothing else took (bare page, a heading, the space between rows) puts the
 * keyboard away. Taps on fields, buttons and rows are theirs, and are left alone.
 */
@Composable
fun Modifier.dismissKeyboardOnTap(): Modifier {
    val dismiss = rememberDismissKeyboard()
    return pointerInput(dismiss) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            val up = waitForUpOrCancellation(pass = PointerEventPass.Final)
            if (up != null && !up.isConsumed && !down.isConsumed) dismiss()
        }
    }
}

/**
 * Pulling the page down by a finger's width while the keyboard is up puts it away, the way
 * iOS lists do. Only a person's own drag counts: a list scrolling a field into view, or
 * settling after a fling, leaves the keyboard be. Scrolling up, to read on while typing,
 * keeps it.
 */
@Composable
fun Modifier.dismissKeyboardOnPull(): Modifier {
    val dismiss = rememberDismissKeyboard()
    val keyboardUp by rememberUpdatedState(keyboardVisible())
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    var fingerDown by remember { mutableStateOf(false) }
    val connection = remember(dismiss, threshold) {
        object : NestedScrollConnection {
            var pulled = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!keyboardUp || !fingerDown || source != NestedScrollSource.UserInput) {
                    pulled = 0f
                } else if (available.y > 0f) {
                    pulled += available.y
                    if (pulled > threshold) { pulled = 0f; dismiss() }
                } else {
                    pulled = 0f
                }
                return Offset.Zero
            }
        }
    }
    return this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    fingerDown = event.changes.any { it.pressed }
                }
            }
        }
        .nestedScroll(connection)
}

/**
 * The few haptic taps the app uses, each for a moment that matters: a destination chosen,
 * a task done or reopened, a menu brought up by a long press, something confirmed. A
 * desktop has no motor, so these do nothing there.
 */
class Haptics internal constructor(private val feedback: androidx.compose.ui.hapticfeedback.HapticFeedback) {
    fun select() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    fun toggle(on: Boolean) = feedback.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    fun hold() = feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    fun confirm() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
}

@Composable
fun rememberHaptics(): Haptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Haptics(feedback) }
}
