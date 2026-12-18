package top.iptv18.streams.core.data

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

/** The shared key-code numbers must match Android's own constants exactly. */
class RemoteKeyCodesTest {
    @Test
    fun keyCodesMatchAndroid() {
        assertEquals("DPAD_CENTER", KeyEvent.KEYCODE_DPAD_CENTER, KeyCodes.DPAD_CENTER)
        assertEquals("ENTER", KeyEvent.KEYCODE_ENTER, KeyCodes.ENTER)
        assertEquals("NUMPAD_ENTER", KeyEvent.KEYCODE_NUMPAD_ENTER, KeyCodes.NUMPAD_ENTER)
        assertEquals("BACK", KeyEvent.KEYCODE_BACK, KeyCodes.BACK)
        assertEquals("DPAD_LEFT", KeyEvent.KEYCODE_DPAD_LEFT, KeyCodes.DPAD_LEFT)
        assertEquals("DPAD_RIGHT", KeyEvent.KEYCODE_DPAD_RIGHT, KeyCodes.DPAD_RIGHT)
        assertEquals("DPAD_UP", KeyEvent.KEYCODE_DPAD_UP, KeyCodes.DPAD_UP)
        assertEquals("DPAD_DOWN", KeyEvent.KEYCODE_DPAD_DOWN, KeyCodes.DPAD_DOWN)
        assertEquals("CHANNEL_UP", KeyEvent.KEYCODE_CHANNEL_UP, KeyCodes.CHANNEL_UP)
        assertEquals("PAGE_UP", KeyEvent.KEYCODE_PAGE_UP, KeyCodes.PAGE_UP)
        assertEquals("CHANNEL_DOWN", KeyEvent.KEYCODE_CHANNEL_DOWN, KeyCodes.CHANNEL_DOWN)
        assertEquals("PAGE_DOWN", KeyEvent.KEYCODE_PAGE_DOWN, KeyCodes.PAGE_DOWN)
        assertEquals("MENU", KeyEvent.KEYCODE_MENU, KeyCodes.MENU)
        assertEquals("MEDIA_PLAY_PAUSE", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyCodes.MEDIA_PLAY_PAUSE)
        assertEquals("MEDIA_PLAY", KeyEvent.KEYCODE_MEDIA_PLAY, KeyCodes.MEDIA_PLAY)
        assertEquals("MEDIA_PAUSE", KeyEvent.KEYCODE_MEDIA_PAUSE, KeyCodes.MEDIA_PAUSE)
        assertEquals("MEDIA_STOP", KeyEvent.KEYCODE_MEDIA_STOP, KeyCodes.MEDIA_STOP)
        assertEquals("MEDIA_REWIND", KeyEvent.KEYCODE_MEDIA_REWIND, KeyCodes.MEDIA_REWIND)
        assertEquals("MEDIA_FAST_FORWARD", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyCodes.MEDIA_FAST_FORWARD)
        assertEquals("MEDIA_RECORD", KeyEvent.KEYCODE_MEDIA_RECORD, KeyCodes.MEDIA_RECORD)
        assertEquals("DEL", KeyEvent.KEYCODE_DEL, KeyCodes.DEL)
        assertEquals("INFO", KeyEvent.KEYCODE_INFO, KeyCodes.INFO)
        assertEquals("GUIDE", KeyEvent.KEYCODE_GUIDE, KeyCodes.GUIDE)
        assertEquals("PROG_RED", KeyEvent.KEYCODE_PROG_RED, KeyCodes.PROG_RED)
        assertEquals("PROG_GREEN", KeyEvent.KEYCODE_PROG_GREEN, KeyCodes.PROG_GREEN)
        assertEquals("PROG_YELLOW", KeyEvent.KEYCODE_PROG_YELLOW, KeyCodes.PROG_YELLOW)
        assertEquals("PROG_BLUE", KeyEvent.KEYCODE_PROG_BLUE, KeyCodes.PROG_BLUE)
    }
}
