package app.marumaru.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.theme.mainText
import androidx.compose.foundation.border
import app.marumaru.ui.theme.Ix

/** Keep the identity, focus and autofill modifiers on the editor on both platforms. */
@Composable
fun AppField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = RoundedCornerShape(12.dp),
    colors: TextFieldColors? = null,
) {
    val c = MaterialTheme.colorScheme
    val trailing: (@Composable () -> Unit)? = if (isError) {
        {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ix.Danger, null, Modifier.size(20.dp), tint = c.error)
                trailingIcon?.invoke()
            }
        }
    } else trailingIcon
    if (!iosNavigation) {
        OutlinedTextField(
            value, onValueChange, modifier, enabled, readOnly, label = label, placeholder = placeholder,
            leadingIcon = leadingIcon, trailingIcon = trailing, supportingText = supportingText,
            isError = isError, visualTransformation = visualTransformation, keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
            shape = shape, colors = colors ?: OutlinedTextFieldDefaults.colors(
                focusedBorderColor = c.mainText, focusedLabelColor = c.mainText, cursorColor = c.mainText,
                unfocusedBorderColor = c.onSurfaceVariant,
            ),
        )
        return
    }

    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val ink = if (focused) colors?.focusedTextColor else colors?.unfocusedTextColor
    val muted = colors?.unfocusedLabelColor ?: c.onSurfaceVariant
    val accent = colors?.cursorColor ?: c.mainText
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, color = ink ?: c.onSurface)
    BasicTextField(
        value, onValueChange, modifier = modifier, enabled = enabled, readOnly = readOnly,
        textStyle = if (enabled) style else style.copy(color = style.color.copy(alpha = .38f)),
        singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        cursorBrush = SolidColor(accent), interactionSource = source,
        decorationBox = { editor ->
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (label != null) CompositionLocalProvider(LocalContentColor provides when {
                    isError -> c.error
                    focused -> accent
                    else -> muted
                }) { ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), label) }
                Row(
                    Modifier.fillMaxWidth().background(colors?.unfocusedContainerColor ?: c.surfaceContainerHigh, shape)
                        .then(when {
                            isError -> Modifier.border(2.dp, c.error, shape)
                            focused -> Modifier.border(2.dp, accent, shape)
                            else -> Modifier
                        })
                        .heightIn(min = 46.dp).padding(start = if (leadingIcon == null) 13.dp else 0.dp, end = if (trailing == null) 13.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(LocalContentColor provides muted) {
                        if (leadingIcon != null) Box(Modifier.width(44.dp), Alignment.Center) { leadingIcon() }
                        Box(Modifier.weight(1f).padding(vertical = 11.dp)) {
                            if (value.isEmpty() && placeholder != null) ProvideTextStyle(MaterialTheme.typography.bodyLarge, placeholder)
                            editor()
                        }
                        if (trailing != null) Box(Modifier.widthIn(min = 44.dp), Alignment.Center) { trailing() }
                    }
                }
                if (supportingText != null) CompositionLocalProvider(LocalContentColor provides if (isError) c.error else muted) {
                    ProvideTextStyle(MaterialTheme.typography.bodySmall, supportingText)
                }
            }
        },
    )
}
