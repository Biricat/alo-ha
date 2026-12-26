package app.marumaru.ui.components

import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import app.marumaru.ui.theme.Ix

/** The keyboard for names, addresses and passwords: nothing capitalized or corrected. The last field's key is Done, and does [onDone]. */
fun plainKeyboard(type: KeyboardType, onDone: (() -> Unit)?) =
    KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = type, imeAction = if (onDone == null) ImeAction.Next else ImeAction.Go)

fun whenDone(onDone: (() -> Unit)?) = if (onDone == null) KeyboardActions.Default else KeyboardActions(onGo = { onDone() })

/** Who's signing in; a password manager can fill it. */
@Composable
fun NameField(value: String, onChange: (String) -> Unit, label: String, enabled: Boolean = true, onDone: (() -> Unit)? = null) = OutlinedTextField(
    value, onChange, enabled = enabled, singleLine = true, label = { Text(label) },
    keyboardOptions = plainKeyboard(KeyboardType.Email, onDone), keyboardActions = whenDone(onDone),
    modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
)

/** A password, hidden until its eye is tapped; a password manager can fill it, or keep a [new] one. */
@Composable
fun PasswordField(
    value: String, onChange: (String) -> Unit, label: String = "Password", new: Boolean = false, onDone: (() -> Unit)? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape, colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, singleLine = true, label = { Text(label) },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { IconButton(onClick = { shown = !shown }) { Icon(if (shown) Ix.EyeSlash else Ix.Eye, if (shown) "Hide password" else "Show password") } },
        keyboardOptions = plainKeyboard(KeyboardType.Password, onDone), keyboardActions = whenDone(onDone), shape = shape, colors = colors,
        modifier = Modifier.fillMaxWidth().semantics { contentType = if (new) ContentType.NewPassword else ContentType.Password },
    )
}

/**
 * What a text field shows for a [text] kept elsewhere. The cursor starts at the end, and goes there when the text is
 * changed from outside (a draft opened, a post to edit), so typing goes on from what's there.
 */
@Composable
fun rememberTyped(text: String): MutableState<TextFieldValue> {
    val typed = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (typed.value.text != text) typed.value = TextFieldValue(text, TextRange(text.length))
    return typed
}
