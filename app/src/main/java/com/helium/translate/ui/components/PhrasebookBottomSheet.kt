package com.helium.translate.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.helium.translate.data.OfflinePhrasebook
import com.helium.translate.data.PhraseCategory
import com.helium.translate.model.FavoritePhrase
import com.helium.translate.model.SupportedLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhrasebookBottomSheet(
    bottomLanguage: SupportedLanguage,
    topLanguage: SupportedLanguage,
    favorites: List<FavoritePhrase>,
    onDismiss: () -> Unit,
    onSpeakText: (id: String, text: String, language: SupportedLanguage) -> Unit,
    onUsePhrase: (
        sourceLang: SupportedLanguage,
        targetLang: SupportedLanguage,
        sourceText: String,
        translatedText: String,
        pronunciation: String?,
    ) -> Unit,
    onDeleteFavorite: (String) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Offline Phrasebook, 1 = Favorites
    var selectedCategory by remember { mutableStateOf<PhraseCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val offlineItems = remember(selectedCategory, searchQuery, bottomLanguage, topLanguage) {
        val base = if (selectedCategory == null) {
            OfflinePhrasebook.entries
        } else {
            OfflinePhrasebook.byCategory(selectedCategory!!)
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            base
        } else {
            base.filter { entry ->
                entry.textFor(bottomLanguage).text.contains(q, ignoreCase = true) ||
                    entry.textFor(topLanguage).text.contains(q, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "오프라인 문구 & 즐겨찾기",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = "인터넷 없이도 ${bottomLanguage.flag} ${bottomLanguage.koreanName} → ${topLanguage.flag} ${topLanguage.koreanName} 문구를 바로 읽고 들려줄 수 있습니다.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(10.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) {
                    Text("오프라인 필수 문구 (${OfflinePhrasebook.entries.size})")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) {
                    Text("내 즐겨찾기 (${favorites.size})")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("문구 검색 (예: 식당, 지하철, 계산서)...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("전체") },
                    )
                    PhraseCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.koreanLabel) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(370.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = offlineItems, key = { it.id }) { entry ->
                        val src = entry.textFor(bottomLanguage)
                        val dst = entry.textFor(topLanguage)
                        Surface(
                            onClick = {
                                onUsePhrase(
                                    bottomLanguage,
                                    topLanguage,
                                    src.text,
                                    dst.text,
                                    dst.pronunciation,
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.category.koreanLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = src.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 5.dp),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                    )
                                    Text(
                                        text = dst.text,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!dst.pronunciation.isNullOrBlank()) {
                                        Text(
                                            text = dst.pronunciation,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onSpeakText(entry.id, dst.text, topLanguage) },
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = "음성으로 듣기",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (favorites.isEmpty()) {
                    Text(
                        text = "아직 즐겨찾기한 문구가 없습니다.\n대화 말풍선이나 번역 기록의 별표(★)를 눌러 오프라인 즐겨찾기에 저장해보세요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 32.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(410.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(items = favorites, key = { it.id }) { fav ->
                            val srcLang = SupportedLanguage.fromIsoCode(fav.sourceIso)
                            val dstLang = SupportedLanguage.fromIsoCode(fav.targetIso)
                            Surface(
                                onClick = {
                                    onUsePhrase(
                                        srcLang,
                                        dstLang,
                                        fav.sourceText,
                                        fav.translatedText,
                                        fav.pronunciationHint,
                                    )
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${srcLang.flag} ${srcLang.koreanName} → ${dstLang.flag} ${dstLang.koreanName}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = fav.sourceText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = fav.translatedText,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (!fav.pronunciationHint.isNullOrBlank()) {
                                            Text(
                                                text = fav.pronunciationHint,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onSpeakText(fav.id, fav.translatedText, dstLang) },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = "듣기",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteFavorite(fav.id) },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "삭제",
                                            tint = MaterialTheme.colorScheme.error,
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
}
