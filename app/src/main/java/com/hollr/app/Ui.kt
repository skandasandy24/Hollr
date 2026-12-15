@file:OptIn(ExperimentalTextApi::class)

package com.hollr.app

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Near-black screens, dark grey cards, white main buttons, and the logo's purple for whatever is selected. */
object Ui {
    val Bg = Color(0xFF0C0C0E)
    val Card = Color(0xFF19191C)
    val Tile = Color(0xFF29292D)
    val TileHigh = Color(0xFF3B3B41)
    val Line = Color(0xFF2C2C31)
    val Text = Color(0xFFFFFFFF)
    val Muted = Color(0xFFA0A0AA)
    /** Text on the white buttons. */
    val OnWhite = Color(0xFF111114)
    val Purple = Color(0xFF7652E6)
    /** Purple that stays readable as text or a small icon on the dark cards. */
    val Lilac = Color(0xFFB39DFF)
    val Good = Color(0xFF3CCB7F)
    val Bad = Color(0xFFFF8A73)
    val Morning = Color(0xFF45D19A)
    val Afternoon = Color(0xFFFF8A73)
    val Evening = Color(0xFFB39DFF)
    val Night = Color(0xFF7FB2FF)
    /** Reminder card colours; white text is readable on all of them. */
    val Cards = listOf(Purple, Color(0xFFCB3F2D), Color(0xFF14804A), Color(0xFF2563EB), Color(0xFFB45309), Color(0xFFB8246E))
}

/** Every reminder keeps the same card colour for life. */
fun Reminder.accent(): Color = Ui.Cards[((id xor (id ushr 7)) and Long.MAX_VALUE).rem(Ui.Cards.size).toInt()]

private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Inter = FontFamily(inter(300), inter(400), inter(500), inter(600), inter(700))
val Narrow = FontFamily(
    Font(R.font.archivo_narrow, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private fun Typography.withFont(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

private val scheme = darkColorScheme(
    primary = Ui.Purple, onPrimary = Color.White,
    primaryContainer = Ui.Tile, onPrimaryContainer = Ui.Text,
    secondary = Ui.Lilac, onSecondary = Ui.OnWhite,
    secondaryContainer = Ui.Tile, onSecondaryContainer = Ui.Text,
    tertiary = Ui.Lilac,
    background = Ui.Bg, onBackground = Ui.Text,
    surface = Ui.Bg, onSurface = Ui.Text,
    surfaceVariant = Ui.Tile, onSurfaceVariant = Ui.Muted,
    surfaceContainerHigh = Ui.Card, surfaceContainerHighest = Ui.Tile,
    outline = Ui.TileHigh, outlineVariant = Ui.Line,
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography().withFont(Inter)) {
        // Plain text is white Inter with natural spacing (Material's default is spaced out).
        CompositionLocalProvider(
            LocalContentColor provides Ui.Text,
            LocalTextStyle provides TextStyle(fontFamily = Inter, fontSize = 16.sp, letterSpacing = 0.sp),
            content = content
        )
    }
}

/* ---------- Press feel: springy squash + a light tick, used by every tappable thing ---------- */

/** Scales the element down while pressed and springs it back with a little overshoot. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.93f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow), label = "press"
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

fun View.tick(strong: Boolean = false) {
    performHapticFeedback(if (strong) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
}

/**
 * clickable() with the bounce and haptic tick built in. The touch area and its press glow are clipped
 * to [shape], so a pill presses as a pill (no rectangular highlight around it).
 */
@Composable
fun Modifier.bouncyClick(
    shape: Shape = RoundedCornerShape(50),
    strong: Boolean = false,
    pressed: Float = 0.93f,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    return this
        .pressScale(source, pressed)
        .clip(shape)
        .clickable(interactionSource = source, indication = ripple(color = Color.Gray)) {
            view.tick(strong); onClick()
        }
}

/** Small heading with an optional icon. */
@Composable
fun SectionLabel(text: String, color: Color = Ui.Text, icon: ImageVector? = null) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (icon != null) {
            Spacer(Modifier.width(6.dp))
            Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        }
    }
}

/** Dark rounded card that groups one part of a screen. */
@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ui.Card).padding(16.dp), content = content)
}

/** One choice out of a few: a pill with a radio dot that fills purple when chosen. [radio] false makes it a plain button. */
@Composable
fun Pill(text: String, selected: Boolean, radio: Boolean = true, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Ui.TileHigh else if (radio) Color.Transparent else Ui.Tile, tween(220), label = "pillBg")
    val edge by animateColorAsState(if (selected || !radio) Color.Transparent else Ui.TileHigh, tween(220), label = "pillEdge")
    val dot by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "pillDot")
    Row(
        Modifier.bouncyClick(onClick = onClick).background(bg).border(1.dp, edge, RoundedCornerShape(50))
            .semantics { if (radio) { this.selected = selected; role = Role.RadioButton } }
            .heightIn(min = 42.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (radio) {
            Box(
                Modifier.size(14.dp).border(1.5.dp, if (selected) Color.White else Ui.Muted, CircleShape),
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(11.dp).graphicsLayer { scaleX = dot; scaleY = dot }.background(Ui.Purple, CircleShape)) }
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Ui.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Big rounded button: white for the main action ([main]), dark grey for the others. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = true, icon: ImageVector? = null) {
    val fg = if (main) Ui.OnWhite else Ui.Text
    Row(
        modifier.fillMaxWidth().height(56.dp).bouncyClick(strong = main, pressed = 0.96f, onClick = onClick)
            .background(if (main) Color.White else Ui.Tile),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Square choice with an icon on top, purple when chosen. */
@Composable
fun IconTile(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Ui.Purple else Ui.Card, tween(220), label = "tileBg")
    Column(
        modifier.height(84.dp).bouncyClick(RoundedCornerShape(20.dp), pressed = 0.92f, onClick = onClick).background(bg)
            .semantics { this.selected = selected; role = Role.RadioButton }.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = Ui.Text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, color = Ui.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Fat track with a dot per step and a white knob showing the value. Drag it or tap a step. */
@Composable
fun DotSlider(value: Int, steps: Int, desc: String, knobText: (Int) -> String, onChange: (Int) -> Unit) {
    val view = LocalView.current
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    fun set(v: Int) { if (v != current) { view.tick(); change(v) } }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(44.dp)
            .semantics {
                contentDescription = desc
                stateDescription = knobText(value)
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..(steps - 1).toFloat(), steps - 2)
                setProgress { set(it.roundToInt().coerceIn(0, steps - 1)); true }
            }
            .pointerInput(steps) {
                val half = 22.dp.toPx()
                detectTapGestures { p -> set((((p.x - half) / (size.width - 2 * half)) * (steps - 1)).roundToInt().coerceIn(0, steps - 1)) }
            }
            .pointerInput(steps) {
                val half = 22.dp.toPx()
                detectHorizontalDragGestures { ch, _ ->
                    ch.consume()
                    set((((ch.position.x - half) / (size.width - 2 * half)) * (steps - 1)).roundToInt().coerceIn(0, steps - 1))
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val gap = (maxWidth - 44.dp) / (steps - 1)
        val x by animateDpAsState(gap * value, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium), label = "knob")
        Box(Modifier.fillMaxWidth().height(36.dp).background(Ui.Tile, RoundedCornerShape(50)))
        Box(Modifier.width(x.coerceAtLeast(0.dp) + 40.dp).height(36.dp).background(Ui.Purple, RoundedCornerShape(50)))
        for (i in 0 until steps) {
            Box(Modifier.offset(x = gap * i + 19.dp).size(6.dp).background(Color.White.copy(alpha = if (i <= value) 0.45f else 0.2f), CircleShape))
        }
        Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.size(44.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Text(knobText(value), color = Ui.Purple, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Dark outlined text field. */
@Composable
fun SheetField(
    value: String, onValueChange: (String) -> Unit, label: String,
    singleLine: Boolean = true, minLines: Int = 1,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        singleLine = singleLine, minLines = minLines, keyboardOptions = keyboardOptions,
        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Ui.Purple, unfocusedBorderColor = Ui.TileHigh,
            focusedLabelColor = Ui.Lilac, unfocusedLabelColor = Ui.Muted, cursorColor = Ui.Lilac,
        )
    )
}

@Composable
fun CircleIconButton(icon: ImageVector, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(44.dp).bouncyClick(CircleShape, pressed = 0.85f, onClick = onClick).background(Ui.Tile),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = Ui.Text, modifier = Modifier.size(20.dp)) }
}

/** Back button, centred title and one more round button, shared by the full-screen pages. */
@Composable
fun PageBar(title: String, onBack: () -> Unit, icon: ImageVector, desc: String, onIcon: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        CircleIconButton(icon, desc, onClick = onIcon)
    }
}

@Composable
fun switchColors() = SwitchDefaults.colors(
    checkedTrackColor = Ui.Purple, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
    uncheckedTrackColor = Ui.Tile, uncheckedThumbColor = Ui.Muted, uncheckedBorderColor = Color.Transparent,
)
