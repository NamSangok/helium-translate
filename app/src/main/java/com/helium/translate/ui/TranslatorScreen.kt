package com.helium.translate.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.helium.translate.model.AppMode
import com.helium.translate.model.LiveConnectionState
import com.helium.translate.model.SpeakerSide
import com.helium.translate.model.SupportedLanguage
import com.helium.translate.ui.components.ConversationModeContent
import com.helium.translate.ui.components.FaceToFaceSplitContent
import com.helium.translate.ui.components.HistoryBottomSheet
import com.helium.translate.ui.components.LiveVoiceModeContent
import com.helium.translate.ui.components.PhrasebookBottomSheet
import com.helium.translate.ui.components.SettingsBottomSheet

private sealed interface PendingMicAction {
    data class SpeechSide(val side: SpeakerSide) : PendingMicAction
    data object LiveVoice : PendingMicAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslatorScreen(
    viewModel: TranslatorViewModel,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingAction by remember { mutableStateOf<PendingMicAction?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingAction
        pendingAction = null
        if (granted && action != null) {
            when (action) {
                is PendingMicAction.SpeechSide -> viewModel.toggleListening(action.side)
                PendingMicAction.LiveVoice -> viewModel.toggleLiveVoiceSession()
            }
        }
    }

    fun requestMicAndRun(action: PendingMicAction) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            when (action) {
                is PendingMicAction.SpeechSide -> viewModel.toggleListening(action.side)
                PendingMicAction.LiveVoice -> viewModel.toggleLiveVoiceSession()
            }
        } else {
            pendingAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun handleMicClick(side: SpeakerSide) {
        if (state.activeListeningSide == side) {
            viewModel.stopListening()
            return
        }
        requestMicAndRun(PendingMicAction.SpeechSide(side))
    }

    fun handleLiveToggle() {
        val liveConn = state.liveState.connectionState
        if (liveConn == LiveConnectionState.CONNECTED || liveConn == LiveConnectionState.CONNECTING) {
            viewModel.stopLiveVoiceSession()
            return
        }
        requestMicAndRun(PendingMicAction.LiveVoice)
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Column {
                        Text(
                            text = "Helium 통역",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "Gemini Helium · Live 음성 · 5개국어",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::openPhrasebook) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmarks,
                            contentDescription = "오프라인 문구 및 즐겨찾기",
                        )
                    }
                    IconButton(onClick = viewModel::openHistory) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "번역 기록",
                        )
                    }
                    if (state.turns.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearConversation) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "현재 대화 지우기",
                            )
                        }
                    }
                    IconButton(onClick = viewModel::openSettings) {
                        BadgedBox(
                            badge = {
                                if (!state.hasApiKey) {
                                    Badge()
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "설정",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // 3-Mode Switcher
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = state.mode == AppMode.CONVERSATION,
                        onClick = { viewModel.setMode(AppMode.CONVERSATION) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    ) {
                        Text("대화", fontWeight = FontWeight.Medium)
                    }
                    SegmentedButton(
                        selected = state.mode == AppMode.FACE_TO_FACE,
                        onClick = { viewModel.setMode(AppMode.FACE_TO_FACE) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Splitscreen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    ) {
                        Text("1:1 대면", fontWeight = FontWeight.Medium)
                    }
                    SegmentedButton(
                        selected = state.mode == AppMode.LIVE_VOICE,
                        onClick = { viewModel.setMode(AppMode.LIVE_VOICE) },
                        shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    ) {
                        Text("Live 음성", fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (!state.hasApiKey) {
                Surface(
                    onClick = viewModel::openSettings,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Gemini API 키를 설정하면 실시간 통역을 시작할 수 있어요. (오프라인 문구는 바로 사용 가능)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "설정 →",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            state.statusBanner?.let { banner ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 4,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = viewModel::dismissBanner,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "닫기",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            when (state.mode) {
                AppMode.CONVERSATION -> {
                    ConversationModeContent(
                        state = state,
                        onSelectBottomLanguage = viewModel::selectBottomLanguage,
                        onSelectTopLanguage = viewModel::selectTopLanguage,
                        onSwapLanguages = viewModel::swapLanguages,
                        onSelectModelOption = viewModel::selectModelOption,
                        onToggleQuickNaturalVoice = viewModel::toggleQuickNaturalVoice,
                        onMicClick = ::handleMicClick,
                        onDraftChange = viewModel::updateDraftInput,
                        onToggleDraftSpeaker = viewModel::toggleDraftSpeaker,
                        onSendDraft = viewModel::submitDraftText,
                        onSpeakTurn = { turn ->
                            viewModel.speakTurn(turn.id, turn.translatedText, turn.targetLanguage)
                        },
                        onToggleFavorite = viewModel::toggleFavoriteForTurn,
                        onRetryTurn = viewModel::retryTurn,
                        onSamplePhraseClick = viewModel::translateUtterance,
                        modifier = Modifier.weight(1f),
                    )
                }

                AppMode.FACE_TO_FACE -> {
                    FaceToFaceSplitContent(
                        state = state,
                        onSelectBottomLanguage = viewModel::selectBottomLanguage,
                        onSelectTopLanguage = viewModel::selectTopLanguage,
                        onSwapLanguages = viewModel::swapLanguages,
                        onToggleFlipTop = {
                            viewModel.saveSettings(
                                state.settings.copy(
                                    flipTopHalfInSplitMode = !state.settings.flipTopHalfInSplitMode,
                                ),
                            )
                        },
                        onMicClick = ::handleMicClick,
                        onSpeakTurn = { turn ->
                            viewModel.speakTurn(turn.id, turn.translatedText, turn.targetLanguage)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                AppMode.LIVE_VOICE -> {
                    LiveVoiceModeContent(
                        liveState = state.liveState,
                        replicateSpeakerVoice = state.settings.liveReplicateSpeakerVoice,
                        onSelectTargetLanguage = viewModel::selectLiveTargetLanguage,
                        onToggleLiveSession = ::handleLiveToggle,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (state.showSettingsSheet) {
        SettingsBottomSheet(
            settings = state.settings,
            onDismiss = viewModel::dismissSettings,
            onPreviewVoice = viewModel::previewVoice,
            onSave = viewModel::saveSettings,
        )
    }

    if (state.showHistorySheet) {
        HistoryBottomSheet(
            history = state.savedHistory,
            favorites = state.favorites,
            onDismiss = viewModel::dismissHistory,
            onToggleFavorite = viewModel::toggleFavoriteForRecord,
            onSpeakRecord = { rec ->
                viewModel.speakTurn(
                    turnId = rec.id,
                    text = rec.translatedText,
                    language = SupportedLanguage.fromIsoCode(rec.targetIso),
                )
            },
            onRestoreToChat = viewModel::restoreHistoryRecordToConversation,
            onDeleteRecord = viewModel::deleteHistoryRecord,
            onClearAll = viewModel::clearAllSavedHistory,
        )
    }

    if (state.showPhrasebookSheet) {
        PhrasebookBottomSheet(
            bottomLanguage = state.bottomLanguage,
            topLanguage = state.topLanguage,
            favorites = state.favorites,
            onDismiss = viewModel::dismissPhrasebook,
            onSpeakText = viewModel::speakTurn,
            onUsePhrase = { srcLang, dstLang, srcText, dstText, pron ->
                viewModel.insertOfflinePhrase(
                    sourceLanguage = srcLang,
                    targetLanguage = dstLang,
                    sourceText = srcText,
                    translatedText = dstText,
                    pronunciationHint = pron,
                    speakImmediately = state.settings.autoSpeak,
                )
            },
            onDeleteFavorite = viewModel::deleteFavorite,
        )
    }
}
