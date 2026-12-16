package top.iptv18.streams.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn


/** How much video is buffered before playback starts (and after a stall). */
enum class BufferSize(val label: String, val startMs: Int, val rebufferMs: Int) {
    NONE("None", 300, 1_000),
    SMALL("Small", 500, 1_500),
    MEDIUM("Medium", 1_500, 3_000),
    LARGE("Large", 3_000, 5_000),
    VERY_LARGE("Very large", 6_000, 8_000),
}

/** Settings › Appearance › Font size: scales all text. */
enum class FontSize(val label: String, val scale: Float) {
    SMALL("Small", 1f), MEDIUM("Medium", 1.1f), LARGE("Large", 1.2f), VERY_LARGE("Very large", 1.32f),
}

/** Colours offered in Settings › Appearance › Color theme. [BRAND] keeps Solapuri Streams' own colours. */
enum class ThemeColor(val label: String, val argb: Long) {
    BRAND("Solapuri (default)", 0),
    RED("Red", 0xFFF44336), PINK("Pink", 0xFFE91E63), PURPLE("Purple", 0xFF9C27B0), INDIGO("Indigo", 0xFF3F51B5),
    BLUE("Blue", 0xFF2196F3), CYAN("Cyan", 0xFF00BCD4), TEAL("Teal", 0xFF009688), GREEN("Green", 0xFF4CAF50),
    LIME("Lime", 0xFFCDDC39), YELLOW("Yellow", 0xFFFFEB3B), AMBER("Amber", 0xFFFFC107), ORANGE("Orange", 0xFFFF9800),
    BROWN("Brown", 0xFF795548), GREY("Grey", 0xFF9E9E9E), BLUE_GREY("Blue grey", 0xFF607D8B),
    DARK_GREY("Dark grey", 0xFF424242), DARK("Dark", 0xFF212121), BLACK("Black", 0xFF000000),
}

/** Order of groups (Manage groups › Groups sorting). */
enum class GroupSort(val label: String) { DEFAULT("Default"), PLAYLIST("By order in playlist"), NAME("By name"), MANUAL("Manual") }

/** Order of channels in the TV guide (Appearance › TV guide › Channels sorting). */
enum class ChannelSort(val label: String) { PLAYLIST("By order in playlist"), NUMBER("By number"), NAME("By name"), MANUAL("Manual") }

/** Parental controls › Don't require PIN after unlocking. */
enum class PinGrace(val label: String, val minutes: Int) {
    FIVE("5 minutes", 5), FIFTEEN("15 minutes", 15), THIRTY("30 minutes", 30),
    HOUR("1 hour", 60), UNTIL_EXIT("Until the app is closed", Int.MAX_VALUE),
}

/** Option keys and their defaults (one place, so Settings, the player and backup agree). */
object Opt {
    // General
    const val LAST_CHANNEL = "last_channel_on_start"
    const val PIP_HOME = "pip_on_home"
    const val CONFIRM_EXIT = "confirm_exit"
    const val AUTO_BOOT = "auto_start_boot"
    const val AUTO_WAKE = "auto_start_wake"
    const val USER_AGENT = "user_agent"
    const val UDP_PROXY = "udp_proxy"
    // Playback
    const val BUFFER = "buffer_size"
    const val SOFTWARE_AUDIO = "software_audio"
    const val SOFTWARE_VIDEO = "software_video"
    /** Deinterlace: "auto" (interlaced streams only), "on" or "off". */
    const val DEINTERLACE = "deinterlace"
    const val SURROUND = "surround_first"
    const val PASSTHROUGH = "audio_passthrough"
    const val SKIP = "skip_seconds"
    const val AFR_TV = "afr_tv"
    const val AFR_VOD = "afr_vod"
    const val AFR_50_60 = "afr_50_60_only"
    const val AFR_RESOLUTION = "afr_resolution"
    const val AFR_DELAY = "afr_delay_sec"
    // EPG
    const val EPG_HOURS = "epg_update_hours"
    const val EPG_START = "epg_update_on_start"
    // Parental
    const val PIN_SETTINGS = "pin_for_settings"
    const val PIN_PLAYLISTS = "pin_for_playlists"
    const val PIN_EPG = "pin_for_epg"
    const val PIN_CHANNEL_OPTIONS = "pin_for_channel_options"
    const val PIN_GROUP_OPTIONS = "pin_for_group_options"
    const val PIN_GRACE = "pin_grace"
    const val PIN_CHANNELS_ONLY = "pin_not_for_channels"
    const val PIN_KEYBOARD = "pin_keyboard"
    // Appearance › TV guide
    const val GUIDE_SORT = "guide_channel_sort"
    const val GUIDE_PREVIEW = "guide_preview"
    const val GUIDE_NUMBERS = "guide_numbers"
    const val GUIDE_NAMES = "guide_names"
    const val GUIDE_TWO_LINE_NAMES = "guide_two_line_names"
    const val GUIDE_CATCHUP_ICON = "guide_catchup_icon"
    const val GUIDE_HIGHLIGHT_CHANNEL = "guide_highlight_channel"
    const val GUIDE_TWO_LINE_TITLES = "guide_two_line_titles"
    const val GUIDE_HIGHLIGHT_NOW = "guide_highlight_now"
    const val GUIDE_PROGRESS_ONLY = "guide_progress_only"
    const val GUIDE_NOW_LINE = "guide_now_line_full"
    const val GUIDE_ANIMATED = "guide_animated_scroll"
    const val GUIDE_BACK_TO_NOW = "guide_back_to_now"
    const val GUIDE_DIM_PAST = "guide_dim_past"
    // Appearance › Player
    const val PANELS_TIMEOUT = "panels_timeout_sec"
    const val BLACK_ON_SWITCH = "black_screen_on_switch"
    const val CLOCK = "player_clock"
    /** Player display mode: the default for channels and for videos, and per-item choices (JSON {item: mode}). */
    const val ASPECT_LIVE = "player_aspect_live"
    const val ASPECT_VOD = "player_aspect_vod"
    const val ASPECT_ITEMS = "player_aspect_items"
    const val INFO_CLOCK = "info_show_clock"
    const val INFO_DATE = "info_show_date"
    const val INFO_GROUP = "info_show_group"
    const val INFO_DESCRIPTION = "info_show_description"
    const val INFO_MEDIA = "info_show_media"
    const val INFO_RESOLUTION = "info_resolution_numbers"
    const val INFO_ON_SWITCH = "info_on_switch"
    const val INFO_CARD = "info_card_style"
    const val CHANNEL_NAMES_EDITOR = "channel_names_editor"
    const val LOGOS_FROM_EPG = "logos_prefer_epg"
    const val P_CHANNEL_NAME = "playlist_channel_name_"
    const val INFO_PROGRAM_TEXT = "info_program_description"
    const val INFO_TEXT_ON_SWITCH_ONLY = "info_description_switch_only"
    const val LIST_PROGRAMS = "list_show_programs"
    const val LIST_AUTOPLAY = "list_autoplay"
    const val LIST_STAY = "list_stay_on_switch"
    const val HISTORY_DAYS = "history_days"
    const val HISTORY_DELAY = "history_delay_sec"
    const val RECENT_COUNT = "recent_count"
    const val RECENT_DELAY = "recent_delay_sec"
    const val MENU_HIDDEN = "menu_hidden"
    // Appearance › Groups, Logos, look
    const val SHOW_FAVORITES_GROUP = "show_favorites_group"
    const val SHOW_ALL_GROUP = "show_all_group"
    const val SHOW_RECENT_GROUP = "show_recent_group"
    const val GROUP_SORT_DEFAULT = "group_sort_default"
    const val FONT = "font_size"
    const val BG_COLOR = "background_color"
    const val ACCENT = "accent_color"
    const val SELECTION_WHITE = "selection_white"
    const val OPACITY = "ui_opacity"
    // Remote control (seeking while watching catch-up)
    const val SEEK_MEDIA_KEYS = "seek_media_keys"
    const val SEEK_RW_LIVE = "seek_rw_live"
    const val SEEK_LEFT_RIGHT = "seek_left_right"
    const val SEEK_LEFT_LIVE = "seek_left_live"
    const val SEEK_UP_DOWN = "seek_up_down"
    const val SEEK_DOWN_LIVE = "seek_down_live"
    // Other
    const val SEARCH_VOICE = "search_voice"
    const val SEARCH_HISTORY = "search_history"
    const val SEARCH_FAVORITES_FIRST = "search_favorites_first"
    const val SEARCH_PAST = "search_past_programs"
    const val SEARCH_STAY = "search_stay"
    const val REMIND_BEFORE = "remind_before_min"
    const val REMIND_TIMEOUT = "remind_popup_sec"
    const val REMIND_ACTION = "remind_default_action"
    const val REMIND_WAKE = "remind_wake"
    const val RECORD_BEFORE = "record_before_min"
    const val RECORD_AFTER = "record_after_min"
    const val AUTOPLAY_NEXT = "autoplay_next_episode"

    // Per playlist (key + playlist id)
    const val P_UPDATE_HOURS = "playlist_update_hours_"
    const val P_UPDATE_START = "playlist_update_on_start_"
    const val P_DISABLED = "playlist_disabled_"
    const val P_USER_AGENT = "playlist_user_agent_"
    const val P_CATCHUP_DAYS = "playlist_catchup_days_"
    const val P_CATCHUP_OFFSET = "playlist_catchup_offset_"
    const val P_NO_LIVE = "playlist_no_live_"
    const val P_NO_VOD = "playlist_no_vod_"
    const val P_LOGOS = "playlist_logos_"
    /** The TV guide group last opened (the guide reopens it; last channel on start returns to it). */
    const val P_GUIDE_GROUP = "playlist_guide_group_"
    /** The group the last live channel was watched in (its own group, or Favourites). */
    const val P_LAST_LIVE_GROUP = "playlist_last_live_group_"
    // Per playlist and kind (key + id + "_" + kind)
    const val G_SORT = "groups_sort_"
    const val G_HIDE_NEW = "groups_hide_new_"

    /** Defaults that are not false / 0 / "". */
    val defaults: Map<String, Any> = mapOf(
        LAST_CHANNEL to true, PIP_HOME to true, CONFIRM_EXIT to true, SKIP to 10, EPG_HOURS to 24,
        GUIDE_PREVIEW to true, GUIDE_NUMBERS to true, GUIDE_NAMES to true, GUIDE_CATCHUP_ICON to true,
        GUIDE_HIGHLIGHT_CHANNEL to true, GUIDE_HIGHLIGHT_NOW to true, GUIDE_PROGRESS_ONLY to true, GUIDE_NOW_LINE to true,
        GUIDE_ANIMATED to true, GUIDE_BACK_TO_NOW to true,
        PANELS_TIMEOUT to 5, INFO_CLOCK to true, INFO_DATE to true, INFO_GROUP to true, INFO_DESCRIPTION to true, INFO_MEDIA to true,
        LIST_PROGRAMS to true, HISTORY_DAYS to 7, HISTORY_DELAY to 10, RECENT_COUNT to 10,
        SHOW_FAVORITES_GROUP to true, SHOW_ALL_GROUP to true, SHOW_RECENT_GROUP to true,
        OPACITY to 100, SEEK_MEDIA_KEYS to true, SEEK_LEFT_RIGHT to true, PASSTHROUGH to true, AFR_DELAY to 0,
        SEARCH_HISTORY to true, SEARCH_FAVORITES_FIRST to true, REMIND_TIMEOUT to 10, REMIND_ACTION to "WATCH",
        AUTOPLAY_NEXT to true, INFO_ON_SWITCH to true, INFO_PROGRAM_TEXT to true, DEINTERLACE to "auto",
    )
}

/**
 * The user's settings. Values are kept by key ([Opt]); typed accessors give the defaults for unset keys.
 * Defaults are the app's normal behaviour.
 */
data class AppOptions(val raw: Map<String, Any> = emptyMap()) {
    fun bool(key: String): Boolean = (raw[key] ?: Opt.defaults[key]) as? Boolean ?: false
    fun int(key: String): Int = (raw[key] ?: Opt.defaults[key]) as? Int ?: 0
    fun string(key: String): String = (raw[key] ?: Opt.defaults[key]) as? String ?: ""
    private inline fun <reified E : Enum<E>> enum(key: String, default: E): E =
        (raw[key] as? String)?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default

    val lastChannelOnStart get() = bool(Opt.LAST_CHANNEL)
    val pipOnHome get() = bool(Opt.PIP_HOME)
    val confirmExit get() = bool(Opt.CONFIRM_EXIT)
    val bufferSize get() = enum(Opt.BUFFER, BufferSize.SMALL)
    val softwareAudio get() = bool(Opt.SOFTWARE_AUDIO)
    val softwareVideo get() = bool(Opt.SOFTWARE_VIDEO)
    val surroundFirst get() = bool(Opt.SURROUND)
    val skipSeconds get() = int(Opt.SKIP)
    val epgUpdateHours get() = int(Opt.EPG_HOURS)
    val epgUpdateOnStart get() = bool(Opt.EPG_START)
    val requirePinForSettings get() = bool(Opt.PIN_SETTINGS)
    val pinGrace get() = enum(Opt.PIN_GRACE, PinGrace.UNTIL_EXIT)
    val fontSize get() = enum(Opt.FONT, FontSize.SMALL)
    val background get() = enum(Opt.BG_COLOR, ThemeColor.BRAND)
    val accent get() = enum(Opt.ACCENT, ThemeColor.BRAND)
    val uiOpacity get() = int(Opt.OPACITY).coerceIn(10, 100)
    val guideSort get() = enum(Opt.GUIDE_SORT, ChannelSort.PLAYLIST)
    val groupSortDefault get() = enum(Opt.GROUP_SORT_DEFAULT, GroupSort.PLAYLIST)
    val menuHidden: Set<String> get() = string(Opt.MENU_HIDDEN).split(',').filter { it.isNotBlank() }.toSet()

    fun updateHours(playlistId: Long) = (raw[Opt.P_UPDATE_HOURS + playlistId] as? Int) ?: DEFAULT_UPDATE_HOURS
    fun updateOnStart(playlistId: Long) = raw[Opt.P_UPDATE_START + playlistId] == true
    fun playlistEnabled(playlistId: Long) = raw[Opt.P_DISABLED + playlistId] != true
    fun playlistUserAgent(playlistId: Long) = raw[Opt.P_USER_AGENT + playlistId] as? String ?: ""
    /** Catch-up length override in days (0 = what the provider says). */
    fun catchupDays(playlistId: Long) = raw[Opt.P_CATCHUP_DAYS + playlistId] as? Int ?: 0
    /** Catch-up start time offset in seconds (added to programme times when asking the archive). */
    fun catchupOffsetSec(playlistId: Long) = raw[Opt.P_CATCHUP_OFFSET + playlistId] as? Int ?: 0
    fun includeLive(playlistId: Long) = raw[Opt.P_NO_LIVE + playlistId] != true
    fun includeVod(playlistId: Long) = raw[Opt.P_NO_VOD + playlistId] != true
    fun groupSort(playlistId: Long, kind: String): GroupSort =
        (raw[Opt.G_SORT + playlistId + "_" + kind] as? String)?.let { v -> GroupSort.entries.firstOrNull { it.name == v } }
            ?.takeIf { it != GroupSort.DEFAULT } ?: groupSortDefault.let { if (it == GroupSort.DEFAULT) GroupSort.PLAYLIST else it }
    fun groupSortSetting(playlistId: Long, kind: String): GroupSort =
        (raw[Opt.G_SORT + playlistId + "_" + kind] as? String)?.let { v -> GroupSort.entries.firstOrNull { it.name == v } } ?: GroupSort.DEFAULT
    fun showNewGroups(playlistId: Long, kind: String) = raw[Opt.G_HIDE_NEW + playlistId + "_" + kind] != true

    /** User-Agent for a playlist's requests: the playlist's own, else the general one (blank = the app's). */
    fun userAgentFor(playlistId: Long): String = playlistUserAgent(playlistId).ifBlank { string(Opt.USER_AGENT) }

    companion object {
        const val DEFAULT_UPDATE_HOURS = 24
    }
}

/** Stores [AppOptions]; [options] always holds the current values (read synchronously by the player). */
class OptionsRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {

    val options: StateFlow<AppOptions> = store.data.map { p ->
        AppOptions(p.asMap().entries.mapNotNull { (k, v) -> (v as? Any)?.let { k.name to it } }.toMap())
    }.stateIn(scope, SharingStarted.Eagerly, AppOptions())

    /** The stored values, waiting for them to be read (for code that runs before any screen, like boot). */
    suspend fun load(): AppOptions = AppOptions(store.data.first().asMap().entries.associate { (k, v) -> k.name to (v as Any) })

    suspend fun set(key: String, value: Boolean) { store.edit { it[booleanPreferencesKey(key)] = value } }
    suspend fun set(key: String, value: Int) { store.edit { it[intPreferencesKey(key)] = value } }
    suspend fun set(key: String, value: String) { store.edit { it[stringPreferencesKey(key)] = value } }

    /** Removes every value whose key starts with [prefix] (back to the defaults). */
    suspend fun clear(prefix: String) {
        store.edit { p -> p.asMap().keys.filter { it.name.startsWith(prefix) }.forEach { p.remove(it) } }
    }

    /** Every global (not per-playlist) value, for backups. */
    fun exportGlobal(): Map<String, Any> = options.value.raw.filterKeys { k ->
        !k.startsWith("playlist_") && !k.startsWith("groups_")
    }

    suspend fun importGlobal(values: Map<String, Any>) {
        store.edit { p ->
            values.forEach { (k, v) ->
                when (v) {
                    is Boolean -> p[booleanPreferencesKey(k)] = v
                    is Int -> p[intPreferencesKey(k)] = v
                    is String -> p[stringPreferencesKey(k)] = v
                }
            }
        }
    }

    suspend fun setLastChannelOnStart(v: Boolean) = set(Opt.LAST_CHANNEL, v)
    suspend fun setPipOnHome(v: Boolean) = set(Opt.PIP_HOME, v)
    suspend fun setConfirmExit(v: Boolean) = set(Opt.CONFIRM_EXIT, v)
    suspend fun setBufferSize(v: BufferSize) = set(Opt.BUFFER, v.name)
    suspend fun setSoftwareAudio(v: Boolean) = set(Opt.SOFTWARE_AUDIO, v)
    suspend fun setSurroundFirst(v: Boolean) = set(Opt.SURROUND, v)
    suspend fun setSkipSeconds(v: Int) = set(Opt.SKIP, v)
    suspend fun setEpgUpdateHours(v: Int) = set(Opt.EPG_HOURS, v)
    suspend fun setEpgUpdateOnStart(v: Boolean) = set(Opt.EPG_START, v)
    suspend fun setRequirePinForSettings(v: Boolean) = set(Opt.PIN_SETTINGS, v)
    suspend fun setPlaylistUpdateHours(playlistId: Long, hours: Int) = set(Opt.P_UPDATE_HOURS + playlistId, hours)
    suspend fun setPlaylistUpdateOnStart(playlistId: Long, v: Boolean) = set(Opt.P_UPDATE_START + playlistId, v)
}
