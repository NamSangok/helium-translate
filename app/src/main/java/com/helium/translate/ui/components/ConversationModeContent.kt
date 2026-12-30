package com.helium.translate.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.helium.translate.model.ConversationTurn
import com.helium.translate.model.SpeakerSide
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslationModelOption
import com.helium.translate.model.TranslatorUiState
import java.util.Locale

@Composable
fun ConversationModeContent(
    state: TranslatorUiState,
    onSelectBottomLanguage: (SupportedLanguage) -> Unit,
    onSelectTopLanguage: (SupportedLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
    onSelectModelOption: (TranslationModelOption) -> Unit,
    onToggleQuickNaturalVoice: () -> Unit,
    onMicClick: (SpeakerSide) -> Unit,
    onDraftChange: (String) -> Unit,
    onToggleDraftSpeaker: () -> Unit,
    onSendDraft: () -> Unit,
    onSpeakTurn: (ConversationTurn) -> Unit,
    onToggleFavorite: (ConversationTurn) -> Unit,
    onRetryTurn: (String) -> Unit,
    onSamplePhraseClick: (SpeakerSide, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val lastTurnTextLen = state.turns.lastOrNull()?.translatedText?.length ?: 0

    LaunchedEffect(state.turns.size, lastTurnTextLen) {
        if (state.turns.isNotEmpty()) {
            listState.animateScrollToItem(state.turns.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
    ) {
        LanguageSelectorBar(
            bottomLanguage = state.bottomLanguage,
            topLanguage = state.topLanguage,
            onSelectBottomLanguage = onSelectBottomLanguage,
            onSelectTopLanguage = onSelectTopLanguage,
            onSwapLanguages = onSwapLanguages,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TranslationModelOption.entries.forEach { option ->
                FilterChip(
                    selected = state.settings.modelOption == option,
                    onClick = { onSelectModelOption(option) },
                    label = { Text(option.shortLabel, style = MaterialTheme.typography.labelMedium) },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            AssistChip(
                onClick = onToggleQuickNaturalVoice,
                label = {
                    Text(
                        text = if (state.settings.useGeminiNaturalVoice) "✨ AI 음성" else "⚡ 즉시 TTS",
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
        }

        if (state.turns.isEmpty() && state.activeListeningSide == null) {
            EmptyConversationHero(
                bottomLanguage = state.bottomLanguage,
                topLanguage = state.topLanguage,
                onSamplePhraseClick = onSamplePhraseClick,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items = state.turns, key = { it.id }) { turn ->
                    ConversationTurnCard(
                        turn = turn,
                        isSpeaking = state.speakingTurnId == turn.id,
                        onSpeakClick = { onSpeakTurn(turn) },
                        onFavoriteClick = { onToggleFavorite(turn) },
                        onRetryClick = { onRetryTurn(turn.id) },
                    )
                }
            }
        }

        if (state.activeListeningSide != null) {
            LiveSpeechIndicatorBar(
                side = state.activeListeningSide,
                language = if (state.activeListeningSide == SpeakerSide.BOTTOM) {
                    state.bottomLanguage
                } else {
                    state.topLanguage
                },
                interimText = state.interimSpeechText,
                soundLevel = state.soundLevelRms,
                onStop = { onMicClick(state.activeListeningSide) },
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        BottomInputAndMicDeck(
            state = state,
            onDraftChange = onDraftChange,
            onToggleDraftSpeaker = onToggleDraftSpeaker,
            onSendDraft = onSendDraft,
            onMicClick = onMicClick,
            modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}

@Composable
private fun EmptyConversationHero(
    bottomLanguage: SupportedLanguage,
    topLanguage: SupportedLanguage,
    onSamplePhraseClick: (SpeakerSide, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val samplePhrases = when (bottomLanguage) {
        SupportedLanguage.KOREAN -> listOf(
            "안녕하세요, 만나서 반갑습니다!",
            "근처에 맛있는 식당 추천해 주실 수 있나요?",
            "이 메뉴에서 가장 인기 있는 요리가 뭐예요?",
        )
        SupportedLanguage.ENGLISH -> listOf(
            "Nice to meet you! How is your day going?",
            "Could you recommend a good restaurant nearby?",
        )
        SupportedLanguage.SPANISH -> listOf(
            "¡Hola! Mucho gusto en conocerte.",
            "¿Podrías recomendarme un buen restaurante cerca de aquí?",
        )
        SupportedLanguage.JAPANESE -> listOf(
            "はじめまして、よろしくお願いします。",
            "この近くにおすすめのレストランはありますか？",
        )
        SupportedLanguage.CHINESE -> listOf(
            "你好，很高兴认识你！",
            "请问附近有什么推荐的餐厅吗？",
        )
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Gemini Helium 실시간 대화 통역",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${bottomLanguage.flag} ${bottomLanguage.koreanName} ↔ ${topLanguage.flag} ${topLanguage.koreanName}\n아래 마이크를 눌러 말하거나 텍스트를 입력해보세요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
                samplePhrases.forEach { phrase ->
                    AssistChip(
                        onClick = { onSamplePhraseClick(SpeakerSide.BOTTOM, phrase) },
                        label = {
                            Text(
                                text = phrase,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationTurnCard(
    turn: ConversationTurn,
    isSpeaking: Boolean,
    onSpeakClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onRetryClick: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val isBottom = turn.speaker == SpeakerSide.BOTTOM
    val containerColor = if (isBottom) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isBottom) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isBottom) 20.dp else 6.dp,
                bottomEnd = if (isBottom) 6.dp else 20.dp,
            ),
            color = containerColor,
            modifier = Modifier.fillMaxWidth(0.92f),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${turn.sourceLanguage.flag} ${turn.sourceLanguage.koreanName} → ${turn.targetLanguage.flag} ${turn.targetLanguage.koreanName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (turn.isStreaming) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "번역 중",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        val latencyLabel = turn.latencyMs?.let { ms ->
                            String.format(Locale.US, " · %.1fs", ms / 1000.0)
                        }.orEmpty()
                        Text(
                            text = "${turn.engineLabel}$latencyLabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = turn.sourceText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                )

                when {
                    turn.errorMessage != null -> {
                        Text(
                            text = turn.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        AssistChip(
                            onClick = onRetryClick,
                            label = { Text("다시 시도") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }

                    turn.translatedText.isBlank() && turn.isStreaming -> {
                        Text(
                            text = "Gemini Helium이 응답을 생성하고 있습니다...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    else -> {
                        Text(
                            text = turn.translatedText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        if (!turn.pronunciationHint.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "발음: ${turn.pronunciationHint}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (!turn.isStreaming && turn.translatedText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = onFavoriteClick,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (turn.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "즐겨찾기",
                                        tint = if (turn.isFavorite) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = onSpeakClick,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = if (isSpeaking) "읽기 중지" else "음성으로 듣기",
                                        tint = if (isSpeaking) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(turn.translatedText))
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "번역 복사",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveSpeechIndicatorBar(
    side: SpeakerSide,
    language: SupportedLanguage,
    interimText: String,
    soundLevel: Float,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animatedLevel by animateFloatAsState(
        targetValue = soundLevel.coerceIn(0.08f, 1f),
        label = "rms_level",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${if (side == SpeakerSide.BOTTOM) "나" else "상대"} (${language.flag} ${language.koreanName}) 듣는 중...",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                IconButton(onClick = onStop, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "녹음 중지",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            if (interimText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = interimText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { animatedLevel },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun BottomInputAndMicDeck(
    state: TranslatorUiState,
    onDraftChange: (String) -> Unit,
    onToggleDraftSpeaker: () -> Unit,
    onSendDraft: () -> Unit,
    onMicClick: (SpeakerSide) -> Unit,
    modifier: Modifier = Modifier,
) {
    val draftLang = if (state.draftInputSpeaker == SpeakerSide.BOTTOM) {
        state.bottomLanguage
    } else {
        state.topLanguage
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssistChip(
                onClick = onToggleDraftSpeaker,
                label = { Text("${draftLang.flag} ${if (state.draftInputSpeaker == SpeakerSide.BOTTOM) "나" else "상대"}") },
            )

            OutlinedTextField(
                value = state.draftInputText,
                onValueChange = onDraftChange,
                placeholder = {
                    Text(
                        text = "${draftLang.koreanName}로 입력...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSendDraft() }),
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = onSendDraft,
                enabled = state.draftInputText.isNotBlank(),
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (state.draftInputText.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "번역 전송",
                    tint = if (state.draftInputText.isNotBlank()) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SpeakerMicButton(
                label = "나 · ${state.bottomLanguage.koreanName}",
                flag = state.bottomLanguage.flag,
                isListening = state.activeListeningSide == SpeakerSide.BOTTOM,
                isPrimary = true,
                onClick = { onMicClick(SpeakerSide.BOTTOM) },
                modifier = Modifier.weight(1f),
            )
            SpeakerMicButton(
                label = "상대 · ${state.topLanguage.koreanName}",
                flag = state.topLanguage.flag,
                isListening = state.activeListeningSide == SpeakerSide.TOP,
                isPrimary = false,
                onClick = { onMicClick(SpeakerSide.TOP) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SpeakerMicButton(
    label: String,
    flag: String,
    isListening: Boolean,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = when {
        isListening -> MaterialTheme.colorScheme.error
        isPrimary -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }
    val contentColor = when {
        isListening -> MaterialTheme.colorScheme.onError
        isPrimary -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSecondary
    }

    Button(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 10.dp),
        modifier = modifier.height(52.dp),
    ) {
        Icon(
            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
            contentDescription = label,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (isListening) "듣는 중..." else "$flag $label",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
