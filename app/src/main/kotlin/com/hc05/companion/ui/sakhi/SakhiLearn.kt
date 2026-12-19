package com.hc05.companion.ui.sakhi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.LocalAppLanguage
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import kotlinx.coroutines.delay

private const val LESSON_SIZE = 3

/** Screen 10: short cases with Sakhi. */
@Composable
fun SakhiLearnScreen(
    safetyEngine: ClinicalSafetyEngine,
    streak: Int,
    onAnswered: (correct: Boolean) -> Unit,
    reviews: String,
    onReviewsChange: (String) -> Unit
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    // 0 = not answered, 1 = chose "Refer now", 2 = chose "Rest at home"
    var choice by rememberSaveable { mutableIntStateOf(0) }
    val case = SakhiCases.all[index % SakhiCases.all.size]
    val needsReferral by produceState<Boolean?>(initialValue = null, case) {
        value = SakhiCases.needsReferral(case, safetyEngine)
    }
    var plan by remember { mutableStateOf(PracticeSchedule.decode(reviews)) }
    fun remember(correctAnswer: Boolean) {
        val now = System.currentTimeMillis()
        val review = PracticeSchedule.afterAnswer(plan[index], correctAnswer, now)
        plan = if (review == null) plan - index else plan + (index to review)
        onReviewsChange(PracticeSchedule.encode(plan))
        onAnswered(correctAnswer)
    }
    var lessonStep by rememberSaveable { mutableIntStateOf(0) }
    val answered = choice != 0 && needsReferral != null
    val correct = answered && (choice == 1) == needsReferral

    val text = hcString(case.textRes)
    val speaker = rememberSpeaker(LocalAppLanguage.current.code)
    var talking by remember { mutableStateOf(false) }
    LaunchedEffect(lessonStep) {
        talking = true
        delay(1800)
        talking = false
    }

    val mood = when {
        !answered -> Mood.NEUTRAL
        correct -> Mood.HAPPY
        else -> Mood.CONCERNED
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = ScreenPadding, end = ScreenPadding, top = ScreenPadding, bottom = SakhiButtonClearance),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                hcString(LocR.string.sk_learn_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            Icon(
                SakhiIcons.Flame,
                contentDescription = hcString(LocR.string.sk_streak),
                tint = HcColors.Warning,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(streak.toString(), style = MaterialTheme.typography.titleLarge, color = HcColors.Warning)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(LESSON_SIZE) { bar ->
                val position = lessonStep % LESSON_SIZE
                val filled = bar < position || (bar == position && answered)
                Box(
                    Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (filled) HcColors.Primary else HcColors.Border)
                )
            }
        }

        SakhiFace(mood = mood, talking = talking)

        SakhiCard(modifier = Modifier.fillMaxWidth()) {
            Text(text, style = MaterialTheme.typography.titleMedium)
            if (speaker.isReady) {
                Spacer(Modifier.height(8.dp))
                SakhiIconButton(
                    SakhiIcons.Speaker,
                    hcString(LocR.string.sk_play),
                    onClick = { speaker.speak(text) }
                )
            }
        }

        if (!answered) {
            Text(hcString(LocR.string.sk_learn_prompt), style = MaterialTheme.typography.titleLarge)
            SakhiButton(
                text = hcString(LocR.string.sk_learn_refer),
                onClick = {
                    val expected = needsReferral ?: return@SakhiButton
                    choice = 1
                    remember(expected)
                },
                style = SakhiButtonStyle.Danger,
                icon = SakhiIcons.Warning,
                enabled = needsReferral != null,
                modifier = Modifier.fillMaxWidth()
            )
            SakhiButton(
                text = hcString(LocR.string.sk_learn_rest),
                onClick = {
                    val expected = needsReferral ?: return@SakhiButton
                    choice = 2
                    remember(!expected)
                },
                style = SakhiButtonStyle.Secondary,
                icon = SakhiIcons.House,
                enabled = needsReferral != null,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            val feedback = when {
                correct -> LocR.string.sk_learn_right
                needsReferral == true -> LocR.string.sk_learn_wrong_danger
                else -> LocR.string.sk_learn_wrong_safe
            }
            SakhiCard(
                modifier = Modifier.fillMaxWidth(),
                color = if (correct) HcColors.SuccessContainer else HcColors.WarningContainer,
                border = if (correct) HcColors.Success else HcColors.Warning
            ) {
                Text(
                    hcString(feedback),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SakhiButton(
                text = hcString(LocR.string.sk_learn_next),
                onClick = {
                    choice = 0
                    index = PracticeSchedule.nextCase(
                        index,
                        SakhiCases.all.size,
                        plan,
                        System.currentTimeMillis()
                    )
                    lessonStep++
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
