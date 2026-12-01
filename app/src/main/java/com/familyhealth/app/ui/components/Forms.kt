package com.familyhealth.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type

/** Small gray label above a group of controls. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Text(text, style = Type.Small.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A soft gray text box with a placeholder. */
@Composable
fun InputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 46.dp,
    fontSize: Int = 15,
    cursor: Color = Palette.Ink,
    maxLength: Int = 200,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    password: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Box(
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Field)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { leading(); Spacer(Modifier.width(10.dp)) }
            Box(Modifier.weight(1f), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                if (value.isEmpty()) Text(placeholder, fontSize = fontSize.sp, color = Palette.Faint)
                BasicTextField(
                    value = value,
                    onValueChange = { if (it.length <= maxLength) onValueChange(it) },
                    singleLine = singleLine,
                    textStyle = TextStyle(fontSize = fontSize.sp, color = Palette.Ink, lineHeight = (fontSize + 7).sp),
                    cursorBrush = SolidColor(cursor),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
                    ),
                    visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
                    else androidx.compose.ui.text.input.VisualTransformation.None,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
        }
    }
}

/** Selectable rounded chip; filled with [color] when on. */
@Composable
fun Chip(
    label: String,
    selected: Boolean,
    color: Color = Palette.Ink,
    icon: String? = null,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (selected) color else Palette.Field, tween(180), label = "chip")
    val fg by animateColorAsState(if (selected) Color.White else Palette.Ink, tween(180), label = "chipText")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(34.dp)
            .pressable(pressedScale = 0.92f, onClick = onClick)
            .clip(RoundedCornerShape(17.dp))
            .background(bg)
            .padding(horizontal = 13.dp),
    ) {
        if (icon != null) {
            SvgIcon(icon, fg, size = 15.dp)
            Spacer(Modifier.width(5.dp))
        }
        Text(label, fontSize = 14.sp, color = fg, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** − n + with the number rolling as it changes. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, min: Int = 1, max: Int = 12, color: Color = Palette.Ink, suffix: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RoundButton(IconPaths.MINUS, enabled = value > min) { onChange((value - 1).coerceAtLeast(min)) }
        Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(value, Type.Number.copy(fontSize = 24.sp, color = color))
            if (suffix.isNotEmpty()) Text(" $suffix", style = Type.Small, modifier = Modifier.padding(bottom = 4.dp))
        }
        RoundButton(IconPaths.PLUS, enabled = value < max) { onChange((value + 1).coerceAtMost(max)) }
    }
}

@Composable
fun RoundButton(icon: String, enabled: Boolean = true, size: Dp = 36.dp, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .pressable(enabled = enabled, pressedScale = 0.85f, onClick = onClick)
            .clip(CircleShape)
            .border(1.5.dp, if (enabled) Palette.Ink else Palette.Off, CircleShape),
    ) { SvgIcon(icon, if (enabled) Palette.Ink else Palette.Off, size = 16.dp, stroke = 2.4f) }
}

/** Back arrow, centered title and an optional action on the right. */
@Composable
fun TopBar(title: String, onBack: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).pressable(onClick = onBack).clip(CircleShape).background(Color.White),
        ) { SvgIcon(IconPaths.BACK, Palette.Ink, size = 20.dp, stroke = 2.2f) }
        Text(
            title, style = Type.Section, modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Box(Modifier.widthIn(min = 64.dp), contentAlignment = Alignment.CenterEnd) { action?.invoke() }
    }
}

/** Black pill button; grays out when disabled. */
@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Palette.Ink, onClick: () -> Unit) {
    val bg by animateColorAsState(if (enabled) color else Palette.Off, label = "primary")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(46.dp)
            .pressable(enabled = enabled, pressedScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(25.dp))
            .background(bg),
    ) {
        AnimatedContent(
            label,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() },
            label = "primaryLabel",
        ) { Text(it, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** A tappable settings row: label on the left, value and chevron on the right. */
@Composable
fun ValueRow(label: String, value: String, icon: String? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.Field)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        if (icon != null) {
            SvgIcon(icon, Palette.Muted, size = 18.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(label, fontSize = 15.sp, color = Palette.Ink, modifier = Modifier.weight(1f))
        Text(value, fontSize = 15.sp, color = Palette.Muted)
        Spacer(Modifier.width(4.dp))
        SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp)
    }
}

/** Column with the standard sheet/page spacing. */
@Composable
fun FormColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}
