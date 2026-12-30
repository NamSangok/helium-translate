package com.helium.translate.ui.components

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helium.translate.model.ConversationTurn
import com.helium.translate.model.SpeakerSide
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.model.TranslatorUiState

@Composable
fun FaceToFaceSplitContent(
    state: TranslatorUiState,
    onSelectBottomLanguage: (SupportedLanguage) -> Unit,
    onSelectTopLanguage: (SupportedLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
    onToggleFlipTop: () -> Unit,
    onMicClick: (SpeakerSide) -> Unit,
    onSpeakTurn: (ConversationTurn) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestTurn = state.turns.lastOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Top half: for the conversation partner across the table (180-degree rotated by default)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .rotate(if (state.settings.flipTopHalfInSplitMode) 180f else 0f),
        ) {
            InterpreterHalfPanel(
                side = SpeakerSide.TOP,
                language = state.topLanguage,
                latestTurn = latestTurn,
                isListeningThisSide = state.activeListeningSide == SpeakerSide.TOP,
                interimText = state.interimSpeechText,
                speakingTurnId = state.speakingTurnId,
                onSelectLanguage = onSelectTopLanguage,
                onMicClick = { onMicClick(SpeakerSide.TOP) },
                onSpeakTurn = onSpeakTurn,
            )
        }

        // Center control divider
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "1:1 대면 통역 · Gemini Helium",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(
                        onClick = onToggleFlipTop,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = "상단 화면 180도 회전 전환",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onSwapLanguages,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "언어 전환",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Bottom half: for the user holding the device
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            InterpreterHalfPanel(
                side = SpeakerSide.BOTTOM,
                language = state.bottomLanguage,
                latestTurn = latestTurn,
                isListeningThisSide = state.activeListeningSide == SpeakerSide.BOTTOM,
                interimText = state.interimSpeechText,
                speakingTurnId = state.speakingTurnId,
                onSelectLanguage = onSelectBottomLanguage,
                onMicClick = { onMicClick(SpeakerSide.BOTTOM) },
                onSpeakTurn = onSpeakTurn,
            )
        }
    }
}

@Composable
private fun InterpreterHalfPanel(
    side: SpeakerSide,
    language: SupportedLanguage,
    latestTurn: ConversationTurn?,
    isListeningThisSide: Boolean,
    interimText: String,
    speakingTurnId: String?,
    onSelectLanguage: (SupportedLanguage) -> Unit,
    onMicClick: () -> Unit,
    onSpeakTurn: (ConversationTurn) -> Unit,
) {
    val containerColor = if (side == SpeakerSide.BOTTOM) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    }
    val accentColor = if (side == SpeakerSide.BOTTOM) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }

    // What should be prominently shown on this half?
    // - If this side is currently speaking: show live interim transcript.
    // - If the latest turn came from the OTHER side: show the translation directed to THIS side.
    // - If the latest turn came from THIS side: show what THIS side just said.
    val isReceivingTranslation = latestTurn != null && latestTurn.speaker != side
    val primaryDisplayText = when {
        isListeningThisSide && interimText.isNotBlank() -> interimText
        isListeningThisSide -> "말씀하세요..."
        latestTurn == null -> "${language.nativeName}로 말하려면 마이크를 누르세요"
        isReceivingTranslation -> latestTurn.translatedText.ifBlank {
            if (latestTurn.isStreaming) "번역 중..." else latestTurn.errorMessage.orEmpty()
        }
        else -> latestTurn.sourceText
    }

    val pronunciationHint = if (isReceivingTranslation) latestTurn?.pronunciationHint else null
    val speakableTurn = if (isReceivingTranslation && latestTurn != null && !latestTurn.isStreaming && latestTurn.translatedText.isNotBlank()) {
        latestTurn
    } else {
        null
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LanguageDropdownChip(
                    labelPrefix = null,
                    selected = language,
                    onSelected = onSelectLanguage,
                    modifier = Modifier.width(160.dp),
                )

                if (isReceivingTranslation && latestTurn?.isStreaming == true) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                    )
                } else if (speakableTurn != null) {
                    val isSpeaking = speakingTurnId == speakableTurn.id
                    FilledTonalIconButton(onClick = { onSpeakTurn(speakableTurn) }) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "음성 재생",
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = primaryDisplayText,
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    fontWeight = if (isReceivingTranslation) FontWeight.Bold else FontWeight.Medium,
                    color = if (latestTurn == null && !isListeningThisSide) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (!pronunciationHint.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = pronunciationHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = accentColor,
                    )
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                FilledIconButton(
                    onClick = onMicClick,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isListeningThisSide) {
                            MaterialTheme.colorScheme.error
                        } else {
                            accentColor
                        },
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        imageVector = if (isListeningThisSide) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = "${language.koreanName} 음성 입력",
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}
