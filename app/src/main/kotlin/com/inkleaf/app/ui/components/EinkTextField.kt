package com.inkleaf.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.ui.icons.AppIcons

/**
 * Shared E-Ink-Input  -  a [OutlinedTextField] with the project-wide desired
 * Conveniences as Trailing-Icons (instead they in each Formular individual to wired,
 * `shared-structure-before-variants`):
 *
 * - **X-Delete:** at not-empty Content a Close-Icon, the the whole Field clears.
 * - **Eye:** at [isPassword] a Visible/Invisible-Toggle (display/edit the Value).
 * - **Arrow-Confirm:** if [onConfirm] set is, a Arrow-right as Inline-Confirmation
 *   (replaces a separate Button)  -  additional on the Keyboard as IME-"Los".
 *
 * At [isPassword] appear Eye **and** X side-by-side; at [onConfirm] displaced the Arrow
 * the X (a individual Confirmation-Field needs no Empty). The Field is always full Wide.
 *
 * E-Ink-Invariants: flat, 1.5px-Rand (OutlinedTextField), no Animation  -  all State
 * are immediate. Labels come out [LocalStrings] (X/Eye) or from Caller ([confirmLabel]).
 *
 * The [modifier] becomes on the Feld placed (before `fillMaxWidth`)  -  so can Caller e.g. the
 * Autofill-Wiring (`onGloballyPositioned`/`onFocusChanged`) pass.
 */
@Composable
fun EinkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    onConfirm: (() -> Unit)? = null,
    confirmLabel: String? = null,
) {
    val s = LocalStrings.current
    var revealed by rememberSaveable { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        visualTransformation = if (isPassword && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else keyboardType,
            imeAction = if (onConfirm != null) ImeAction.Go else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onGo = { if (value.isNotBlank()) onConfirm?.invoke() }),
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isPassword) {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            if (revealed) AppIcons.PasswordHide else AppIcons.PasswordShow,
                            contentDescription = if (revealed) s.hidePassword else s.showPassword,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                when {
                    onConfirm != null && value.isNotBlank() -> IconButton(onClick = onConfirm) {
                        Icon(AppIcons.Forward, contentDescription = confirmLabel, modifier = Modifier.size(20.dp))
                    }
                    onConfirm == null && value.isNotEmpty() -> IconButton(onClick = { onValueChange("") }) {
                        Icon(AppIcons.Close, contentDescription = s.clearInput, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    )
}
