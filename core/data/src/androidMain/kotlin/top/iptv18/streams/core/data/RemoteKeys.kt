package top.iptv18.streams.core.data

import android.view.KeyEvent

/** Remote control keys that Settings › Remote control can map to actions. */
enum class RemoteKey(val label: String, vararg val codes: Int) {
    OK("OK", KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER),
    BACK("Back", KeyEvent.KEYCODE_BACK),
    LEFT("Left", KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT("Right", KeyEvent.KEYCODE_DPAD_RIGHT),
    UP("Up", KeyEvent.KEYCODE_DPAD_UP),
    DOWN("Down", KeyEvent.KEYCODE_DPAD_DOWN),
    CH_UP("Pg+ (Ch+)", KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP),
    CH_DOWN("Pg− (Ch−)", KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN),
    MENU("Menu", KeyEvent.KEYCODE_MENU),
    PLAY_PAUSE("Play/Pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE),
    STOP("Stop", KeyEvent.KEYCODE_MEDIA_STOP),
    REWIND("Rewind (RW)", KeyEvent.KEYCODE_MEDIA_REWIND),
    FAST_FORWARD("Fast forward (FF)", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
    RECORD("Record", KeyEvent.KEYCODE_MEDIA_RECORD),
    BACKSPACE("Backspace", KeyEvent.KEYCODE_DEL),
    INFO("Info", KeyEvent.KEYCODE_INFO),
    GUIDE("Guide", KeyEvent.KEYCODE_GUIDE),
    RED("Red", KeyEvent.KEYCODE_PROG_RED),
    GREEN("Green", KeyEvent.KEYCODE_PROG_GREEN),
    YELLOW("Yellow", KeyEvent.KEYCODE_PROG_YELLOW),
    BLUE("Blue", KeyEvent.KEYCODE_PROG_BLUE),
    ;

    val navigation: Boolean get() = this == OK || this == BACK || this == LEFT || this == RIGHT || this == UP || this == DOWN

    companion object {
        fun of(code: Int): RemoteKey? = entries.firstOrNull { code in it.codes }
    }
}

/** What a key does in the full-screen player. */
enum class PlayerKeyAction(val label: String) {
    NONE("Do nothing"),
    INFO("Show info panel"),
    MENU("Show menu"),
    BACK("Go back"),
    STOP("Stop playback"),
    CHANNELS("Show channels list"),
    RECENT("Recent channels"),
    LAST_CHANNEL("Turn on most recent channel"),
    NEXT_CHANNEL("Turn on next channel"),
    PREV_CHANNEL("Turn on previous channel"),
    GUIDE("Show TV guide"),
    PLAY_PAUSE("Play/pause"),
    SEEK_BACK("Rewind (live: with catch-up)"),
    SEEK_FORWARD("Fast forward"),
    GO_LIVE("Go to live stream"),
    RECORD("Start/stop recording"),
    FAVOURITE("Change favourite status"),
    CATCHUP("Catch-up"),
    SETTINGS("Settings"),
    MULTIVIEW("Multiview"),
    AUDIO("Audio tracks"),
    SUBTITLES("Subtitles"),
    ASPECT("Picture size"),
    SLEEP("Sleep timer"),
}

/** What a key does in the TV guide (the D-pad, OK and Back keep moving through the guide). */
enum class GuideKeyAction(val label: String) {
    NONE("Do nothing"),
    OPTIONS("Show programme options"),
    MENU("Show menu"),
    GROUPS("Show groups"),
    PAGE_UP("Page scroll channels up"),
    PAGE_DOWN("Page scroll channels down"),
    RETURN_TO_PLAYER("Return to player"),
    FAVOURITE("Change favourite status"),
    REMINDER("Set reminder"),
    NOW("Back to current programs"),
    SEARCH("Search"),
    RECORDINGS("Recordings"),
    SETTINGS("Settings"),
}

/** Key → action, per screen, with the app's defaults (Settings › Remote control › Restore to defaults). */
object RemoteMap {
    const val PLAYER_PREFIX = "rk_player_"
    const val GUIDE_PREFIX = "rk_guide_"

    /** Keys listed for the player: every key, short and long press. */
    val playerKeys: List<Pair<RemoteKey, Boolean>> = RemoteKey.entries.flatMap { listOf(it to false, it to true) }

    /** Keys listed for the guide: the ones that do not move through it. */
    val guideKeys: List<Pair<RemoteKey, Boolean>> = RemoteKey.entries.filter { !it.navigation }.flatMap { listOf(it to false, it to true) }

    fun name(key: RemoteKey, long: Boolean) = (if (long) "LONG_" else "") + key.name
    fun label(key: RemoteKey, long: Boolean) = (if (long) "Long " else "") + key.label

    fun playerDefault(key: RemoteKey, long: Boolean, tv: Boolean): PlayerKeyAction = when (name(key, long)) {
        "OK" -> PlayerKeyAction.INFO
        "LONG_OK" -> PlayerKeyAction.MENU
        "BACK" -> PlayerKeyAction.BACK
        "LEFT" -> PlayerKeyAction.CHANNELS
        "RIGHT" -> PlayerKeyAction.LAST_CHANNEL
        "UP", "CH_UP" -> PlayerKeyAction.NEXT_CHANNEL
        "DOWN", "CH_DOWN" -> PlayerKeyAction.PREV_CHANNEL
        "LONG_UP" -> PlayerKeyAction.RECENT
        "MENU" -> PlayerKeyAction.MENU
        "PLAY_PAUSE" -> PlayerKeyAction.PLAY_PAUSE
        "LONG_PLAY_PAUSE" -> PlayerKeyAction.GO_LIVE
        "STOP" -> PlayerKeyAction.STOP
        "REWIND" -> PlayerKeyAction.SEEK_BACK
        "FAST_FORWARD" -> PlayerKeyAction.SEEK_FORWARD
        "RECORD" -> PlayerKeyAction.RECORD
        "BACKSPACE", "GUIDE" -> PlayerKeyAction.GUIDE
        "INFO" -> PlayerKeyAction.INFO
        "RED" -> PlayerKeyAction.FAVOURITE
        "GREEN" -> PlayerKeyAction.CHANNELS
        "YELLOW" -> PlayerKeyAction.MENU
        "BLUE" -> PlayerKeyAction.SETTINGS
        else -> PlayerKeyAction.NONE
    }

    fun guideDefault(key: RemoteKey, long: Boolean): GuideKeyAction = when (name(key, long)) {
        "CH_UP", "REWIND" -> GuideKeyAction.PAGE_UP
        "CH_DOWN", "FAST_FORWARD" -> GuideKeyAction.PAGE_DOWN
        "LONG_MENU" -> GuideKeyAction.SEARCH
        // The Menu (options) key opens the highlighted channel's options, like a held OK.
        "MENU", "PLAY_PAUSE", "INFO", "GREEN" -> GuideKeyAction.OPTIONS
        "STOP", "RED" -> GuideKeyAction.FAVOURITE
        "RECORD" -> GuideKeyAction.RECORDINGS
        "BACKSPACE" -> GuideKeyAction.RETURN_TO_PLAYER
        "GUIDE", "YELLOW" -> GuideKeyAction.GROUPS
        "BLUE" -> GuideKeyAction.SETTINGS
        else -> GuideKeyAction.NONE
    }

    fun player(o: AppOptions, key: RemoteKey, long: Boolean, tv: Boolean): PlayerKeyAction =
        (o.raw[PLAYER_PREFIX + name(key, long)] as? String)?.let { v -> PlayerKeyAction.entries.firstOrNull { it.name == v } } ?: playerDefault(key, long, tv)

    fun guide(o: AppOptions, key: RemoteKey, long: Boolean): GuideKeyAction =
        (o.raw[GUIDE_PREFIX + name(key, long)] as? String)?.let { v -> GuideKeyAction.entries.firstOrNull { it.name == v } } ?: guideDefault(key, long)
}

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
