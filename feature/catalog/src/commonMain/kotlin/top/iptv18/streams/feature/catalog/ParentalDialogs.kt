package top.iptv18.streams.feature.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import top.iptv18.streams.core.designsystem.StreamsThemeExtras
import top.iptv18.streams.core.data.PinResult

/** Parental PIN entry (phone and TV). [onSubmit] returns the result; the dialog closes itself on success. */
@Composable
fun PinDialog(
    title: String,
    message: String? = null,
    confirmLabel: String = "Unlock",
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> PinResult,
    onSuccess: () -> Unit = {},
) {
    val pin = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Settings › Parental controls › PIN input method: on TV the digits can be picked with the remote.
    val tv = isTvDevice()
    val graph = LocalStreamsGraph.current
    val picker = remember {
        tv &&
            !graph.options.options.value.bool(top.iptv18.streams.core.data.Opt.PIN_KEYBOARD)
    }
    val digits = remember { androidx.compose.runtime.mutableStateListOf(0, 0, 0, 0) }
    val entered = { if (picker) digits.joinToString("") else pin.text.toString() }
    lateinit var submit: () -> Unit

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (picker) {
                    PinPicker(digits, onDone = { submit() })
                } else {
                    OutlinedSecureTextField(
                        state = pin,
                        label = { Text("PIN (4–8 digits)") },
                        inputTransformation = PinInput,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            submit = {
                if (!busy) {
                busy = true
                scope.launch {
                    when (val r = onSubmit(entered())) {
                        PinResult.Ok -> {
                            onSuccess()
                            onDismiss()
                        }
                        PinResult.Wrong -> error = "Wrong PIN."
                        PinResult.Invalid -> error = "Use 4 to 8 digits."
                        is PinResult.CoolingDown -> error = "Too many attempts. Try again in ${r.seconds} s."
                    }
                    busy = false
                }
                }
            }
            TextButton(enabled = !busy, onClick = { submit() }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** PIN fields take digits only, at most 8 (hardware keyboards and paste can bypass the number keypad). */
private val PinInput: InputTransformation = InputTransformation.maxLength(8).then(
    InputTransformation { if (!asCharSequence().all { it in '0'..'9' }) revertAllChanges() },
)

enum class PinSetupMode { SET, CHANGE, REMOVE }

/** Set, change or remove the parental PIN (phone and TV). */
@Composable
fun PinSetupDialog(mode: PinSetupMode, vm: ParentalViewModel, onDismiss: () -> Unit) {
    val current = rememberTextFieldState()
    val newPin = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val numeric = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (mode) {
                    PinSetupMode.SET -> "Set parental PIN"
                    PinSetupMode.CHANGE -> "Change PIN"
                    PinSetupMode.REMOVE -> "Turn off parental control"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != PinSetupMode.SET) {
                    OutlinedSecureTextField(state = current, label = { Text("Current PIN") }, inputTransformation = PinInput, keyboardOptions = numeric, modifier = Modifier.fillMaxWidth())
                }
                if (mode != PinSetupMode.REMOVE) {
                    OutlinedSecureTextField(state = newPin, label = { Text("New PIN (4–8 digits)") }, inputTransformation = PinInput, keyboardOptions = numeric, modifier = Modifier.fillMaxWidth())
                    OutlinedSecureTextField(state = confirm, label = { Text("Repeat new PIN") }, inputTransformation = PinInput, keyboardOptions = numeric, modifier = Modifier.fillMaxWidth())
                } else {
                    Text("All categories become visible. Your lock choices are kept for when you set a PIN again.", style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    if (mode != PinSetupMode.REMOVE && newPin.text.toString() != confirm.text.toString()) {
                        error = "The new PINs do not match."
                        return@launch
                    }
                    val result = when (mode) {
                        PinSetupMode.SET -> vm.setPin(null, newPin.text.toString())
                        PinSetupMode.CHANGE -> vm.setPin(current.text.toString(), newPin.text.toString())
                        PinSetupMode.REMOVE -> vm.clearPin(current.text.toString())
                    }
                    when (result) {
                        PinResult.Ok -> onDismiss()
                        PinResult.Wrong -> error = "The current PIN is wrong."
                        PinResult.Invalid -> error = "Use 4 to 8 digits."
                        is PinResult.CoolingDown -> error = "Too many attempts. Try again in ${result.seconds} s."
                    }
                }
            }) { Text(if (mode == PinSetupMode.REMOVE) "Turn off" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * PIN picker for the remote: one box per digit. Up/Down change the digit, Left/Right move between boxes (Right on
 * the last box adds one, up to 8), number keys type, OK confirms.
 */
@Composable
private fun PinPicker(digits: SnapshotStateList<Int>, onDone: () -> Unit) {
    val focus = remember { List(8) { FocusRequester() } }
    val ring = StreamsThemeExtras.current.focusRing
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { focus[0].requestFocus() }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        digits.forEachIndexed { i, d ->
            var focused by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(width = 46.dp, height = 58.dp)
                    .focusRequester(focus[i])
                    .onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val typed = DIGIT_KEYS.indexOf(e.key)
                        when (e.key) {
                            Key.DirectionUp -> { digits[i] = (d + 1) % 10; true }
                            Key.DirectionDown -> { digits[i] = (d + 9) % 10; true }
                            Key.DirectionRight -> {
                                if (i == digits.lastIndex && digits.size < 8) digits.add(0)
                                if (i < 7) runCatching { focus[i + 1].requestFocus() }
                                true
                            }
                            Key.DirectionLeft -> { if (i > 0) runCatching { focus[i - 1].requestFocus() }; true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onDone(); true }
                            else -> if (typed >= 0) {
                                digits[i] = typed
                                if (i < digits.lastIndex) runCatching { focus[i + 1].requestFocus() }
                                true
                            } else {
                                false
                            }
                        }
                    }
                    .focusable()
                    .border(if (focused) 2.dp else 1.dp, if (focused) ring else Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (focused) "$d" else "•", style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
    Text("▲ ▼ change  ·  ◀ ▶ move  ·  OK to confirm", style = MaterialTheme.typography.labelSmall)
}
/** Remote/keyboard digits 0-9 (Android KEYCODE_0..KEYCODE_9). */
private val DIGIT_KEYS = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
