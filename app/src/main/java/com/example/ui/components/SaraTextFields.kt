package com.example.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Crash-safe Material 3 outlined text field built on Compose Foundation's state-based
 * [BasicTextField] (BTF2) rather than legacy `CoreTextField`, avoiding the
 * `LegacyCursorAnchorInfoController.updateCursorAnchorInfo` NullPointerException on
 * Android 15 IME / relayout transitions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaraOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: (() -> Unit)? = null,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
    contentPadding: PaddingValues = OutlinedTextFieldDefaults.contentPadding(),
    cursorColor: Color = MaterialTheme.colorScheme.secondary,
) {
    val textFieldState = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnKeyboardAction by rememberUpdatedState(onKeyboardAction)
    val focusManager = LocalFocusManager.current
    val interactionSource = remember { MutableInteractionSource() }
    val selfEmittedValues = remember { ArrayDeque<String>(16) }

    // Push user or test edits from TextFieldState outward to controlled String state.
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { current ->
                if (current != latestValue) {
                    if (selfEmittedValues.size >= 24) {
                        selfEmittedValues.removeFirst()
                    }
                    selfEmittedValues.addLast(current)
                    latestOnValueChange(current)
                }
            }
    }

    // Apply external updates (e.g. submit clearing commandInput or voice dictation filling it)
    // without clobbering in-flight typing echoes.
    LaunchedEffect(value) {
        val echoIndex = selfEmittedValues.indexOf(value)
        if (echoIndex >= 0) {
            repeat(echoIndex + 1) {
                if (selfEmittedValues.isNotEmpty()) selfEmittedValues.removeFirst()
            }
        } else if (textFieldState.text.toString() != value) {
            textFieldState.setTextAndPlaceCursorAtEnd(value)
        }
    }

    val resolvedTextColor = if (textStyle.color != Color.Unspecified) {
        textStyle.color
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val mergedTextStyle = textStyle.merge(TextStyle(color = resolvedTextColor))
    val lineLimits = if (singleLine) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(
            minHeightInLines = minLines.coerceAtLeast(1),
            maxHeightInLines = maxLines.coerceAtLeast(minLines.coerceAtLeast(1)),
        )
    }

    BasicTextField(
        state = textFieldState,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        enabled = enabled,
        textStyle = mergedTextStyle,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = latestOnKeyboardAction?.let { action ->
            KeyboardActionHandler {
                val currentText = textFieldState.text.toString()
                if (currentText != latestValue) {
                    if (selfEmittedValues.size >= 24) {
                        selfEmittedValues.removeFirst()
                    }
                    selfEmittedValues.addLast(currentText)
                    latestOnValueChange(currentText)
                }
                focusManager.clearFocus()
                action()
            }
        },
        lineLimits = lineLimits,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(cursorColor),
        decorator = TextFieldDecorator { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = textFieldState.text.toString(),
                innerTextField = innerTextField,
                enabled = enabled,
                singleLine = singleLine,
                visualTransformation = VisualTransformation.None,
                interactionSource = interactionSource,
                label = label,
                placeholder = placeholder,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                colors = colors,
                contentPadding = contentPadding,
            )
        },
    )
}
