package com.example.mybible.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.mybible.R
import com.example.mybible.reminders.ReminderFrequency
import com.example.mybible.reminders.ReminderMessages
import com.example.mybible.reminders.ReminderScheduler
import com.example.mybible.reminders.ReminderTheme
import com.example.mybible.ui.RemindersStep
import com.example.mybible.ui.components.ReminderHour
import com.example.mybible.ui.components.ReminderTimePickerDialog
import com.example.mybible.ui.components.formatMinutesLabel
import com.example.mybible.ui.theme.WorkSansFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The page offering the reading reminders, for each [step] of it (see RemindersFlow): one of them as the phone would
 * show it, the hours they keep to, and one button.
 *
 * @param reading the chapter they'd lead back to: "Genesis 1"
 * @param onNext the main button
 * @param contents the page without its ground, which is the sign-in page's too
 */
@Composable
fun RemindersScreen(
    step: RemindersStep,
    reading: String,
    startMinutes: Int,
    endMinutes: Int,
    frequency: ReminderFrequency,
    onStart: (Int) -> Unit,
    onEnd: (Int) -> Unit,
    onNext: () -> Unit,
    onNotNow: () -> Unit,
    contents: Modifier = Modifier
) {
    var choosing by remember { mutableStateOf<ReminderHour?>(null) }
    WelcomePage(
        name = "Reading reminders",
        contents = contents,
        top = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Reminder(
                    time = formatMinutesLabel(startMinutes),
                    message = ReminderMessages.byTheme.getValue(ReminderTheme.WORD).first().replace("{ref}", reading),
                    on = step == RemindersStep.ASK
                )
                Spacer(Modifier.height(26.dp))
                Changing(step, Alignment.TopCenter) { shown ->
                    when (shown) {
                        RemindersStep.ASK -> WelcomeWords(
                            "A nudge to read",
                            "A short message through the day, to take you back to the chapter you\u2019re reading."
                        )
                        RemindersStep.NOTIFICATIONS_OFF -> WelcomeWords(
                            "Notifications are off",
                            "Reminders can\u2019t reach you until notifications are allowed for My Bible."
                        )
                    }
                }
            }
        },
        choices = {
            Changing(step, Alignment.TopCenter) { shown ->
                if (shown == RemindersStep.ASK) Hours(startMinutes, endMinutes, frequency, onChange = { choosing = it })
                else Spacer(Modifier.fillMaxWidth())
            }
        },
        foot = {
            Changing(step, Alignment.BottomCenter) { shown ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (shown == RemindersStep.ASK) WelcomeSmallPrint("How often, and what they say,\ncan be changed in Settings.")
                    WelcomeButton(if (shown == RemindersStep.ASK) "Remind me" else "Allow notifications", onNext)
                    Spacer(Modifier.height(6.dp))
                    WelcomeSkip("Not now", onNotNow)
                }
            }
        }
    )
    choosing?.let { hour ->
        ReminderTimePickerDialog(
            hour = hour,
            startMinutes = startMinutes,
            endMinutes = endMinutes,
            onDismiss = { choosing = null },
            onSelect = if (hour == ReminderHour.START) onStart else onEnd
        )
    }
}

private val CARD_SHAPE = RoundedCornerShape(26.dp)

/** A color of the reminder: while the phone would show it, and dimmed when it wouldn't. */
private class Shade(private val on: Color, private val off: Color) {
    fun at(lit: Float) = lerp(off, on, lit)
}

private val CARD = Shade(Color(0xFFF4ECE0), Color(0xFF5B4236))
private val NAME = Shade(Color(0xFF2A1B14), Color(0xFFD9CABF))
private val TIME = Shade(Color(0xFF6B584C), Color(0xFFCDBBAE))
private val MESSAGE = Shade(Color(0xFF4A382E), Color(0xFFCDBBAE))
private val DISC = Shade(Color(0xFFA8431A), Color(0xFF7A5140))
private val SECOND = Shade(Color(0xFF8C6A57), Color(0xFF48322A))
private val THIRD = Shade(Color(0xFF5E4032), Color(0xFF36241E))

/**
 * A reminder as the phone shows one, with the day's next ones behind it. It comes in as they do, from above, and the
 * others out from behind it.
 */
@Composable
private fun Reminder(time: String, message: String, on: Boolean) {
    // Once: not again when the phone's turned.
    var arrived by rememberSaveable { mutableStateOf(false) }
    val landing = remember { Animatable(if (arrived) 1f else 0f) }
    val spread = remember { Animatable(if (arrived) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (arrived) return@LaunchedEffect
        // Once the page is there.
        delay(300)
        launch { landing.animateTo(1f, tween(520, easing = WELCOME_EASING)) }
        delay(260)
        spread.animateTo(1f, tween(480, easing = WELCOME_EASING))
        arrived = true
    }
    val lit by animateFloatAsState(if (on) 1f else 0f, tween(300), label = "ReminderLit")

    Row(
        Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            // Those behind it show this much under it.
            .padding(bottom = 28.dp)
            .graphicsLayer {
                alpha = landing.value
                // Otherwise what's drawn past the card, those behind it, is cut off until it's all there.
                compositingStrategy = CompositingStrategy.ModulateAlpha
                translationY = (1f - landing.value) * -40.dp.toPx()
            }
            .drawBehind {
                if (spread.value == 0f) return@drawBehind
                fun behind(color: Color, inset: Float, below: Float) = drawRoundRect(
                    color,
                    topLeft = Offset(inset, size.height / 2),
                    size = Size(size.width - 2 * inset, size.height / 2 + below * spread.value),
                    cornerRadius = CornerRadius(24.dp.toPx())
                )
                behind(THIRD.at(lit), inset = 27.dp.toPx(), below = 24.dp.toPx())
                behind(SECOND.at(lit), inset = 13.dp.toPx(), below = 12.dp.toPx())
            }
            .shadow(8.dp * spread.value * lit, CARD_SHAPE)
            .background(CARD.at(lit), CARD_SHAPE)
            .clearAndSetSemantics { contentDescription = "What a reminder looks like, at $time: $message" }
            .padding(start = 14.dp, top = 13.dp, end = 12.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(38.dp).background(DISC.at(lit), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(R.drawable.ic_notification), contentDescription = null, Modifier.size(23.dp).alpha(0.7f + 0.3f * lit))
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("My Bible", Modifier.alignByBaseline(), color = NAME.at(lit), fontWeight = FontWeight.Medium, style = CARD_TEXT)
                Text(time, Modifier.alignByBaseline(), color = TIME.at(lit), fontSize = 12.5.sp, style = CARD_TEXT)
            }
            Text(message, color = MESSAGE.at(lit), style = CARD_TEXT)
        }
    }
}

// The phone's own letters, as in its notifications.
private val CARD_TEXT = TextStyle(
    fontSize = 14.sp,
    lineHeight = 20.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)

/** When they come: the first and last hour, each changed with a tap, and the times that makes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hours(startMinutes: Int, endMinutes: Int, frequency: ReminderFrequency, onChange: (ReminderHour) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            Hour(startMinutes, "From", Modifier.align(Alignment.CenterVertically)) { onChange(ReminderHour.START) }
            Text(
                text = "to",
                color = WELCOME_WORDS,
                fontFamily = WorkSansFontFamily,
                fontSize = 15.sp,
                style = TextStyle.Default,
                // Said with the hour after it.
                modifier = Modifier.align(Alignment.CenterVertically).clearAndSetSemantics { }
            )
            Hour(endMinutes, "To", Modifier.align(Alignment.CenterVertically)) { onChange(ReminderHour.END) }
        }
        Text(
            text = timesADay(ReminderScheduler.slots(startMinutes, endMinutes, frequency)),
            color = Color(0xFFCDBFAF),
            fontFamily = WorkSansFontFamily,
            fontSize = 13.sp,
            lineHeight = 1.5.em,
            textAlign = TextAlign.Center,
            style = WELCOME_EVEN_LINES,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

@Composable
private fun Hour(minutes: Int, says: String, modifier: Modifier, onClick: () -> Unit) {
    val label = formatMinutesLabel(minutes)
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(WELCOME_TITLE.copy(alpha = 0.07f))
            .border(1.dp, WELCOME_TITLE.copy(alpha = 0.28f), CircleShape)
            .clickable(
                interactionSource = null,
                indication = ripple(color = WELCOME_TITLE),
                onClickLabel = "Change",
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = "$says $label" }
            .padding(start = 16.dp, end = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = WELCOME_TITLE,
            fontFamily = WorkSansFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            // Said above, with which of the two it is.
            modifier = Modifier.clearAndSetSemantics { },
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, Modifier.size(20.dp), tint = WELCOME_WORDS)
    }
}

/** "4 a day: 8 AM, 12 PM, 4 PM and 8 PM", from the times of day in minutes. */
internal fun timesADay(slots: List<Int>): String {
    val times = slots.map { formatMinutesLabel(it).replace(":00", "") }
    return "${times.size} a day: " + times.dropLast(1).joinToString() + " and " + times.last()
}
