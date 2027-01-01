package ani.saikou.neo.tv.ui

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.core.view.SoftwareKeyboardControllerCompat
import ani.saikou.neo.tv.theme.NeoTheme

/**
 * One line of text typed with the TV's own keyboard. Focus alone doesn't open it, so the remote can pass over the field:
 * OK opens it, and opens it again after Back closed it. [onAction] is the keyboard's own action key, with the keyboard
 * already closed. With no keyboard on the TV, OK calls [onNoKeyboard]. [decorator] draws the field round its text, and
 * is told whether it has focus.
 */
@Composable
internal fun TvTextField(
    text: TextFieldState,
    label: String,
    options: KeyboardOptions,
    onAction: () -> Unit,
    style: TextStyle,
    modifier: Modifier = Modifier,
    cursor: Color = NeoTheme.colors.textPrimary,
    inputTransformation: InputTransformation? = null,
    onNoKeyboard: (() -> Unit)? = null,
    decorator: @Composable (focused: Boolean, inner: @Composable () -> Unit) -> Unit,
) {
    // The field only starts its text session, which tells the keyboard what it's for and what its action key does, once
    // OK asks to type. Without one, a keyboard like Fire TV's types into a plain view and sends Enter for the action
    // (#355).
    val view = LocalView.current
    val keyboard = remember(view) { SoftwareKeyboardControllerCompat(view) }
    var focused by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    // Fire TV's keyboard always has a Previous key, which Back presses. With one field, it closes the keyboard.
    InterceptPlatformTextInput({ request, next ->
        next.startInputMethod { info -> PreviousCloses(request.createInputConnection(info), keyboard::hide) }
    }) {
        BasicTextField(
            state = text,
            modifier =
                modifier
                    .onFocusChanged {
                        focused = it.isFocused
                        if (!it.isFocused) typing = false
                    }
                    // The field is one line, so Down goes on even when the cursor isn't at the end.
                    .onPreviewKeyEvent { event ->
                        val ok = event.key == Key.DirectionCenter || event.key == Key.Enter
                        if (ok && event.type == KeyEventType.KeyUp) {
                            when {
                                onNoKeyboard != null && !view.context.hasKeyboard() -> onNoKeyboard()
                                typing -> keyboard.show()
                                else -> typing = true
                            }
                        }
                        val down = event.key == Key.DirectionDown
                        if (down && event.type == KeyEventType.KeyDown) focusManager.moveFocus(FocusDirection.Down)
                        ok || down
                    }.semantics { contentDescription = label },
            inputTransformation = inputTransformation,
            textStyle = style,
            keyboardOptions = options.copy(showKeyboardOnFocus = typing),
            onKeyboardAction = {
                keyboard.hide()
                onAction()
            },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(cursor),
            decorator = { inner -> decorator(focused, inner) },
        )
    }
}

/** Whether the TV has an on-screen keyboard turned on. */
private fun Context.hasKeyboard() = getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.isNotEmpty() == true

/** Sends every editor action on, except Previous, which only runs [close]. */
private class PreviousCloses(
    target: InputConnection,
    private val close: () -> Unit,
) : InputConnectionWrapper(target, false) {
    override fun performEditorAction(editorAction: Int): Boolean {
        if (editorAction != EditorInfo.IME_ACTION_PREVIOUS) return super.performEditorAction(editorAction)
        close()
        return true
    }
}
