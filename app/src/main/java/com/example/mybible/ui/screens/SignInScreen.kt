package com.example.mybible.ui.screens

import android.graphics.Matrix
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.mybible.R
import com.example.mybible.ui.SignInStep
import com.example.mybible.ui.theme.FrauncesFontFamily
import com.example.mybible.ui.theme.WorkSansFontFamily
import kotlin.math.min

// The app icon's own light and browns, whichever theme the app is in: the page carries on from the icon.
private val GROUND = Color(0xFF1D120E)
private val LIGHT = listOf(
    0f to Color(0xFFCB5A22),
    0.17f to Color(0xFFB24616),
    0.36f to Color(0xFF8A300E),
    0.56f to Color(0xFF571B08),
    0.76f to Color(0xFF33120A),
    1f to GROUND
)
private val TITLE = Color(0xFFEDE8DD)
private val WORDS = Color(0xFFEADFD0)
private val SMALL_PRINT = Color(0xFFB5AA9C)
private val PROBLEM = Color(0xFFFFC9A3)
private val ACCENT = Color(0xFFE0836F)
private val ON_ACCENT = Color(0xFF1C1A17)

// Lines of about the same length, rather than one word left on the last.
private val EVEN_LINES = TextStyle(lineBreak = LineBreak.Heading)

private const val APP_NAME = "My Bible"

private val BUTTON_HEIGHT = 50.dp
private val SKIP_HEIGHT = 48.dp

// The light comes up over the book as the page opens.
private const val DAWN_MS = 1100
private val DAWN = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Google's own letters for its button, only those in "Sign in with Google". */
private val GoogleButtonFont = FontFamily(Font(R.font.google_sans_button, FontWeight.Medium))

/**
 * The sign-in page, for each [step] of signing in (see SignInFlow): the logo in its own light, what signing in is for,
 * and one button.
 *
 * @param onNext the main button
 * @param onSkip "Not now" and "Skip"
 */
@Composable
fun SignInScreen(step: SignInStep, firstOpening: Boolean, onNext: () -> Unit, onSkip: () -> Unit) {
    // Once: not again when the phone's turned.
    var risen by rememberSaveable { mutableStateOf(false) }
    val dawn = remember { Animatable(if (risen) 1f else 0f) }
    LaunchedEffect(Unit) {
        dawn.animateTo(1f, tween(DAWN_MS, easing = DAWN))
        risen = true
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(GROUND)
            .semantics { paneTitle = "Sign in" }
            // The app's pages are under this one: a tap between the buttons isn't theirs.
            .pointerInput(Unit) {}
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = dawn.value }
                .background(LogoLight)
        )
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (maxHeight < 480.dp && maxWidth > maxHeight) {
                // A phone on its side: the logo and words on the left, the buttons on the right.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LogoAndWords(step, Modifier.weight(1f)) { dawn.value }
                    Buttons(step, firstOpening, onNext, onSkip, Modifier.weight(1f))
                }
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = LogoThenFoot,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LogoAndWords(step, Modifier.fillMaxWidth()) { dawn.value }
                    Buttons(step, firstOpening, onNext, onSkip, Modifier.padding(top = 32.dp).widthIn(max = 420.dp))
                }
            }
        }
    }
}

/** The logo and its words some way down the page, the buttons at its foot. With less room the logo's higher up. */
private object LogoThenFoot : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        outPositions[0] = min(totalSize * 18 / 100, (totalSize - sizes.sum()) / 2)
        outPositions[1] = totalSize - sizes[1]
    }
}

/** The icon's light: from beyond the top left corner, over the ground. */
private object LogoLight : ShaderBrush() {
    override fun createShader(size: Size): Shader =
        RadialGradientShader(Offset.Zero, 1f, LIGHT.map { it.second }, LIGHT.map { it.first }).apply {
            setLocalMatrix(Matrix().apply {
                setScale(size.width * 1.18f, size.height * 0.66f)
                postTranslate(size.width * 0.06f, size.height * -0.04f)
            })
        }
}

@Composable
private fun LogoAndWords(step: SignInStep, modifier: Modifier, dawn: () -> Float) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painterResource(R.drawable.logo_mark),
            contentDescription = null,
            Modifier
                .size(136.dp, 116.dp)
                .graphicsLayer {
                    alpha = dawn()
                    translationY = (1f - dawn()) * 12.dp.toPx()
                }
        )
        Spacer(Modifier.height(26.dp))
        Changing(step, Alignment.TopCenter) { shown ->
            Column(
                Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val title = title(shown)
                Text(
                    text = title,
                    color = TITLE,
                    fontFamily = FrauncesFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (title == APP_NAME) 35.sp else 29.sp,
                    lineHeight = 1.15.em,
                    letterSpacing = (-0.01).em,
                    textAlign = TextAlign.Center,
                    style = EVEN_LINES,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = words(shown),
                    color = WORDS,
                    fontFamily = WorkSansFontFamily,
                    fontSize = 15.5.sp,
                    lineHeight = 1.5.em,
                    textAlign = TextAlign.Center,
                    style = EVEN_LINES,
                    modifier = Modifier.padding(top = 12.dp).widthIn(max = 288.dp)
                )
            }
        }
    }
}

@Composable
private fun Buttons(step: SignInStep, firstOpening: Boolean, onNext: () -> Unit, onSkip: () -> Unit, modifier: Modifier) {
    Changing(step, Alignment.BottomCenter, modifier) { shown ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val problem = problem(shown)
            val small = problem ?: smallPrint(shown)
            if (small != null) {
                Text(
                    text = small,
                    color = if (problem != null) PROBLEM else SMALL_PRINT,
                    fontFamily = WorkSansFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 1.5.em,
                    textAlign = TextAlign.Center,
                    style = EVEN_LINES,
                    modifier = Modifier
                        .padding(bottom = 18.dp)
                        .semantics { if (problem != null) liveRegion = LiveRegionMode.Polite }
                )
            }
            val working = shown == SignInStep.Looking || (shown as? SignInStep.Found)?.bringingBack == true
            when {
                working -> Box(Modifier.fillMaxWidth().height(BUTTON_HEIGHT), Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = ACCENT, strokeWidth = 2.5.dp)
                }
                shown is SignInStep.Ask -> GoogleButton(onNext)
                else -> PillButton(nextLabel(shown, firstOpening), ON_ACCENT, BUTTON_HEIGHT, onNext, fill = ACCENT)
            }
            Spacer(Modifier.height(6.dp))
            val skip = skipLabel(shown)
            if (skip != null) PillButton(skip, TITLE, SKIP_HEIGHT, onSkip) else Spacer(Modifier.height(SKIP_HEIGHT))
        }
    }
}

/**
 * One step's words giving way to the next's, kept still at [alignment]. The same step with something of it changed
 * just changes.
 */
@Composable
private fun Changing(step: SignInStep, alignment: Alignment, modifier: Modifier = Modifier, content: @Composable (SignInStep) -> Unit) {
    AnimatedContent(
        targetState = step,
        modifier = modifier,
        transitionSpec = { fadeIn(tween(260, delayMillis = 90)) togetherWith fadeOut(tween(90)) },
        contentAlignment = alignment,
        contentKey = { it::class },
        label = "SignInStep"
    ) { content(it) }
}

/** Google's own button, as its branding rules have it: white, its "G" in color, and its words in its letters. */
@Composable
private fun GoogleButton(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = BUTTON_HEIGHT)
            .clip(CircleShape)
            .background(Color.White)
            .border(1.dp, Color(0xFF747775), CircleShape)
            .clickable(interactionSource = null, indication = ripple(color = Color(0xFF1F1F1F)), role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(R.drawable.google_g), contentDescription = null, Modifier.size(20.dp))
        Text(
            text = "Sign in with Google",
            color = Color(0xFF1F1F1F),
            fontFamily = GoogleButtonFont,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            style = TextStyle.Default
        )
    }
}

/** The app's own rounded button. With no [fill], only its words. */
@Composable
private fun PillButton(label: String, color: Color, height: Dp, onClick: () -> Unit, fill: Color = Color.Transparent) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .clip(CircleShape)
            .background(fill)
            .clickable(interactionSource = null, indication = ripple(color = color), role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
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

private fun title(step: SignInStep): String = when (step) {
    is SignInStep.Ask, SignInStep.Looking -> APP_NAME
    is SignInStep.Found -> "Welcome back"
    SignInStep.NotAllowed -> "Google Drive wasn\u2019t allowed"
    is SignInStep.NotReached -> if (step.problem == null) "Couldn\u2019t reach Google Drive" else "Google Drive had a problem"
    is SignInStep.Ready -> if (step.broughtBack != null) "It\u2019s all back" else "You\u2019re all set"
}

private fun words(step: SignInStep): String = when (step) {
    is SignInStep.Ask -> "Sign in to keep your notes, highlights and progress safe, even if you change phones."
    SignInStep.Looking -> "Looking for your backup\u2026"
    is SignInStep.Found -> {
        val from = step.backup.madeOn()?.let { " from $it" }.orEmpty()
        "Your backup$from has ${step.backup.contents()}."
    }
    SignInStep.NotAllowed -> "Without it, your notes, highlights and progress stay on this phone only."
    is SignInStep.NotReached ->
        if (step.problem == null) "Check your internet and try again. If you skip, the app tries again by itself."
        else "It couldn\u2019t say whether you have a backup. If you skip, the app tries again by itself."
    is SignInStep.Ready -> when {
        step.broughtBack != null -> "${step.broughtBack.contents()}, backed up every day from now on."
        step.unreadable -> "There\u2019s a backup that can\u2019t be read. It\u2019s kept, and a new one is saved beside it every day."
        else -> "Your notes, highlights and progress will be saved to your Google Drive every day."
    }
}

private fun problem(step: SignInStep): String? = when (step) {
    is SignInStep.Ask -> step.problem
    is SignInStep.Found -> step.problem
    is SignInStep.NotReached -> step.problem
    else -> null
}

private fun smallPrint(step: SignInStep): String? = when (step) {
    is SignInStep.Ask -> "They\u2019re saved in your own Google Drive.\nThe app can\u2019t see your other files."
    is SignInStep.Found -> "Bring it back and it\u2019s kept up to date every day.\n\u201cNot now\u201d leaves it in your Google Drive."
    SignInStep.NotAllowed -> "The app can\u2019t see your other files there."
    is SignInStep.Ready -> "You can change this in Settings."
    SignInStep.Looking, is SignInStep.NotReached -> null
}

private fun nextLabel(step: SignInStep, firstOpening: Boolean): String = when (step) {
    is SignInStep.Found -> "Bring it back"
    SignInStep.NotAllowed -> "Allow Google Drive"
    is SignInStep.NotReached -> "Try again"
    is SignInStep.Ready -> if (firstOpening) "Start reading" else "Done"
    // Google's button, and none while looking.
    is SignInStep.Ask, SignInStep.Looking -> ""
}

private fun skipLabel(step: SignInStep): String? = when (step) {
    SignInStep.Looking, is SignInStep.NotReached -> "Skip"
    is SignInStep.Found -> if (step.bringingBack) null else "Not now"
    is SignInStep.Ask, SignInStep.NotAllowed -> "Not now"
    is SignInStep.Ready -> null
}
