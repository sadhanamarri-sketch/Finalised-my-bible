package com.example.mybible.ui.screens

import android.graphics.Matrix
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.mybible.ui.theme.FrauncesFontFamily
import com.example.mybible.ui.theme.WorkSansFontFamily
import kotlin.math.min

// The app icon's own light and browns, whichever theme the app is in: the pages carry on from the icon.
private val GROUND = Color(0xFF1D120E)
private val LIGHT = listOf(
    0f to Color(0xFFCB5A22),
    0.17f to Color(0xFFB24616),
    0.36f to Color(0xFF8A300E),
    0.56f to Color(0xFF571B08),
    0.76f to Color(0xFF33120A),
    1f to GROUND
)
internal val WELCOME_TITLE = Color(0xFFEDE8DD)
internal val WELCOME_WORDS = Color(0xFFEADFD0)
internal val WELCOME_ACCENT = Color(0xFFE0836F)
private val SMALL_PRINT = Color(0xFFB5AA9C)
private val PROBLEM = Color(0xFFFFC9A3)
private val ON_ACCENT = Color(0xFF1C1A17)

// Lines of about the same length, rather than one word left on the last.
internal val WELCOME_EVEN_LINES = TextStyle(lineBreak = LineBreak.Heading)

internal val WELCOME_BUTTON_HEIGHT = 50.dp
internal val WELCOME_SKIP_HEIGHT = 48.dp

/** How things settle on these pages: quickly, then ever slower. */
internal val WELCOME_EASING = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * A page a new install opens with (signing in, reminders), on the app icon's light: [top], what it's about; [choices],
 * what there is to choose; and [foot], its buttons, at the foot of the page. On a phone on its side the last two are
 * beside the first.
 *
 * @param dawn how far the light has come up, from 0 to 1
 * @param contents all of it but the light and the ground
 */
@Composable
internal fun WelcomePage(
    name: String,
    dawn: () -> Float = { 1f },
    contents: Modifier = Modifier,
    top: @Composable () -> Unit,
    choices: (@Composable () -> Unit)? = null,
    foot: @Composable () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(GROUND)
            .semantics { paneTitle = name }
            // The app's pages are under this one: a tap between the buttons isn't theirs.
            .pointerInput(Unit) {}
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = dawn() }
                .background(IconLight)
        )
        BoxWithConstraints(contents.fillMaxSize().safeDrawingPadding()) {
            if (maxHeight < 480.dp && maxWidth > maxHeight) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) { top() }
                    Column(Modifier.weight(1f)) {
                        if (choices != null) {
                            choices()
                            Spacer(Modifier.height(24.dp))
                        }
                        foot()
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = TopThenFoot,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        top()
                        if (choices != null) {
                            Spacer(Modifier.height(26.dp))
                            choices()
                        }
                    }
                    Box(Modifier.padding(top = 32.dp).widthIn(max = 420.dp)) { foot() }
                }
            }
        }
    }
}

/** What the page is about some way down it, as far as there's room, and the buttons at its foot. */
private object TopThenFoot : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        outPositions[0] = min(totalSize * 18 / 100, totalSize - sizes.sum())
        outPositions[1] = totalSize - sizes[1]
    }
}

/** The icon's light: from beyond the top left corner, over the ground. */
private object IconLight : ShaderBrush() {
    override fun createShader(size: Size): Shader =
        RadialGradientShader(Offset.Zero, 1f, LIGHT.map { it.second }, LIGHT.map { it.first }).apply {
            setLocalMatrix(Matrix().apply {
                setScale(size.width * 1.18f, size.height * 0.66f)
                postTranslate(size.width * 0.06f, size.height * -0.04f)
            })
        }
}

/** The page's title, and under it a line or two of what it's for. */
@Composable
internal fun WelcomeWords(title: String, words: String, large: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = WELCOME_TITLE,
            fontFamily = FrauncesFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (large) 35.sp else 29.sp,
            lineHeight = 1.15.em,
            letterSpacing = (-0.01).em,
            textAlign = TextAlign.Center,
            style = WELCOME_EVEN_LINES,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = words,
            color = WELCOME_WORDS,
            fontFamily = WorkSansFontFamily,
            fontSize = 15.5.sp,
            lineHeight = 1.5.em,
            textAlign = TextAlign.Center,
            style = WELCOME_EVEN_LINES,
            modifier = Modifier.padding(top = 12.dp).widthIn(max = 288.dp)
        )
    }
}

/** A line over the buttons: something worth knowing, or what went wrong ([problem]). */
@Composable
internal fun WelcomeSmallPrint(text: String, problem: Boolean = false) {
    Text(
        text = text,
        color = if (problem) PROBLEM else SMALL_PRINT,
        fontFamily = WorkSansFontFamily,
        fontSize = 13.sp,
        lineHeight = 1.5.em,
        textAlign = TextAlign.Center,
        style = WELCOME_EVEN_LINES,
        modifier = Modifier
            .padding(bottom = 18.dp)
            .semantics { if (problem) liveRegion = LiveRegionMode.Polite }
    )
}

/** The page's main button. */
@Composable
internal fun WelcomeButton(label: String, onClick: () -> Unit) =
    PillButton(label, ON_ACCENT, WELCOME_ACCENT, WELCOME_BUTTON_HEIGHT, onClick)

/** The way past the page, under the main button: only its words. */
@Composable
internal fun WelcomeSkip(label: String, onClick: () -> Unit) =
    PillButton(label, WELCOME_TITLE, Color.Transparent, WELCOME_SKIP_HEIGHT, onClick)

@Composable
internal fun PillButton(
    label: String,
    color: Color,
    fill: Color,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    Box(
        modifier
            .heightIn(min = height)
            .clip(CircleShape)
            .background(fill)
            .clickable(interactionSource = null, indication = ripple(color = color), role = Role.Button, onClick = onClick)
            // Words alone have no edge to keep clear of.
            .padding(horizontal = if (fill == Color.Transparent) 4.dp else 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = color,
            fontFamily = WorkSansFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            style = TextStyle.Default
        )
    }
}

/**
 * What the page says for one [step] giving way to the next's, kept still at [alignment]. The same [kind] of step with
 * something of it changed just changes.
 */
@Composable
internal fun <T : Any> Changing(
    step: T,
    alignment: Alignment,
    kind: (T) -> Any = { it },
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = step,
        transitionSpec = { fadeIn(tween(260, delayMillis = 90)) togetherWith fadeOut(tween(90)) },
        contentAlignment = alignment,
        contentKey = kind,
        label = "WelcomeStep"
    ) { content(it) }
}
