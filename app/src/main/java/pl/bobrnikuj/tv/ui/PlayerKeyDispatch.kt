package pl.bobrnikuj.tv.ui

/**
 * Process-wide key bridge for the player. The Activity consults it in
 * [android.app.Activity.dispatchKeyEvent] / [android.app.Activity.onKeyDown]
 * so Back/OK work even when no view currently owns focus (some TV boxes drop
 * focus after the controller hides).
 */
object PlayerKeyDispatch {
    @Volatile
    var onKeyDown: ((Int) -> Boolean)? = null

    @Volatile
    var onBackPress: (() -> Unit)? = null

    /** Set by MainActivity to keep its dispatcher callbacks in sync. */
    @Volatile
    var backAvailabilityListener: ((Boolean) -> Unit)? = null

    fun setBackHandler(handler: (() -> Unit)?) {
        onBackPress = handler
        backAvailabilityListener?.invoke(handler != null)
    }
}
