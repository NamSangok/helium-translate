package com.helium.translate.data

import com.helium.translate.model.FavoritePhrase
import com.helium.translate.model.SavedTranslationRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

interface LocalArchiveStore {
    val historyFlow: Flow<List<SavedTranslationRecord>>
    val favoritesFlow: Flow<List<FavoritePhrase>>

    suspend fun upsertHistoryRecord(record: SavedTranslationRecord)
    suspend fun deleteHistoryRecord(id: String)
    suspend fun clearHistory()

    suspend fun toggleFavorite(phrase: FavoritePhrase): Boolean
    suspend fun deleteFavorite(id: String)
}

class LocalStorageRepository(
    private val storageDir: File,
) : LocalArchiveStore {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val mutex = Mutex()
    private val historyFile = File(storageDir, "translation_history.json")
    private val favoritesFile = File(storageDir, "favorite_phrases.json")

    private val _historyFlow = MutableStateFlow<List<SavedTranslationRecord>>(loadHistorySync())
    override val historyFlow: Flow<List<SavedTranslationRecord>> = _historyFlow.asStateFlow()

    private val _favoritesFlow = MutableStateFlow<List<FavoritePhrase>>(loadFavoritesSync())
    override val favoritesFlow: Flow<List<FavoritePhrase>> = _favoritesFlow.asStateFlow()

    override suspend fun upsertHistoryRecord(record: SavedTranslationRecord) {
        if (record.sourceText.isBlank() || record.translatedText.isBlank()) return
        mutex.withLock {
            val current = _historyFlow.value.filterNot { it.id == record.id }
            val updated = (listOf(record) + current).take(MAX_HISTORY_ITEMS)
            _historyFlow.value = updated
            writeJsonFile(historyFile, ListSerializer(SavedTranslationRecord.serializer()), updated)
        }
    }

    override suspend fun deleteHistoryRecord(id: String) {
        mutex.withLock {
            val updated = _historyFlow.value.filterNot { it.id == id }
            _historyFlow.value = updated
            writeJsonFile(historyFile, ListSerializer(SavedTranslationRecord.serializer()), updated)
        }
    }

    override suspend fun clearHistory() {
        mutex.withLock {
            _historyFlow.value = emptyList()
            writeJsonFile(historyFile, ListSerializer(SavedTranslationRecord.serializer()), emptyList())
        }
    }

    override suspend fun toggleFavorite(phrase: FavoritePhrase): Boolean {
        return mutex.withLock {
            val existing = _favoritesFlow.value.firstOrNull {
                it.id == phrase.id || (
                    it.sourceIso == phrase.sourceIso &&
                        it.targetIso == phrase.targetIso &&
                        it.sourceText == phrase.sourceText &&
                        it.translatedText == phrase.translatedText
                    )
            }
            val nowFavorited: Boolean
            val updated = if (existing != null) {
                nowFavorited = false
                _favoritesFlow.value.filterNot { it.id == existing.id }
            } else {
                nowFavorited = true
                (listOf(phrase) + _favoritesFlow.value).take(MAX_FAVORITES)
            }
            _favoritesFlow.value = updated
            writeJsonFile(favoritesFile, ListSerializer(FavoritePhrase.serializer()), updated)
            nowFavorited
        }
    }

    override suspend fun deleteFavorite(id: String) {
        mutex.withLock {
            val updated = _favoritesFlow.value.filterNot { it.id == id }
            _favoritesFlow.value = updated
            writeJsonFile(favoritesFile, ListSerializer(FavoritePhrase.serializer()), updated)
        }
    }

    private fun loadHistorySync(): List<SavedTranslationRecord> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(
                ListSerializer(SavedTranslationRecord.serializer()),
                historyFile.readText(),
            )
        }.getOrDefault(emptyList())
    }

    private fun loadFavoritesSync(): List<FavoritePhrase> {
        if (!favoritesFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(
                ListSerializer(FavoritePhrase.serializer()),
                favoritesFile.readText(),
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun <T> writeJsonFile(
        file: File,
        serializer: kotlinx.serialization.SerializationStrategy<T>,
        value: T,
    ) {
        withContext(Dispatchers.IO) {
            storageDir.mkdirs()
            val tmp = File(storageDir, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(serializer, value))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    companion object {
        private const val MAX_HISTORY_ITEMS = 300
        private const val MAX_FAVORITES = 200
    }
}
