package com.example.mybible.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mybible.R
import com.example.mybible.ui.SignInStep

private const val APP_NAME = "My Bible"

// The light comes up over the book as the page opens.
private const val DAWN_MS = 1100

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
        dawn.animateTo(1f, tween(DAWN_MS, easing = WELCOME_EASING))
        risen = true
    }
    WelcomePage(
        name = "Sign in",
        dawn = { dawn.value },
        top = { LogoAndWords(step) { dawn.value } },
        foot = { Buttons(step, firstOpening, onNext, onSkip) }
    )
}

@Composable
private fun LogoAndWords(step: SignInStep, dawn: () -> Float) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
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
        Changing(step, Alignment.TopCenter, kind = { it::class }) { shown ->
            val title = title(shown)
            WelcomeWords(title, words(shown), large = title == APP_NAME)
        }
    }
}

@Composable
private fun Buttons(step: SignInStep, firstOpening: Boolean, onNext: () -> Unit, onSkip: () -> Unit) {
    Changing(step, Alignment.BottomCenter, kind = { it::class }) { shown ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val problem = problem(shown)
            (problem ?: smallPrint(shown))?.let { WelcomeSmallPrint(it, problem = problem != null) }
            val working = shown == SignInStep.Looking || (shown as? SignInStep.Found)?.bringingBack == true
            when {
                working -> Box(Modifier.fillMaxWidth().height(WELCOME_BUTTON_HEIGHT), Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = WELCOME_ACCENT, strokeWidth = 2.5.dp)
                }
                shown is SignInStep.Ask -> GoogleButton(onNext)
                else -> WelcomeButton(nextLabel(shown, firstOpening), onNext)
            }
            Spacer(Modifier.height(6.dp))
            val skip = skipLabel(shown)
            if (skip != null) WelcomeSkip(skip, onSkip) else Spacer(Modifier.height(WELCOME_SKIP_HEIGHT))
        }
    }
}

/** Google's own button, as its branding rules have it: white, its "G" in color, and its words in its letters. */
@Composable
private fun GoogleButton(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = WELCOME_BUTTON_HEIGHT)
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
    // The reminders come after it at the first opening (see RemindersScreen).
    is SignInStep.Ready -> if (firstOpening) "Next" else "Done"
    // Google's button, and none while looking.
    is SignInStep.Ask, SignInStep.Looking -> ""
}

private fun skipLabel(step: SignInStep): String? = when (step) {
    SignInStep.Looking, is SignInStep.NotReached -> "Skip"
    is SignInStep.Found -> if (step.bringingBack) null else "Not now"
    is SignInStep.Ask, SignInStep.NotAllowed -> "Not now"
    is SignInStep.Ready -> null
}
