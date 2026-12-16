package top.iptv18.streams.tv.ui

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import top.iptv18.streams.core.designsystem.StreamsThemeExtras

/**
 * Wraps a text field for the remote: moving onto it only highlights it; the keyboard opens when OK is pressed.
 * Leaving the field (D-pad away) ends editing. [field] receives the modifier to put on the text field.
 */
@Composable
fun TvEditable(modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(6.dp), field: @Composable (Modifier) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var highlighted by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val hadFocus = remember { booleanArrayOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val ring = StreamsThemeExtras.current.focusRing
    LaunchedEffect(editing) {
        if (editing) {
            runCatching { fieldFocus.requestFocus() }
            keyboard?.show()
        }
    }
    Box(
        modifier
            .then(if (highlighted) Modifier.border(2.dp, ring, shape) else Modifier)
            .onFocusChanged { highlighted = it.isFocused }
            .onKeyEvent { e ->
                val k = e.nativeKeyEvent
                val ok = k.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == KeyEvent.KEYCODE_ENTER || k.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if (!editing && ok) {
                    if (k.action == KeyEvent.ACTION_UP) editing = true
                    true
                } else {
                    false
                }
            }
            .focusProperties { canFocus = !editing }
            .focusable(),
    ) {
        field(
            Modifier
                .focusRequester(fieldFocus)
                .focusProperties { canFocus = editing }
                .onFocusChanged {
                    if (it.isFocused) hadFocus[0] = true
                    else if (hadFocus[0]) {
                        hadFocus[0] = false
                        editing = false
                    }
                },
        )
    }
}
