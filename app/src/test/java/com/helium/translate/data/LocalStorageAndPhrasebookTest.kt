package com.helium.translate.data

import com.helium.translate.model.FavoritePhrase
import com.helium.translate.model.SavedTranslationRecord
import com.helium.translate.model.SupportedLanguage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class LocalStorageAndPhrasebookTest {

    @Test
    fun persistsHistoryAndFavoritesAcrossRepositoryInstances() = runTest {
        val tempDir = Files.createTempDirectory("helium_storage_test").toFile()
        try {
            val repo1 = LocalStorageRepository(tempDir)
            repo1.upsertHistoryRecord(
                SavedTranslationRecord(
                    id = "rec_1",
                    speakerName = "BOTTOM",
                    sourceIso = "ko",
                    targetIso = "ja",
                    sourceText = "감사합니다",
                    translatedText = "ありがとうございます",
                    pronunciationHint = "Arigatou gozaimasu",
                ),
            )
            val added = repo1.toggleFavorite(
                FavoritePhrase(
                    id = "fav_1",
                    sourceIso = "ko",
                    targetIso = "ja",
                    sourceText = "감사합니다",
                    translatedText = "ありがとうございます",
                ),
            )
            assertTrue(added)

            // Re-open repository pointing at the same directory to verify disk persistence
            val repo2 = LocalStorageRepository(tempDir)
            assertEquals(1, repo2.historyFlow.first().size)
            assertEquals("ありがとうございます", repo2.historyFlow.first().first().translatedText)
            assertEquals(1, repo2.favoritesFlow.first().size)

            // Toggling the same phrase removes it
            val stillFavorited = repo2.toggleFavorite(
                FavoritePhrase(
                    id = "fav_different_id",
                    sourceIso = "ko",
                    targetIso = "ja",
                    sourceText = "감사합니다",
                    translatedText = "ありがとうございます",
                ),
            )
            assertFalse(stillFavorited)
            assertTrue(repo2.favoritesFlow.first().isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun offlinePhrasebookCoversAllFiveLanguagesAndSupportsSearch() {
        assertTrue(OfflinePhrasebook.entries.size >= 20)
        for (entry in OfflinePhrasebook.entries) {
            for (lang in SupportedLanguage.entries) {
                val localized = entry.textFor(lang)
                assertTrue("Missing text for ${entry.id} in $lang", localized.text.isNotBlank())
            }
        }

        val dining = OfflinePhrasebook.byCategory(PhraseCategory.DINING)
        assertTrue(dining.isNotEmpty())

        val matches = OfflinePhrasebook.search("지하철", SupportedLanguage.KOREAN, SupportedLanguage.ENGLISH)
        assertTrue(matches.any { it.id == "transit_station" })
    }
}
