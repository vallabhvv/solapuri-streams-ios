package top.iptv18.streams.core.data

import android.view.KeyEvent

/**
 * Held OK on remotes that send no repeats while a key is held: once OK has been down for the long-press time
 * without a repeat or a release, one repeat is sent through [dispatch] (the activity's own key handling), so every
 * screen sees a held OK exactly as from other remotes. A real repeat or the release cancels it.
 */
class HeldOkRepeat(private val dispatch: (KeyEvent) -> Boolean) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var pending: Runnable? = null

    /** Call first in the activity's dispatchKeyEvent, for every key event. */
    fun onKey(event: KeyEvent) {
        if (RemoteKey.of(event.keyCode) != RemoteKey.OK) return
        cancel()
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val repeat = Runnable {
                pending = null
                dispatch(KeyEvent.changeTimeRepeat(event, android.os.SystemClock.uptimeMillis(), 1, event.flags or KeyEvent.FLAG_LONG_PRESS))
            }
            pending = repeat
            main.postDelayed(repeat, android.view.ViewConfiguration.getLongPressTimeout().toLong())
        }
    }

    fun cancel() {
        pending?.let(main::removeCallbacks)
        pending = null
    }
}

/**
 * Short and long presses of one key: a key with a long-press action waits for the release (short) or the first
 * repeat (long); other keys act at once (and again while held, for zapping and seeking).
 */
class RemotePress {
    private var pending = -1
    private var longDone = false
    private var handled = -1

    /** [run] performs the short (false) or long (true) action and returns whether it did something. */
    fun handle(event: KeyEvent, hasLong: Boolean, run: (Boolean) -> Boolean): Boolean {
        val code = event.keyCode
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (hasLong) {
                if (event.repeatCount == 0) {
                    pending = code
                    longDone = false
                    return true
                }
                if (pending == code) {
                    if (!longDone) {
                        longDone = true
                        run(true)
                    }
                    return true
                }
            }
            val did = run(false)
            if (did) handled = code
            return did
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (pending == code) {
                pending = -1
                if (!longDone) run(false)
                return true
            }
            if (handled == code) {
                handled = -1
                return true
            }
        }
        return false
    }
}
