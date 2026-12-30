package com.helium.translate.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.helium.translate.BuildConfig
import com.helium.translate.model.GeminiVoicePreset
import com.helium.translate.model.TranslationModelOption
import com.helium.translate.model.TranslationTone
import com.helium.translate.model.TranslatorSettings
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBottomSheet(
    settings: TranslatorSettings,
    onDismiss: () -> Unit,
    onPreviewVoice: (
        voice: GeminiVoicePreset,
        useGeminiNaturalVoice: Boolean,
        apiKey: String,
        speechRate: Float,
        tone: TranslationTone,
    ) -> Unit,
    onSave: (TranslatorSettings) -> Unit,
) {
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var modelOption by remember(settings.modelOption) { mutableStateOf(settings.modelOption) }
    var showKey by remember { mutableStateOf(false) }
    var autoSpeak by remember(settings.autoSpeak) { mutableStateOf(settings.autoSpeak) }
    var useGeminiVoice by remember(settings.useGeminiNaturalVoice) {
        mutableStateOf(settings.useGeminiNaturalVoice)
    }
    var selectedVoice by remember(settings.geminiVoice) { mutableStateOf(settings.geminiVoice) }
    var speechRate by remember(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
    var tone by remember(settings.tone) { mutableStateOf(settings.tone) }
    var keepContext by remember(settings.keepContext) { mutableStateOf(settings.keepContext) }
    var showPronunciation by remember(settings.showPronunciation) { mutableStateOf(settings.showPronunciation) }
    var flipTopHalf by remember(settings.flipTopHalfInSplitMode) { mutableStateOf(settings.flipTopHalfInSplitMode) }
    var liveReplicateVoice by remember(settings.liveReplicateSpeakerVoice) {
        mutableStateOf(settings.liveReplicateSpeakerVoice)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Helium 통역 설정",
                style = MaterialTheme.typography.titleLarge,
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "선택된 번역 엔진: ${modelOption.modelId} (thinking: ${modelOption.thinkingLevel})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "503 혼잡 시 자동 폴백 · Gemini 3.8 자연음성 TTS · Live PCM 통역",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "번역 엔진 속도",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TranslationModelOption.entries.forEach { option ->
                    FilterChip(
                        selected = modelOption == option,
                        onClick = { modelOption = option },
                        label = { Text(option.shortLabel) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                text = modelOption.description,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("Gemini API 키") },
                placeholder = { Text("AIza... (Google AI Studio에서 발급)") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "API 키 표시 전환",
                        )
                    }
                },
                supportingText = {
                    Text("aistudio.google.com/apikey 에서 발급한 키는 기기 내부에만 저장됩니다.")
                },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            Text(
                text = "번역 말투 (음성 억양에도 반영)",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TranslationTone.entries.forEach { option ->
                    FilterChip(
                        selected = tone == option,
                        onClick = { tone = option },
                        label = { Text(option.koreanLabel) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider()

            SettingToggleRow(
                title = "Gemini AI 자연음성 사용 (추천)",
                subtitle = "기계음 대신 gemini-3.8-flash-lite-tts의 원어민급 자연스러운 목소리로 실시간 스트리밍 출력합니다. (가장 빠른 즉각 발화가 필요하면 끄고 기기 TTS 사용)",
                checked = useGeminiVoice,
                onCheckedChange = { useGeminiVoice = it },
            )

            if (useGeminiVoice) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "AI 목소리 선택",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GeminiVoicePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedVoice == preset,
                                onClick = { selectedVoice = preset },
                                label = { Text(preset.koreanLabel) },
                            )
                        }
                    }
                    Text(
                        text = selectedVoice.description,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = {
                            onPreviewVoice(
                                selectedVoice,
                                useGeminiVoice,
                                apiKey.trim(),
                                speechRate,
                                tone,
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("선택한 목소리 미리듣기")
                    }
                }
            }

            SettingToggleRow(
                title = "번역 완료 시 자동 음성 읽기",
                subtitle = "번역이 끝나면 대상 언어로 바로 읽어줍니다.",
                checked = autoSpeak,
                onCheckedChange = { autoSpeak = it },
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("음성 속도", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = String.format(Locale.US, "%.1fx", speechRate),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = speechRate,
                    onValueChange = { speechRate = it },
                    valueRange = 0.6f..1.5f,
                    steps = 8,
                )
            }

            HorizontalDivider()

            SettingToggleRow(
                title = "대화 문맥 유지 (previous_interaction_id)",
                subtitle = "이전 발화의 대명사·상황을 기억해 더 자연스럽게 통역합니다.",
                checked = keepContext,
                onCheckedChange = { keepContext = it },
            )

            SettingToggleRow(
                title = "발음 가이드 표시",
                subtitle = "일본어(히라가나·로마자), 중국어(병음), 한국어 발음을 함께 표시합니다.",
                checked = showPronunciation,
                onCheckedChange = { showPronunciation = it },
            )

            SettingToggleRow(
                title = "1:1 대면 모드 상단 180° 회전",
                subtitle = "마주 앉은 상대방이 글자를 바로 읽을 수 있도록 회전합니다.",
                checked = flipTopHalf,
                onCheckedChange = { flipTopHalf = it },
            )

            SettingToggleRow(
                title = "Live 음성 모드: 원본 화자 목소리 복제",
                subtitle = "끄면 기본 프리셋 음성(Fola)으로 통역 음성을 출력합니다.",
                checked = liveReplicateVoice,
                onCheckedChange = { liveReplicateVoice = it },
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onSave(
                        TranslatorSettings(
                            apiKey = apiKey.trim(),
                            modelOption = modelOption,
                            autoSpeak = autoSpeak,
                            useGeminiNaturalVoice = useGeminiVoice,
                            geminiVoice = selectedVoice,
                            speechRate = speechRate,
                            tone = tone,
                            keepContext = keepContext,
                            showPronunciation = showPronunciation,
                            flipTopHalfInSplitMode = flipTopHalf,
                            liveReplicateSpeakerVoice = liveReplicateVoice,
                        ),
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Text("저장하기", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
