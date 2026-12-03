package shifa.doctor.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import org.jetbrains.compose.resources.painterResource
import shifa.doctor.generated.resources.Res
import shifa.doctor.generated.resources.clear
import shifa.doctor.generated.resources.ic_x_20
import shifa.doctor.ui.theme.ShifaColors
import shifa.doctor.ui.theme.ShifaDimens
import shifa.doctor.ui.theme.ShifaRadius
import shifa.doctor.ui.theme.ShifaSize
import shifa.doctor.ui.theme.ShifaSpacing
import shifa.doctor.ui.theme.ShifaTextStyles
import shifa.doctor.ui.theme.lineBox
import shifa.doctor.utils.tr

/**
 * Figma input-field. States map to: disabled = !enabled, error = isError,
 * active = focused, filled = non-empty value, default = otherwise.
 * [trailingIcon] replaces the clear X (e.g. a password eye).
 */
@Composable
fun ShifaInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    clearable: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    multiline: Boolean = false, // the comment field: grows from Figma's 134, text from the top
    // A multiline field's starting height (a short field grows from one line).
    areaMinHeight: Dp = ShifaDimens.TextAreaHeight,
    fieldModifier: Modifier = Modifier, // on the editable field itself: focus requesters, autofill content types
    // A multiline box as tall as [modifier] allows (focus mode's page), not as its text.
    fillHeight: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val border =
        when {
            !enabled -> ShifaColors.Border.Disabled
            isError -> ShifaColors.Border.Error
            focused -> ShifaColors.Border.Focus
            else -> ShifaColors.Border.Default
        }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ShifaSpacing.Gap.Xs)) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier.fillMaxWidth().then(if (fillHeight) Modifier.weight(1f) else Modifier),
            enabled = enabled,
            singleLine = !multiline,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = ShifaColors.Text.Primary),
            cursorBrush = SolidColor(ShifaColors.Border.Focus),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            interactionSource = interactionSource,
            decorationBox = { innerTextField ->
                Row(
                    modifier =
                        Modifier
                            .then(if (multiline) Modifier.heightIn(min = areaMinHeight) else Modifier)
                            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                            .clip(ShifaRadius.ControlMd)
                            .background(if (enabled) ShifaColors.Bg.Surface else ShifaColors.Bg.Disabled)
                            .border(ShifaSize.S2, border, ShifaRadius.ControlMd)
                            .padding(horizontal = ShifaSpacing.Inset.Sm, vertical = ShifaSpacing.Inset.Xs),
                    horizontalArrangement = Arrangement.spacedBy(ShifaSpacing.Gap.Xs),
                    verticalAlignment = if (multiline) Alignment.Top else Alignment.CenterVertically,
                ) {
                    Column(
                        Modifier.weight(1f).then(if (multiline) Modifier else Modifier.height(ShifaSize.S30)),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val floating = enabled && (focused || isError || value.isNotEmpty())
                        if (floating) Text(label, style = ShifaTextStyles.caption(), color = ShifaColors.Text.Tertiary)
                        Box(if (multiline) Modifier else Modifier.lineBox(MaterialTheme.typography.bodyLarge)) {
                            if (!floating && value.isEmpty()) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (enabled) ShifaColors.Text.Tertiary else ShifaColors.Text.Disabled,
                                )
                            }
                            innerTextField()
                        }
                    }
                    if (trailingIcon != null && multiline) {
                        trailingIcon()
                    } else if (trailingIcon != null) {
                        // As tall as the text: a 44 touch target (the password eye) reaches into the padding instead
                        // of making this field taller than the ones beside it.
                        Box(Modifier.height(ShifaSize.S30), contentAlignment = Alignment.Center) {
                            Box(Modifier.wrapContentHeight(unbounded = true)) { trailingIcon() }
                        }
                    } else if (enabled && clearable && value.isNotEmpty()) {
                        Icon(
                            painterResource(Res.drawable.ic_x_20),
                            contentDescription = tr(Res.string.clear),
                            // Not a Tab or Enter stop (as a search box's clear): from a filled field the keyboard goes
                            // to the next field instead of landing here and erasing it. Touch and screen readers keep it.
                            modifier =
                                Modifier
                                    .clip(ShifaRadius.Full)
                                    .focusProperties { canFocus = false }
                                    .clickable { onValueChange("") },
                            tint = ShifaColors.Icon.Secondary,
                        )
                    }
                }
            },
        )
        supportingText?.let {
            Box(
                Modifier.fillMaxWidth().height(ShifaSize.S16).padding(horizontal = ShifaSpacing.Inset.Sm),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    it,
                    style = ShifaTextStyles.caption(),
                    color = if (isError) ShifaColors.Text.Error else ShifaColors.Text.Primary,
                )
            }
        }
    }
}
