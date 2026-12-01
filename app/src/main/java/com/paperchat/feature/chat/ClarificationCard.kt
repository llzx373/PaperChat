package com.paperchat.feature.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paperchat.data.ClarificationEntity
import com.paperchat.data.clarify.ClarifyAnswer
import com.paperchat.data.clarify.ClarifyProtocol
import com.paperchat.data.clarify.ClarifyQuestion
import com.paperchat.data.clarify.ClarifyStatus
import com.paperchat.data.settings.MotionScale
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.motion.LocalMotionScale
import com.paperchat.ui.motion.PaperEase
import com.paperchat.ui.motion.inkDissolve
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.delay

@Composable
fun ClarificationCard(
    pending: PendingClarification,
    answers: Map<String, ClarifyAnswer>,
    index: Int,
    onIndexChange: (Int) -> Unit,
    onAnswerChange: (String, ClarifyAnswer) -> Unit,
    onSubmit: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val questions = pending.questions
    if (questions.isEmpty()) return
    val safeIndex = index.coerceIn(0, questions.lastIndex)
    val answeredCount = questions.count { hasAnswer(answers[it.id]) }
    val motion = LocalMotionScale.current
    var emerged by rememberSaveable(pending.id) { mutableStateOf(false) }
    LaunchedEffect(pending.id) { emerged = true }
    val appear by animateFloatAsState(
        targetValue = if (emerged) 1f else 0f,
        animationSpec = if (motion <= MotionScale.OFF) {
            snap()
        } else {
            tween((420 * motion).toInt().coerceAtLeast(1), easing = PaperEase)
        },
        label = "clarificationAppear",
    )
    val pagerState = rememberPagerState(initialPage = safeIndex) { questions.size }
    val tabState = rememberLazyListState()
    val footerRequester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    LaunchedEffect(imeVisible) {
        if (imeVisible) footerRequester.bringIntoView()
    }

    LaunchedEffect(safeIndex) {
        if (pagerState.currentPage != safeIndex) {
            if (motion <= MotionScale.REDUCED) {
                pagerState.scrollToPage(safeIndex)
            } else {
                pagerState.animateScrollToPage(safeIndex)
            }
        }
        if (questions.size > 5) {
            tabState.animateScrollToItem((safeIndex - 2).coerceAtLeast(0))
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != safeIndex) onIndexChange(pagerState.currentPage)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("clarification-card")
            .semantics { liveRegion = LiveRegionMode.Polite }
            .inkDissolve(progress = appear, seed = 0.31f)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.washSubtle)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "先确认几件事",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "已回答 $answeredCount/${questions.size}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
        }
        if (pending.reason.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = pending.reason,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = "你的问题：${pending.sourceText}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkTertiary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(11.dp))
        if (questions.size <= 5) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                questions.forEachIndexed { tabIndex, question ->
                    ClarifyTab(
                        tabIndex = tabIndex,
                        total = questions.size,
                        answered = hasAnswer(answers[question.id]),
                        selected = tabIndex == safeIndex,
                        modifier = Modifier.weight(1f),
                        onClick = { onIndexChange(tabIndex) },
                    )
                }
            }
        } else {
            LazyRow(
                state = tabState,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                itemsIndexed(questions, key = { _, question -> question.id }) { tabIndex, question ->
                    ClarifyTab(
                        tabIndex = tabIndex,
                        total = questions.size,
                        answered = hasAnswer(answers[question.id]),
                        selected = tabIndex == safeIndex,
                        onClick = { onIndexChange(tabIndex) },
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth(),
            beyondViewportPageCount = questions.lastIndex,
            key = { page -> questions[page].id },
        ) { page ->
            QuestionPage(
                question = questions[page],
                pageIndex = page,
                total = questions.size,
                answer = answers[questions[page].id] ?: ClarifyAnswer(),
                onAnswerChange = { answer -> onAnswerChange(questions[page].id, answer) },
                modifier = if (page == pagerState.currentPage) {
                    Modifier
                } else {
                    Modifier.clearAndSetSemantics { }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(footerRequester),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaperTextButton(
                text = "跳过澄清，直接回答",
                onClick = onSkip,
                color = colors.inkTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.weight(1f))
            if (safeIndex > 0) {
                PaperTextButton(
                    text = "上一步",
                    onClick = { onIndexChange(safeIndex - 1) },
                    color = colors.inkSecondary,
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.width(4.dp))
            }
            val submitLabel = when {
                safeIndex != questions.lastIndex -> "继续"
                answeredCount == 0 -> "直接回答"
                else -> "提交"
            }
            PaperTextButton(
                text = submitLabel,
                onClick = {
                    if (safeIndex < questions.lastIndex) {
                        onIndexChange(safeIndex + 1)
                    } else {
                        onSubmit()
                    }
                },
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun ClarifyTab(
    tabIndex: Int,
    total: Int,
    answered: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (selected) colors.accent.copy(alpha = 0.12f) else colors.paper)
            .border(1.dp, if (selected) colors.accent else colors.rule, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = "第 ${tabIndex + 1} 题，共 $total 题，" +
                    if (answered) "已答" else "未答"
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${tabIndex + 1}${if (answered) " ✓" else ""}",
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accent else colors.inkSecondary,
        )
    }
}

@Composable
private fun QuestionPage(
    question: ClarifyQuestion,
    pageIndex: Int,
    total: Int,
    answer: ClarifyAnswer,
    onAnswerChange: (ClarifyAnswer) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val multi = question.multiSelect
    var customOpen by remember(question.id) {
        mutableStateOf(answer.custom.isNotBlank())
    }
    val selectedLabels = question.options
        .filter { it.id in answer.selected }
        .map { it.label }
    val answerSummary = buildList {
        if (selectedLabels.isNotEmpty()) add("已选：${selectedLabels.joinToString("、")}")
        if (answer.custom.isNotBlank()) add("自定义：${answer.custom}")
    }.joinToString("，")
    val pageDescription = buildString {
        append("第 ${pageIndex + 1} 题，共 $total 题，")
        append(question.question)
        append("，")
        append(if (multi) "多选" else "单选")
        if (answerSummary.isNotBlank()) {
            append("，")
            append(answerSummary)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = "${pageIndex + 1}",
                style = MaterialTheme.typography.labelLarge,
                color = colors.accent,
                modifier = Modifier.width(22.dp),
            )
            Text(
                text = question.question,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.ink,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = pageDescription },
            )
        }

        if (question.options.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            question.options.chunked(2).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowOptions.forEach { option ->
                        val selected = option.id in answer.selected
                        PaperChoiceChip(
                            label = option.label,
                            selected = selected,
                            role = if (multi) Role.Checkbox else Role.RadioButton,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val nextSelected = if (multi) {
                                    if (selected) {
                                        answer.selected - option.id
                                    } else {
                                        answer.selected + option.id
                                    }
                                } else {
                                    if (selected) emptyList() else listOf(option.id)
                                }
                                customOpen = false
                                onAnswerChange(
                                    ClarifyAnswer(selected = nextSelected, custom = ""),
                                )
                            },
                        )
                    }
                    if (rowOptions.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(7.dp))
            }
        }

        val showCustomInput = question.allowCustom && (
            question.options.isEmpty() || customOpen
            )
        if (question.allowCustom && question.options.isNotEmpty()) {
            PaperChoiceChip(
                label = if (answer.custom.isNotBlank()) "其他 · 已填写" else "其他",
                selected = answer.custom.isNotBlank() || customOpen,
                role = if (multi) Role.Checkbox else Role.RadioButton,
                onClick = {
                    if (customOpen) {
                        customOpen = false
                        onAnswerChange(ClarifyAnswer(selected = answer.selected, custom = ""))
                    } else {
                        customOpen = true
                        onAnswerChange(ClarifyAnswer(selected = emptyList(), custom = answer.custom))
                    }
                },
            )
            Spacer(Modifier.height(7.dp))
        }
        if (showCustomInput) {
            PaperTextField(
                value = answer.custom,
                onValueChange = { value ->
                    onAnswerChange(
                        ClarifyAnswer(
                            selected = emptyList(),
                            custom = value.take(ClarifyProtocol.MAX_CUSTOM_CHARS),
                        ),
                    )
                },
                placeholder = "输入你的答案",
                singleLine = false,
                minLines = 2,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${answer.custom.length}/${ClarifyProtocol.MAX_CUSTOM_CHARS}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

@Composable
fun ClarificationRecordView(
    records: List<ClarificationEntity>,
    modifier: Modifier = Modifier,
) {
    val colors = PaperTheme.colors
    val answered = records.filter {
        it.status == ClarifyStatus.ANSWERED && !it.answersText.isNullOrBlank()
    }
    if (answered.isEmpty()) return
    var expanded by remember(answered.map { it.id }) { mutableStateOf(false) }
    val questionCount = answered.sumOf { ClarifyProtocol.decodeQuestions(it.questionsJson).size }
    val description = "澄清记录，共 $questionCount 问，${if (expanded) "已展开" else "已收起"}"

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { contentDescription = description }
                .padding(horizontal = 2.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "澄清记录 · $questionCount 问",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkTertiary,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (expanded) "▴" else "▾",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                answered.forEach { record ->
                    val questions = ClarifyProtocol.decodeQuestions(record.questionsJson)
                    val answers = ClarifyProtocol.decodeAnswers(record.answersJson)
                    questions.forEach { question ->
                        val answer = answers[question.id]
                            ?.let { ClarifyProtocol.answerText(question, it) }
                            ?: return@forEach
                        Text(
                            text = "${question.question} —— $answer",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ClarifyStatusBar(
    phase: ClarifyPhase,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 18.dp,
) {
    val colors = PaperTheme.colors
    var showAnalyzingText by remember { mutableStateOf(false) }
    LaunchedEffect(phase) {
        if (phase == ClarifyPhase.ANALYZING) {
            showAnalyzingText = false
            delay(2_000)
            showAnalyzingText = true
        } else {
            showAnalyzingText = true
        }
    }
    val text = when (phase) {
        ClarifyPhase.ANALYZING -> if (showAnalyzingText) "正在确认问题…" else ""
        ClarifyPhase.AWAITING -> "等待你确认"
        ClarifyPhase.SUBMITTING -> "正在发送…"
        ClarifyPhase.IDLE -> ""
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary,
            modifier = Modifier.weight(1f),
        )
        if (phase == ClarifyPhase.ANALYZING || phase == ClarifyPhase.AWAITING) {
            PaperTextButton(
                text = "取消",
                onClick = onCancel,
                color = colors.inkTertiary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private fun hasAnswer(answer: ClarifyAnswer?): Boolean =
    answer != null && (answer.selected.isNotEmpty() || answer.custom.isNotBlank())
