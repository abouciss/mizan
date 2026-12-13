package app.daybook.designsystem

/**
 * State of a value that is read asynchronously, as screens see it. "Empty" is
 * Ready with an empty value. Rendered by [AsyncContent].
 */
sealed interface Async<out T> {
    data object Loading : Async<Nothing>
    data class Failed(val message: String) : Async<Nothing>
    data class Ready<T>(val value: T) : Async<T>
}

/** The value once ready; null while loading or after a failure. */
val <T> Async<T>.valueOrNull: T? get() = (this as? Async.Ready)?.value
