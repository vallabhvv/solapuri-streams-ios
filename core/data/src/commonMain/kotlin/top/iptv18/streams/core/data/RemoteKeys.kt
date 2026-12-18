package top.iptv18.streams.core.data

/** Android's key codes (android.view.KeyEvent; fixed by the platform, checked by RemoteKeyCodesTest). */
object KeyCodes {
    const val DPAD_CENTER = 23
    const val ENTER = 66
    const val NUMPAD_ENTER = 160
    const val BACK = 4
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val CHANNEL_UP = 166
    const val PAGE_UP = 92
    const val CHANNEL_DOWN = 167
    const val PAGE_DOWN = 93
    const val MENU = 82
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_PLAY = 126
    const val MEDIA_PAUSE = 127
    const val MEDIA_STOP = 86
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val MEDIA_RECORD = 130
    const val DEL = 67
    const val INFO = 165
    const val GUIDE = 172
    const val PROG_RED = 183
    const val PROG_GREEN = 184
    const val PROG_YELLOW = 185
    const val PROG_BLUE = 186
}

/** Remote control keys that Settings › Remote control can map to actions. */
enum class RemoteKey(val label: String, vararg val codes: Int) {
    OK("OK", KeyCodes.DPAD_CENTER, KeyCodes.ENTER, KeyCodes.NUMPAD_ENTER),
    BACK("Back", KeyCodes.BACK),
    LEFT("Left", KeyCodes.DPAD_LEFT),
    RIGHT("Right", KeyCodes.DPAD_RIGHT),
    UP("Up", KeyCodes.DPAD_UP),
    DOWN("Down", KeyCodes.DPAD_DOWN),
    CH_UP("Pg+ (Ch+)", KeyCodes.CHANNEL_UP, KeyCodes.PAGE_UP),
    CH_DOWN("Pg− (Ch−)", KeyCodes.CHANNEL_DOWN, KeyCodes.PAGE_DOWN),
    MENU("Menu", KeyCodes.MENU),
    PLAY_PAUSE("Play/Pause", KeyCodes.MEDIA_PLAY_PAUSE, KeyCodes.MEDIA_PLAY, KeyCodes.MEDIA_PAUSE),
    STOP("Stop", KeyCodes.MEDIA_STOP),
    REWIND("Rewind (RW)", KeyCodes.MEDIA_REWIND),
    FAST_FORWARD("Fast forward (FF)", KeyCodes.MEDIA_FAST_FORWARD),
    RECORD("Record", KeyCodes.MEDIA_RECORD),
    BACKSPACE("Backspace", KeyCodes.DEL),
    INFO("Info", KeyCodes.INFO),
    GUIDE("Guide", KeyCodes.GUIDE),
    RED("Red", KeyCodes.PROG_RED),
    GREEN("Green", KeyCodes.PROG_GREEN),
    YELLOW("Yellow", KeyCodes.PROG_YELLOW),
    BLUE("Blue", KeyCodes.PROG_BLUE),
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

