@file:OptIn(ExperimentalTextApi::class)

package com.callreminder.app

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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

/** Palette from the Hollr icon: near-black plum, deep indigo into the icon's violet glow, lavender haze, white sheet. */
object Ui {
    val Ink = Color(0xFF0B0716)
    val Navy = Color(0xFF22145A)
    val Blue = Color(0xFF6A4AD6)
    val Sky = Color(0xFFC9B6FF)
    val Violet = Color(0xFF9A7BF2)
    /** The icon's purple, used for every accent (selected pills, main buttons, switches). */
    val Purple = Color(0xFF7652E6)
    val Sheet = Color(0xFFFFFFFF)
    val Text = Color(0xFF101217)
    val Muted = Color(0xFF7C818E)
    val Tile = Color(0xFFF1F2F5)
    val Line = Color(0xFFE9EAEF)
    val SearchBg = Color(0xFF1A1B22)
    val Good = Color(0xFF1F9D57)
    val Warn = Color(0xFFFFF3E2)
}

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

private val scheme = lightColorScheme(
    primary = Ui.Purple, onPrimary = Color.White,
    primaryContainer = Ui.Tile, onPrimaryContainer = Ui.Text,
    secondary = Ui.Blue, onSecondary = Color.White,
    secondaryContainer = Color(0xFFECE6FD), onSecondaryContainer = Ui.Text,
    tertiary = Ui.Violet,
    background = Ui.Sheet, onBackground = Ui.Text,
    surface = Ui.Sheet, onSurface = Ui.Text,
    surfaceVariant = Ui.Tile, onSurfaceVariant = Ui.Muted,
    surfaceContainerHigh = Color(0xFFF6F7F9), surfaceContainerHighest = Ui.Tile,
    outline = Color(0xFFC9CCD4), outlineVariant = Ui.Line,
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography().withFont(Inter), content = content)
}

/** The glowing header: dark navy into electric blue, a soft white bloom and a violet haze. */
val heroBrush: Brush
    get() = Brush.verticalGradient(0f to Ui.Ink, 0.45f to Ui.Navy, 1f to Ui.Blue)

@Composable
fun HeroBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(heroBrush)) {
        Box(Modifier.matchParentSize().background(
            Brush.radialGradient(listOf(Ui.Sky.copy(alpha = 0.55f), Color.Transparent), center = Offset(900f, 620f), radius = 700f)
        ))
        Box(Modifier.matchParentSize().background(
            Brush.radialGradient(listOf(Ui.Violet.copy(alpha = 0.45f), Color.Transparent), center = Offset(80f, 900f), radius = 650f)
        ))
        content()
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

val Caps = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.6.sp)

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), style = Caps, color = Ui.Muted, modifier = Modifier.padding(bottom = 8.dp))
}

/** Selectable pill: black when chosen, soft grey otherwise. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Ui.Purple else Ui.Tile, tween(220), label = "pillBg")
    val fg by animateColorAsState(if (selected) Color.White else Ui.Text, tween(220), label = "pillFg")
    Box(
        Modifier.bouncyClick(onClick = onClick).clip(RoundedCornerShape(50)).background(bg)
            .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Big rounded primary button, like "Become a Customer". */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, dark: Boolean = true, icon: ImageVector? = null) {
    Row(
        modifier.fillMaxWidth().height(56.dp).bouncyClick(strong = dark, pressed = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(50))
            .then(if (dark) Modifier.background(Ui.Purple) else Modifier.border(1.5.dp, Ui.Purple, RoundedCornerShape(50))),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (dark) Color.White else Ui.Purple, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = if (dark) Color.White else Ui.Purple, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Square action tile: small black icon square top-left, caps label bottom-left. */
@Composable
fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.height(86.dp).bouncyClick(RoundedCornerShape(14.dp), pressed = 0.9f, onClick = onClick)
            .background(Color.White.copy(alpha = 0.94f)).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(Ui.Purple), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
        Text(label.uppercase(), style = Caps, color = Ui.Text, maxLines = 1)
    }
}

/** Filled text field on the white sheet. */
@Composable
fun SheetField(
    value: String, onValueChange: (String) -> Unit, label: String,
    singleLine: Boolean = true, minLines: Int = 1,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
) {
    TextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        singleLine = singleLine, minLines = minLines, keyboardOptions = keyboardOptions,
        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Ui.Tile, unfocusedContainerColor = Ui.Tile,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedLabelColor = Ui.Muted, unfocusedLabelColor = Ui.Muted, cursorColor = Ui.Purple,
        )
    )
}

@Composable
fun CircleIconButton(icon: ImageVector, desc: String, onClick: () -> Unit, light: Boolean = true) {
    Box(
        Modifier.size(42.dp).bouncyClick(CircleShape, pressed = 0.85f, onClick = onClick)
            .background(if (light) Color.White.copy(alpha = 0.12f) else Ui.Tile),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = if (light) Color.White else Ui.Text, modifier = Modifier.size(20.dp)) }
}
